package dev.alex.calliope

import com.k2fsa.sherpa.onnx.*
import org.junit.Test
import org.junit.Assume.assumeTrue
import org.junit.Assert.*
import java.io.*
import java.util.concurrent.*
import java.util.concurrent.locks.LockSupport

/** Compare actual same-model inference through a paced Android-like sink. */
class NativeFlowBenchmarkTest {
 private class Sink(val rate: Int) {
  val start=System.nanoTime();var end=0L;var firstMs=-1.0;var gaps=0.0
  val audio=ByteArrayOutputStream()
  fun feed(bytes: ByteArray) {
   for(offset in bytes.indices step 8192) {
    val count=minOf(8192,bytes.size-offset)
    while(end-System.nanoTime()>500_000_000L) LockSupport.parkNanos((end-System.nanoTime()-500_000_000L).coerceAtLeast(0))
    val now=System.nanoTime()
    if(firstMs<0) firstMs=(now-start)/1e6 else if(now-end>20_000_000L) gaps+=(now-end)/1e6
    end=maxOf(end,now)+(count/2.0/rate*1e9).toLong();audio.write(bytes,offset,count)
   }
  }
  fun wav(file: File) {
   val bytes=audio.toByteArray();val out=DataOutputStream(file.outputStream())
   fun word(x: Int) { out.writeByte(x);out.writeByte(x shr 8) }
   fun long(x: Int) { word(x);word(x shr 16) }
   out.use { it.writeBytes("RIFF");long(36+bytes.size);it.writeBytes("WAVEfmt ");long(16);word(1);word(1);long(rate);long(rate*2);word(2);word(16);it.writeBytes("data");long(bytes.size);it.write(bytes) }
  }
 }
 @Test fun comparePreviousPipelineAndAdaptiveProgressiveFlow() {
  val root=System.getProperty("calliope.hostAssets");assumeTrue(root!=null)
  val project=generateSequence(File(root!!)) { it.parentFile }.elementAt(5)
  val tts=OfflineTts(config=OfflineTtsConfig(model=OfflineTtsModelConfig(kokoro=OfflineTtsKokoroModelConfig(model="$root/model.onnx",voices="$root/voices.bin",tokens="$root/tokens.txt",dataDir="$root/espeak-ng-data",dictDir="$root/dict",lexicon="$root/lexicon-us-en.txt"),numThreads=4),maxNumSentences=1,silenceScale=1f))
  val text="Please preserve the beginning of every word. This voice is ready for the next sentence. A quiet moment, and a voice of your own."
  try {
   tts.generate("Ready.",3,1f)
   // Compare warmed paths; production 0.5 warms its codec during connection.
   PcmPackets.warm(tts.sampleRate(),1f,1f)
   AudioText.pcm(FloatArray(6000) { kotlin.math.sin(it*.071).toFloat()*.1f },1f,1f)
   val results=mutableListOf<String>()
   for(adaptive in listOf(false,true)) {
    val executor=Executors.newSingleThreadExecutor();val stream=SpeechStream(executor) { false }
    val legacy=ArrayBlockingQueue<SpeechStream.Event>(2)
    val sink=Sink(tts.sampleRate());val guard=OnsetGuard(tts.sampleRate(),80)
    var firstWaveMs=-1.0;var firstHandlingMs=-1.0;val lengths=mutableListOf<Int>()
    fun emit(e: SpeechStream.Event): Boolean { if(adaptive) return stream.emit(e);legacy.put(e);return true }
    fun produce() {
     val planner=FlowPlanner(text,adaptive);var first=true
     emit(SpeechStream.Event.Start(tts.sampleRate()))
     while(true) {
      val part=planner.next(System.nanoTime()/1_000_000) ?: break;lengths.add(part.length)
      val begin=System.nanoTime();var callbackNanos=0L
      tts.generateWithCallback(part,3,1f,NativeAudioCallback { samples ->
       val ready=System.nanoTime();if(firstWaveMs<0) firstWaveMs=(ready-sink.start)/1e6
       check(WaveHealth.valid(samples))
       if(adaptive) {
        val range=PcmPackets.range(samples,tts.sampleRate(),false)
        if(first) emit(SpeechStream.Event.Lead(PcmPackets.leadingBytes(samples,range,tts.sampleRate(),1f,1f)))
        PcmPackets.stream(samples,range,tts.sampleRate(),1f,1f) { bytes ->
         emit(SpeechStream.Event.Audio(bytes))
         if(firstHandlingMs<0) firstHandlingMs=(System.nanoTime()-ready)/1e6
         planner.emitted(bytes.size*500.0/tts.sampleRate(),System.nanoTime()/1_000_000);true
        }
       } else {
        val clean=AudioText.compactDigitalSilence(samples,tts.sampleRate(),first)
        emit(SpeechStream.Event.Audio(AudioText.pcm(clean,1f,1f)))
        if(firstHandlingMs<0) firstHandlingMs=(System.nanoTime()-ready)/1e6
       }
       first=false;callbackNanos+=System.nanoTime()-ready;1
      })
      planner.observed(part.length,((System.nanoTime()-begin-callbackNanos)/1_000_000).coerceAtLeast(0))
     }
    }
    try {
     if(adaptive) stream.start { produce() } else executor.submit { try { produce();emit(SpeechStream.Event.End) } catch(e: Exception) { emit(SpeechStream.Event.Failure(e)) } }
     consume@ while(true) when(val e=if(adaptive) stream.next() else legacy.take()) {
      is SpeechStream.Event.Audio -> { sink.feed(guard.beforeFirstAudio(e.bytes));sink.feed(e.bytes) }
      is SpeechStream.Event.Lead -> guard.hint(e.bytes)
      SpeechStream.Event.End -> break@consume
      is SpeechStream.Event.Failure -> throw e.cause
      else -> {}
     }
     assertTrue(sink.audio.size()>24000)
     sink.wav(File(project,if(adaptive) "FAST-FLOW-SAMPLE.wav" else "PREVIOUS-FLOW-SAMPLE.wav"))
     results.add("""{"adaptive":$adaptive,"first_wave_ms":$firstWaveMs,"first_pcm_queued_ms":${sink.firstMs},"first_wave_handling_ms":$firstHandlingMs,"starvation_ms_over_20ms":${sink.gaps},"audio_seconds":${sink.audio.size()/2.0/tts.sampleRate()},"chunk_characters":${lengths.joinToString(",",prefix="[",postfix="]")}}""")
    } finally { stream.close();executor.shutdown();executor.awaitTermination(10,TimeUnit.SECONDS) }
   }
   val report="""{"environment":"Linux x86_64 CPU; simulated 500 ms Android backpressure, not Pixel","model":"Original Kokoro, speaker 3, rate/pitch/gain 1, no added sentence pause; warmed model and codecs","runs":[${results.joinToString(",")}] }"""
   File(project,"FLOW-BENCHMARK.json").writeText(report);println(report)
  } finally { tts.release() }
 }
}
