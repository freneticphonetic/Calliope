package dev.alex.calliope

import android.content.Context
import com.google.mediapipe.tasks.audio.texttospeech.TextToSpeech as KokoroTask
import com.google.mediapipe.tasks.audio.texttospeech.TextToSpeechOptions
import com.google.mediapipe.tasks.audio.texttospeech.SynthesisOptions
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.k2fsa.sherpa.onnx.GeneratedAudio
import java.io.File

/** StoryShelf 0.5.5's incremental Kokoro path, under the native-owner executor.
 * GPU is requested, not asserted as measured hardware execution. */
class StreamingKokoroSpeech(private val context: Context) : SpeechModel {
    private var engine: KokoroTask? = null
    private var engineSpeed = 1f
    private fun ensure(speed: Float): KokoroTask {
        engine?.takeIf { engineSpeed == speed }?.let { return it }
        release()
        val name="kokoro_int8_gpu_fp16.litertlm"
        val model=ModelInstallation.ensure(File(context.noBackupFilesDir,"kokoro-stream-v1"),"1ef178b1",mapOf(
            name to "1ef178b127ec48c737daf17eabb4cea5f6b3ffbc510aced270fe5c267bbeac52"
        )) { dir -> context.assets.open("streaming/$name").use { src -> File(dir,name).outputStream().use { src.copyTo(it) } } }
        val options=TextToSpeechOptions(
            baseOptions=BaseOptions.builder().setModelAssetPath(File(model,name).absolutePath).setDelegate(Delegate.GPU).build(),
            defaultVoiceId=Voices.ids[3],speakingRate=speed,cacheDir=context.cacheDir.absolutePath)
        val task=KokoroTask.create(options)
        try {
            val available=task.listVoices().map { it.voiceId }.toSet()
            check(Voices.ids.all { it in available }) { "Streaming model lacks an existing English voice" }
        } catch(e: Exception) { task.close();throw e }
        engineSpeed=speed;engine=task;return task
    }
    override fun sampleRate()=24000
    override fun generate(text: String,sid: Int,speed: Float): GeneratedAudio {
        val audio=ensure(speed).synthesize(text,SynthesisOptions(voiceId=Voices.ids[sid.coerceIn(Voices.ids.indices)]))
        return GeneratedAudio(audio.samples,audio.sampleRateHz)
    }
    override fun generateWithCallback(text: String,sid: Int,speed: Float,callback: (FloatArray)->Int): GeneratedAudio {
        val task=ensure(speed)
        var heard=false;var completed=false;var stopped=false
        // The caller consumes PCM immediately; never accumulate a second waveform.
        task.openStream(text,SynthesisOptions(voiceId=Voices.ids[sid.coerceIn(Voices.ids.indices)]),true).use { stream ->
            while(true) {
                val chunk=stream.readNext() ?: break
                if(chunk.samples.isNotEmpty()) {
                    check(chunk.sampleRateHz==24000) { "Streaming voice sample rate changed" }
                    heard=true
                    if(callback(chunk.samples)==0) { stopped=true;stream.cancel();break }
                }
                if(chunk.isFinal) { completed=true;break }
            }
        }
        check(heard && (completed || stopped)) { "Streaming voice returned incomplete audio" }
        return GeneratedAudio(FloatArray(0),24000)
    }
    override fun release() { engine?.close();engine=null }
}
