package dev.alex.calliope

import com.k2fsa.sherpa.onnx.*
import org.junit.Test
import org.junit.Assume.assumeTrue
import org.junit.Assert.*
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.locks.LockSupport

/** Optional host integration check with the actual JNI API, voice/model and profile.
 * A paced sink models Android's 500 ms audio backpressure. No device speed is inferred. */
class NativePipelineTest {
    private class PacedSink(private val sr: Int, val start: Long=System.nanoTime()) {
        var end=0L; var firstMs=0.0; var starvationMs=0.0; var audioSeconds=0.0
        fun feed(bytes: ByteArray) {
            for(offset in bytes.indices step 8192) {
                val size=minOf(8192,bytes.size-offset)
                while(end-System.nanoTime()>500_000_000L) LockSupport.parkNanos((end-System.nanoTime()-500_000_000L).coerceAtLeast(0))
                val now=System.nanoTime()
                if(end==0L) firstMs=(now-start)/1e6
                else if(now-end>20_000_000L) starvationMs+=(now-end)/1e6
                val duration=(size/2.0/sr*1e9).toLong()
                end=maxOf(now,end)+duration; audioSeconds+=size/2.0/sr
            }
        }
        fun json()="""{"first_audio_ms":$firstMs,"starvation_ms_over_20ms":$starvationMs,"audio_seconds":$audioSeconds}"""
    }
    @Test fun compareSequentialAndPipelinedDeliveryWithRealNativeSynthesis() {
        val path=System.getProperty("calliope.hostAssets")
        assumeTrue("Set -PhostNativeDir to run actual JNI synthesis",path!=null)
        val text="Please preserve the beginning of every word. This voice is ready for the next sentence. A quiet moment, and a voice of your own."
        fun make(threads: Int,silence: Float)=OfflineTts(config=OfflineTtsConfig(model=OfflineTtsModelConfig(
            kokoro=OfflineTtsKokoroModelConfig(model="$path/model.onnx",voices="$path/voices.bin",tokens="$path/tokens.txt",dataDir="$path/espeak-ng-data",dictDir="$path/dict",lexicon="$path/lexicon-us-en.txt"),numThreads=threads),silenceScale=silence))
        val pitch=.981f; val speed=1.235f/pitch
        val old=make(2,.2f)
        val before=PacedSink(old.sampleRate())
        try {
            for(part in text.split(Regex("(?<=[.!?])\\s+"))) before.feed(AudioText.pcm(old.generate(part,1,speed).samples,pitch,1.06f))
        } finally { old.release() }
        val executor=Executors.newSingleThreadExecutor()
        val tts=make(4,1f)
        // The update performs this during connection; time from active request starts below.
        tts.generate("Ready.",1,1f)
        val after=PacedSink(tts.sampleRate())
        val stream=SpeechStream(executor) { false }
        val guard=OnsetGuard(tts.sampleRate(),80)
        try {
            stream.start { output ->
                var first=true
                for(part in AudioText.chunks(text)) {
                    tts.generateWithCallback(part,1,speed,NativeAudioCallback { samples ->
                        val clean=AudioText.compactDigitalSilence(samples,tts.sampleRate(),first); first=false
                        if(output.emit(SpeechStream.Event.Audio(AudioText.pcm(clean,pitch,1.06f)))) 1 else 0
                    })
                }
            }
            consume@ while(true) when(val e=stream.next()) {
                is SpeechStream.Event.Audio -> { after.feed(guard.beforeFirstAudio(e.bytes)); after.feed(e.bytes) }
                SpeechStream.Event.End -> break@consume
                is SpeechStream.Event.Failure -> throw e.cause
                else -> error("Unexpected event")
            }
            assertTrue(before.audioSeconds>1)
            assertTrue(after.audioSeconds>1)
            // The integration check asserts correct nonempty completion. Timing is
            // recorded rather than asserting a speedup sensitive to host contention.
            val result="""{"environment":"Linux x86_64 host; simulated paced sink, not Pixel 9","profile":{"speaker":1,"rate":1.235,"pitch":0.981,"gain":1.06,"pause_ms":0},"sequential_v01":${before.json()},"pipelined_v02_warm":${after.json()}}"""
            File(requireNotNull(System.getProperty("calliope.benchmarkOutput"))).writeText(result)
            println(result)
        } finally { stream.close(); executor.shutdown(); executor.awaitTermination(10,java.util.concurrent.TimeUnit.SECONDS); tts.release() }
    }
}
