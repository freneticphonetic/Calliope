package dev.alex.calliope
import com.k2fsa.sherpa.onnx.*
import org.junit.Test
import org.junit.Assume.assumeTrue
import org.junit.Assert.*
import java.io.File
/** Host-only comparison, not a Pixel latency promise. */
class NativeStartupBenchmarkTest {
 @Test fun measureFirstPhraseCosts() {
  val root=System.getProperty("calliope.hostAssets");assumeTrue(root!=null)
  val tts=OfflineTts(config=OfflineTtsConfig(model=OfflineTtsModelConfig(kokoro=OfflineTtsKokoroModelConfig(model="$root/model.onnx",voices="$root/voices.bin",tokens="$root/tokens.txt",dataDir="$root/espeak-ng-data",dictDir="$root/dict",lexicon="$root/lexicon-us-en.txt"),numThreads=4),maxNumSentences=1,silenceScale=1f))
  try {
   tts.generate("Ready.",3,1f)
   val phrases=listOf("Please preserve the beginning", "Please preserve the beginning of every word.", "Before we begin, take a quiet breath and listen to the first words. The voice should continue smoothly.")
   val rows=phrases.map { text ->
    var firstMs=0.0;val started=System.nanoTime()
    val audio=tts.generateWithCallback(text,3,1f,NativeAudioCallback { samples -> if(firstMs==0.0) firstMs=(System.nanoTime()-started)/1e6;1 })
    assertTrue(audio.samples.isNotEmpty())
    """{"characters":${text.length},"first_ms":$firstMs,"audio_seconds":${audio.samples.size.toDouble()/audio.sampleRate}}"""
   }
   val out=System.getProperty("calliope.startupOutput") ?: generateSequence(File(root!!)) { it.parentFile }.elementAt(5).resolve("STARTUP-BASELINE.json").path
   File(out).writeText("""{"environment":"Linux host CPU; not Pixel","phrases":[${rows.joinToString(",")}] }""")
   println(rows.joinToString("\n"))
  } finally { tts.release() }
 }
}
