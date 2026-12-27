package dev.alex.calliope
import com.k2fsa.sherpa.onnx.*
interface SpeechModel {
    fun sampleRate(): Int
    fun generateWithCallback(text: String,sid: Int,speed: Float,callback: (FloatArray)->Int): GeneratedAudio
    fun generate(text: String,sid: Int,speed: Float)=generateWithCallback(text,sid,speed) { 1 }
    fun release()
    fun hardwareOperators(): Int=0
    fun hardwarePartitions(): Int=0
}
class KokoroSpeech(private val delegate: OfflineTts): SpeechModel {
    override fun sampleRate()=delegate.sampleRate()
    override fun generateWithCallback(text: String,sid: Int,speed: Float,callback: (FloatArray)->Int)=delegate.generateWithCallback(text,sid,speed,NativeAudioCallback(callback))
    override fun release()=delegate.release()
}
