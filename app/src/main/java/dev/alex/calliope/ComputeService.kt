package dev.alex.calliope

import android.app.Service
import android.content.Intent
import android.os.*
import com.k2fsa.sherpa.onnx.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.*
import java.util.concurrent.Executors
import java.util.concurrent.ConcurrentHashMap

class ComputeService: Service() {
    private lateinit var neural: NeuralEngine
    private val worker=Executors.newSingleThreadExecutor { r -> Thread(r,"Calliope-native-owner") }
    private val cancelled=ConcurrentHashMap.newKeySet<Int>()
    private val handles=ConcurrentHashMap<Int,ParcelFileDescriptor>()
    @Volatile private var hasRequest=false
    private val messenger=Messenger(Handler(Looper.getMainLooper()) { message ->
        if(message.what==ComputeWire.CANCEL) {
            if(handles.containsKey(message.arg1)) {
                cancelled.add(message.arg1)
                try { handles[message.arg1]?.close() } catch(_:Exception) {}
            }
        } else {
            val command=message.what
            val data=message.data
            @Suppress("DEPRECATION") val fd=data.getParcelable<ParcelFileDescriptor>("output")
            if(fd!=null) {
                val id=data.getInt("job");handles[id]=fd;hasRequest=true
                worker.execute {
                    Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT+1)
                    try {
                        DataOutputStream(BufferedOutputStream(ParcelFileDescriptor.AutoCloseOutputStream(fd))).use { out ->
                            try {
                                ComputeWire.pid(out,Process.myPid())
                                if(command==ComputeWire.PROBE) probe(data,out,id) else synthesize(data,out,id)
                                if(!cancelled.contains(id)) ComputeWire.end(out)
                            } catch(e: Exception) { try { ComputeWire.error(out,e.message ?: "Local compute failed") } catch(_:Exception) {} }
                              catch(e: LinkageError) { try { ComputeWire.error(out,"Native runtime unavailable") } catch(_:Exception) {} }
                        }
                    } finally { handles.remove(id);cancelled.remove(id) }
                }
            }
        }
        true
    })
    override fun onCreate() {
        super.onCreate();EngineSettings(this).useStreamingDefaultOnce();neural=NeuralEngine(this)
        worker.execute {
            Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT+1)
            try {
                val p=Profiles(this).current()
                PcmPackets.warm(24000,p.pitch,p.gain)
                val selected=EngineSettings(this).resolveBackend()
                // Never initialize a hardware driver from an unattended reconnect.
                if(selected=="matcha-tpu") return@execute
                val warmBackend=if(selected in listOf("matcha-cpu","kokoro-stream")) selected else "cpu"
                val tts=neural.get(p.speaker>=20,warmBackend,EngineSettings(this).threads(warmBackend))
                if(!hasRequest) tts.generateWithCallback("Ready.",p.speaker,(p.rate/p.pitch).coerceIn(.2f,5f),NativeAudioCallback { samples ->
                    if(WaveHealth.valid(samples)) PcmPackets.stream(samples,PcmPackets.range(samples,tts.sampleRate(),false),tts.sampleRate(),p.pitch,p.gain) { true }
                    0
                })
            } catch(_:Exception) {} catch(_:LinkageError) {}
        }
    }
    override fun onBind(intent: Intent?)=messenger.binder
    private fun synthesize(data: Bundle,out: DataOutputStream,id: Int) {
        if(cancelled.contains(id)) return
        val p=Profile.parse(JSONObject(data.getString("profile") ?: "{}"))
        val backend=data.getString("backend") ?: "cpu"
        val threads=data.getInt("threads",4).coerceIn(1,4)
        val requestStart=SystemClock.elapsedRealtime()
        val acquireAt=System.nanoTime();val tts=neural.get(p.speaker>=20,backend,threads)
        val acquireMs=(System.nanoTime()-acquireAt)/1e6
        val sr=tts.sampleRate();ComputeWire.start(out,sr)
        val start=SystemClock.elapsedRealtime();var first=true;var pcmSamples=0L;var neuralMs=0L
        var chunks=0;var initialChars=0;var dspNanos=0L;var pipeNanos=0L
        val rate=data.getFloat("rate",p.rate).coerceIn(.35f,3f)
        val pitch=data.getFloat("pitch",p.pitch).coerceIn(.6f,1.6f)
        val planner=FlowPlanner(data.getString("text") ?: "",p.fastStart,if(backend=="kokoro-stream") 72 else 32)
        var part=planner.next(SystemClock.elapsedRealtime())
        while(part!=null) {
            if(cancelled.contains(id)) return
            val text=part;chunks++;if(chunks==1) initialChars=text.length
            var produced=false;var callbackError: Exception?=null
            var callbackMs=0L;val generatedAt=SystemClock.elapsedRealtime()
            val incremental=if(backend=="kokoro-stream") IncrementalPcm(pitch,p.gain) else null
            tts.generateWithCallback(text,p.speaker,(rate/pitch).coerceIn(.2f,5f),NativeAudioCallback { samples ->
                val callbackStarted=SystemClock.elapsedRealtime();val readyAt=System.nanoTime()
                try {
                    if(cancelled.contains(id)) 0 else {
                        check(if(backend=="kokoro-stream") samples.isNotEmpty() && samples.all { it.isFinite() } else WaveHealth.valid(samples)) { "Invalid native waveform" }
                        val range=if(backend=="kokoro-stream") PcmPackets.Range(0,samples.size) else PcmPackets.range(samples,sr,first && !p.fastStart)
                        if(first) ComputeWire.lead(out,PcmPackets.leadingBytes(samples,range,sr,pitch,p.gain))
                        produced=true
                        var conversionAt=readyAt
                        val streamed=encodePcm(samples,range,sr,pitch,p.gain,incremental) { bytes ->
                            val convertedAt=System.nanoTime();dspNanos+=convertedAt-conversionAt
                            if(cancelled.contains(id)) false else {
                                val sendingAt=System.nanoTime();ComputeWire.audio(out,bytes)
                                val sentAt=System.nanoTime();pipeNanos+=sentAt-sendingAt
                                pcmSamples+=bytes.size/2
                                planner.emitted(bytes.size*500.0/sr,SystemClock.elapsedRealtime())
                                if(first) {
                                    first=false
                                    ComputeWire.info(out,JSONObject().put("job",id).put("configuredBackend",backend).put("threads",if(backend=="kokoro-stream") JSONObject.NULL else threads)
                                        .put("verification",if(backend=="matcha-tpu") "Named Pixel TPU delegate; successful vocoder invocation with audited delegated operators" else if(backend=="kokoro-stream") "Incremental Kokoro; GPU requested, device execution not traced" else "CPU execution")
                                        .put("requestedVoice",data.getString("requestedVoice","calliope-custom"))
                                        .put("explicitVoiceOverride",data.getBoolean("explicitVoiceOverride"))
                                        .put("speechModel",if(backend.startsWith("matcha")) "Matcha-TTS / HiFi-GAN" else "Kokoro")
                                        .put("delegatedVocoderOperators",tts.hardwareOperators()).put("delegatedVocoderPartitions",tts.hardwarePartitions())
                                        .put("modelAcquireMs",acquireMs).put("adaptiveFlow",p.fastStart).put("initialChunkChars",initialChars)
                                        .put("firstGenerationMs",callbackStarted-start).put("firstReadyToPipeMs",(sentAt-readyAt)/1e6)
                                        .put("requestToFirstMs",SystemClock.elapsedRealtime()-data.getLong("requestedAt",requestStart))
                                        .put("trimmedOpeningDigitalSilenceMs",range.start*1000.0/sr/pitch).put("onsetProtectionMs",p.onsetMs)
                                        .put("firstPcmPacketSamples",bytes.size/2).put("status","Generated on device").toString())
                                }
                                conversionAt=System.nanoTime();true
                            }
                        }
                        if(streamed) 1 else 0
                    }
                } catch(e: Exception) { callbackError=e;0 }
                finally { callbackMs+=SystemClock.elapsedRealtime()-callbackStarted }
            })
            if(!cancelled.contains(id) && incremental!=null) {
                val tail=incremental.finish()
                if(tail.isNotEmpty()) { ComputeWire.audio(out,tail);pcmSamples+=tail.size/2;planner.emitted(tail.size*500.0/sr,SystemClock.elapsedRealtime()) }
            }
            val inferenceMs=(SystemClock.elapsedRealtime()-generatedAt-callbackMs).coerceAtLeast(0)
            neuralMs+=inferenceMs;planner.observed(text.length,inferenceMs)
            callbackError?.let { throw it }
            if(cancelled.contains(id)) return
            check(produced) { "No audio generated" }
            val next=planner.next(SystemClock.elapsedRealtime())
            if(next!=null && p.pauseMs>0 && text.lastOrNull() in listOf('.','!','?',';')) {
                val silence=ByteArray(sr*p.pauseMs/1000*2)
                ComputeWire.audio(out,silence)
                planner.emitted(silence.size*500.0/sr,SystemClock.elapsedRealtime())
            }
            part=next
        }
        val seconds=pcmSamples.toDouble()/sr
        ComputeWire.info(out,JSONObject().put("job",id).put("neuralGenerationMs",neuralMs)
            .put("audioSeconds",seconds).put("chunksGenerated",chunks).put("pcmProcessingMs",dspNanos/1e6).put("pipeWriteMs",pipeNanos/1e6)
            .put("computeRtf",if(seconds>0) neuralMs/1000.0/seconds else 0).toString())
    }
    private fun encodePcm(samples: FloatArray,range: PcmPackets.Range,rate: Int,pitch: Float,gain: Float,incremental: IncrementalPcm?,emit: (ByteArray)->Boolean): Boolean {
        if(incremental==null) return PcmPackets.stream(samples,range,rate,pitch,gain,emit)
        val bytes=incremental.push(samples)
        // Keep pipe and Android delivery bounded without resetting resampling phase.
        var offset=0
        while(offset<bytes.size) {
            val end=minOf(bytes.size,offset+rate/25) // 20 ms of PCM16
            if(!emit(bytes.copyOfRange(offset,end))) return false
            offset=end
        }
        return true
    }
    private fun probe(data: Bundle,out: DataOutputStream,id: Int) {
        val p=Profile.parse(JSONObject(data.getString("profile") ?: "{}"))
        neural.close();NativeControl.setProfilePrefix("")
        val devices=JSONArray(NativeControl.devices())
        val candidates=JSONArray()
        val report=JSONObject().put("appVersion",packageManager.getPackageInfo(packageName,0).versionName).put("providers",JSONArray(NativeControl.providers())).put("devices",devices)
            .put("candidates",candidates).put("speechModelCandidate","Matcha-TTS / HiFi-GAN")
            .put("targetDevice","google-edgetpu").put("targetSpeechStage","vocoder")
            .put("targetRuntime","LiteRT NNAPI delegate, CPU reference device disabled")
        var best="cpu";var bestScore=Double.MAX_VALUE
        val hardware=(0 until devices.length()).any { devices.getJSONObject(it).let { d -> d.optString("name")=="google-edgetpu" && d.optInt("type")==4 } }
        val preferTpu=data.getBoolean("preferTpu")
        report.put("preferTpu",preferTpu)
        val choices=if(preferTpu) listOf("matcha-cpu","matcha-tpu") else listOf("cpu")
        val reference=mutableMapOf<String,FloatArray>()
        var tpuPassed=false
        for(backend in choices) {
            if(cancelled.contains(id)) return
            val item=JSONObject().put("backend",backend).put("modelFamily",if(backend=="cpu") "Kokoro" else "Matcha-TTS")
            candidates.put(item)
            item.put("eligible",false).put("status","Preparing")
            report.put("recommended",if(preferTpu) "cpu" else best).put("phase","Initializing $backend").put("running",true)
            ComputeWire.info(out,report.toString())
            if(backend=="matcha-tpu" && !hardware) {
                item.put("eligible",false).put("reason","The exact google-edgetpu accelerator was not reported")
            } else try {
                val threads=EngineSettings(this).threads(backend)
                val created=SystemClock.elapsedRealtime();val tts=neural.get(p.speaker>=20,backend,threads)
                item.put("loadMs",SystemClock.elapsedRealtime()-created)
                val phrases=listOf("Ready.","Please preserve the beginning of every word.","Kentucky has one hundred and twenty counties, and this voice is ready for the next sentence.")
                val times=mutableListOf<Long>();var generation=0L;var duration=0.0;var minimumCorrelation=1.0;var minimumEnergyRatio=Double.MAX_VALUE;var maximumEnergyRatio=0.0
                for((n,phrase) in phrases.withIndex()) {
                    if(cancelled.contains(id)) return
                    val start=SystemClock.elapsedRealtime();var firstMs=-1L;var healthy=true
                    val audio=tts.generateWithCallback(phrase,p.speaker,(p.rate/p.pitch).coerceIn(.2f,5f)) { samples ->
                        if(firstMs<0) firstMs=SystemClock.elapsedRealtime()-start
                        if(!WaveHealth.valid(samples)) healthy=false
                        if(cancelled.contains(id) || !healthy) 0 else 1
                    }
                    check(healthy && WaveHealth.valid(audio.samples)) { "Waveform validation failed" }
                    if(backend=="matcha-cpu") reference[phrase]=audio.samples
                    if(backend=="matcha-tpu") {
                        val expected=reference[phrase] ?: error("CPU reference waveform missing")
                        val correlation=WaveComparison.correlation(expected,audio.samples)
                        minimumCorrelation=minOf(minimumCorrelation,correlation)
                        val ratio=WaveComparison.rmsRatio(expected,audio.samples)
                        minimumEnergyRatio=minOf(minimumEnergyRatio,ratio);maximumEnergyRatio=maxOf(maximumEnergyRatio,ratio)
                        check(ratio in .75..1.33) { "TPU waveform energy differs from CPU reference ($ratio)" }
                        check(correlation>=.98) { "TPU waveform differs from the same-model CPU reference ($correlation)" }
                    }
                    if(n>0) { times.add(firstMs);generation+=SystemClock.elapsedRealtime()-start;duration+=audio.samples.size.toDouble()/audio.sampleRate }
                }
                val partitions=tts.hardwarePartitions();val operators=tts.hardwareOperators()
                val eligible=backend!="matcha-tpu" || (partitions>0 && operators>0 && minimumCorrelation>=.98)
                val ttfa=times.average();val rtf=generation/1000.0/duration
                item.put("threads",threads).put("firstAudioMs",ttfa).put("rtf",rtf).put("eligible",eligible)
                if(backend=="matcha-tpu") {
                    item.put("targetDevice","google-edgetpu").put("speechStage","vocoder")
                        .put("delegatedPartitions",partitions).put("delegatedOperators",operators)
                        .put("minimumCpuReferenceCorrelation",minimumCorrelation).put("minimumCpuReferenceRmsRatio",minimumEnergyRatio)
                        .put("maximumCpuReferenceRmsRatio",maximumEnergyRatio).put("speechStageExecutionVerified",eligible)
                    tpuPassed=eligible
                }
                val score=ttfa+rtf*500
                if(eligible && score<bestScore*.95) { bestScore=score;best=backend }
            } catch(e: Exception) { item.put("eligible",false).put("reason",e.message ?: "Provider failed") }
            finally { neural.close() }
            item.put("status","Complete")
            report.put("recommended",if(preferTpu) "cpu" else best).put("phase","Tested $backend").put("running",true)
            ComputeWire.info(out,report.toString())
        }
        if(preferTpu) best=if(tpuPassed) "matcha-tpu" else "cpu"
        report.put("recommended",best).put("tpuSpeechStageVerified",tpuPassed).put("phase","Preparing selected voice").put("running",true)
        ComputeWire.info(out,report.toString())
        // Leave the selected model resident and warmed, avoiding a second cold load.
        val threads=EngineSettings(this).threads(best)
        try { neural.get(p.speaker>=20,best,threads).generateWithCallback("Ready.",p.speaker,1f) { 0 } }
        catch(e: Exception) { best="cpu";neural.close();report.put("preparationError",e.message) }
        report.put("recommended",best).put("phase","Complete").put("running",false)
        ComputeWire.info(out,report.toString())
    }
    override fun onDestroy() {
        for(id in handles.keys) { cancelled.add(id);try { handles[id]?.close() } catch(_:Exception) {} }
        worker.execute { neural.close() };worker.shutdown();super.onDestroy()
    }
}
