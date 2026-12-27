package dev.alex.calliope

import android.media.AudioFormat
import android.speech.tts.*
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.Executors
import android.util.Log

class CalliopeService: TextToSpeechService() {
    private val generation = AtomicInteger()
    private lateinit var compute: ComputeClient
    private val worker=Executors.newSingleThreadExecutor { runnable -> Thread(runnable,"Calliope-audio-delivery") }
    override fun onCreate() { super.onCreate();EngineSettings(this).useStreamingDefaultOnce();compute=ComputeClient(this) }
    override fun onGetLanguage() = arrayOf("eng","USA","")
    override fun onIsLanguageAvailable(lang: String?, country: String?, variant: String?): Int {
        if(lang !in listOf("eng","en")) return TextToSpeech.LANG_NOT_SUPPORTED
        return if(country.isNullOrEmpty()) TextToSpeech.LANG_AVAILABLE else if(country in listOf("USA","US","GBR","GB")) TextToSpeech.LANG_COUNTRY_AVAILABLE else TextToSpeech.LANG_AVAILABLE
    }
    override fun onLoadLanguage(lang: String?, country: String?, variant: String?) = onIsLanguageAvailable(lang,country,variant)
    override fun onGetVoices(): MutableList<Voice> = (listOf(Voice("calliope-custom",if(Profiles(this).current().speaker>=20) Locale.UK else Locale.US,Voice.QUALITY_HIGH,Voice.LATENCY_NORMAL,false,emptySet())) + Voices.names.mapIndexed { i,_ ->
        Voice("calliope-$i",if(i<20) Locale.US else Locale.UK,Voice.QUALITY_HIGH,Voice.LATENCY_NORMAL,false,emptySet())
    }).toMutableList()
    override fun onGetDefaultVoiceNameFor(lang: String?, country: String?, variant: String?): String? =
        if(onIsLanguageAvailable(lang,country,variant)>=0) "calliope-custom" else null
    override fun onIsValidVoiceName(name: String?): Int = if(name=="calliope-custom" || Voices.id(name)!=null) TextToSpeech.SUCCESS else TextToSpeech.ERROR
    override fun onLoadVoice(name: String?) = onIsValidVoiceName(name)
    override fun onStop() { generation.incrementAndGet();compute.cancelActive() }
    @Synchronized override fun onSynthesizeText(request: SynthesisRequest, callback: SynthesisCallback) {
        val calledAt=android.os.SystemClock.elapsedRealtime()
        val ticket=generation.get()
        fun cancelled() = generation.get()!=ticket
        var outputJob=0;var callbackStartMs=-1L;var firstAcceptedMs=-1L
        var writeNanos=0L;var maxWriteNanos=0L
        val profile=Profiles(this).current()
        val delivery=SynthesisDelivery(object: SynthesisDelivery.Sink {
            override val maxBytes get()=callback.maxBufferSize
            override fun start(sampleRate: Int): Boolean {
                val result=callback.start(sampleRate,AudioFormat.ENCODING_PCM_16BIT,1)==TextToSpeech.SUCCESS
                callbackStartMs=android.os.SystemClock.elapsedRealtime()-calledAt
                return result
            }
            override fun audio(bytes: ByteArray,offset: Int,size: Int): Boolean {
                val before=System.nanoTime()
                val result=callback.audioAvailable(bytes,offset,size)==TextToSpeech.SUCCESS
                val elapsed=System.nanoTime()-before;writeNanos+=elapsed;maxWriteNanos=maxOf(maxWriteNanos,elapsed)
                if(result && firstAcceptedMs<0) firstAcceptedMs=android.os.SystemClock.elapsedRealtime()-calledAt
                return result
            }
            override fun error(code: Int)=callback.error(code)
            override fun done() { callback.done() }
        },::cancelled,profile.onsetMs,TextToSpeech.ERROR_SYNTHESIS)
        if(onIsLanguageAvailable(request.language,request.country,request.variant)<0 ||
            (onIsValidVoiceName(request.voiceName)!=TextToSpeech.SUCCESS && !request.voiceName.isNullOrEmpty())) {
            delivery.fail(TextToSpeech.ERROR_INVALID_REQUEST);delivery.close();return
        }
        val text=AudioText.pronounce(request.charSequenceText.toString(),profile.dictionary)
        val sid=Voices.id(request.voiceName) ?: profile.speaker
        val pitch=(profile.pitch*request.pitch/100f).coerceIn(0.6f,1.6f)
        val rate=(profile.rate*request.speechRate/100f).coerceIn(0.35f,3f)
        val stream=SpeechStream(worker,::cancelled)
        try {
            stream.start { output ->
                val settings=EngineSettings(this)
                val selected=settings.resolveBackend()
                val backend=if(Voices.id(request.voiceName)!=null && selected.startsWith("matcha")) "kokoro-stream" else selected
                val data=android.os.Bundle().apply {
                    putString("profile",profile.copy(speaker=sid).json().toString())
                    putString("text",text);putString("backend",backend)
                    putString("requestedVoice",request.voiceName ?: "calliope-custom")
                    putBoolean("explicitVoiceOverride",Voices.id(request.voiceName)!=null)
                    putInt("threads",settings.threads(backend));putFloat("rate",rate);putFloat("pitch",pitch)
                    putLong("requestedAt",calledAt)
                }
                compute.synthesize(data,output,settings)
            }
            consume@ while(!cancelled()) {
                when(val event=stream.next() ?: break) {
                    is SpeechStream.Event.Job -> outputJob=event.id
                    is SpeechStream.Event.Start -> if(!delivery.start(event.sampleRate)) break@consume
                    is SpeechStream.Event.Lead -> delivery.leading(event.bytes)
                    is SpeechStream.Event.Audio -> if(event.bytes.isNotEmpty() && !delivery.audio(event.bytes)) break@consume
                    SpeechStream.Event.End -> {
                        if(!cancelled()) {
                            delivery.finish()
                            if(outputJob>0) EngineSettings(this).recordInfo(org.json.JSONObject().put("job",outputJob)
                                .put("callbackStartMs",callbackStartMs).put("requestToFirstPcmAcceptedMs",firstAcceptedMs)
                                .put("audioAvailableWallMs",writeNanos/1e6).put("maxAudioAvailableCallMs",maxWriteNanos/1e6).toString())
                        }
                        break@consume
                    }
                    is SpeechStream.Event.Failure -> {
                        Log.e("Calliope","Local synthesis failed",event.cause)
                        if(!cancelled()) delivery.fail(TextToSpeech.ERROR_SYNTHESIS)
                        break@consume
                    }
                }
            }
        } catch(e: Exception) {
            if(!cancelled()) delivery.fail(TextToSpeech.ERROR_SYNTHESIS)
        } finally { stream.close();compute.cancelActive();delivery.close() }
    }

    override fun onDestroy() {
        generation.incrementAndGet()
        compute.close();worker.shutdown()
        super.onDestroy()
    }
}
