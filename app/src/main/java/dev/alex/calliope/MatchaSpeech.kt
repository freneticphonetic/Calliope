package dev.alex.calliope

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import kotlin.math.*
import com.k2fsa.sherpa.onnx.GeneratedAudio

/** Adapted from the Google AI Edge Matcha example (Apache-2.0).
 * Original calliope changes GPL-3.0-or-later. Only the vocoder is delegated to
 * the explicitly named Pixel TPU; other stages remain on optimized CPU. */
class MatchaSpeech(private val directory: File,threads: Int,chip: Boolean): SpeechModel {
    private val g2p=MatchaG2P(directory,threads)
    private val embeddings=ByteBuffer.wrap(File(directory,"emb.bin").readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().let { b -> FloatArray(b.remaining()).also { b.get(it) } }
    private val textEncoder=TpuGraph(File(directory,"matcha_textenc_fp16.tflite"),threads)
    private val decoder=TpuGraph(File(directory,"matcha_decoder_fp16.tflite"),threads)
    private val vocoder=try { TpuGraph(File(directory,"matcha_vocoder_fp16.tflite"),threads,chip) }
        catch(e: Exception) { textEncoder.close();decoder.close();g2p.close();throw e }
    override fun sampleRate()=22050
    override fun hardwareOperators()=vocoder.delegatedOperators
    override fun hardwarePartitions()=vocoder.delegatedPartitions
    override fun generateWithCallback(text: String,sid: Int,speed: Float,callback: (FloatArray)->Int): GeneratedAudio {
        val blocks=mutableListOf<FloatArray>()
        fun speak(part: String): Boolean {
            val wave=try { render(g2p.phonemize(part),speed,part.hashCode().toLong()) }
            catch(_: SpeechCapacity) {
                // Split text at word boundaries, never truncate phonemes or audio.
                val (left,right)=SpeechLimits.split(part)
                if(!speak(left)) return false
                return speak(right)
            }
            blocks.add(wave)
            return callback(wave)!=0
        }
        speak(text.trim())
        val joined=FloatArray(blocks.sumOf { it.size });var offset=0
        for(wave in blocks) { wave.copyInto(joined,offset);offset+=wave.size }
        return GeneratedAudio(joined,sampleRate())
    }
    private fun render(phonemes: IntArray,speed: Float,seed: Long): FloatArray {
        SpeechLimits.checkPhonemes(phonemes.size)
        val count=phonemes.size*2+1
        val ids=IntArray(256)
        for(i in phonemes.indices) ids[i*2+1]=phonemes[i]
        val mask=FloatArray(256) { if(it<count) 1f else 0f }
        val embedded=FloatArray(256*192)
        for(i in ids.indices) embeddings.copyInto(embedded,i*192,ids[i]*192,ids[i]*192+192)
        val encoded=textEncoder.run(embedded,mask);val mu=encoded[0];val logw=encoded[1]
        val cumulative=FloatArray(256);var total=0f
        for(i in 0 until 256) {
            check(logw[i].isFinite()) { "Invalid duration prediction" }
            total+=ceil(exp(logw[i])*mask[i])*.95f/speed
            cumulative[i]=total
        }
        val length=SpeechLimits.frames(total);val muY=FloatArray(80*512);var phoneme=0
        for(frame in 0 until length) {
            while(phoneme<255 && cumulative[phoneme]<=frame) phoneme++
            for(c in 0 until 80) muY[c*512+frame]=mu[c*256+phoneme]
        }
        val melMask=FloatArray(512) { if(it<length) 1f else 0f }
        val random=Random(seed);val x=FloatArray(80*512)
        for(c in 0 until 80) for(frame in 0 until length) x[c*512+frame]=random.nextGaussian().toFloat()
        repeat(10) { step ->
            val time=FloatArray(160)
            for(i in 0 until 80) {
                val angle=(1000.0*(step/10f)*exp(i*(-ln(10000.0)/79))).toFloat()
                time[i]=sin(angle);time[i+80]=cos(angle)
            }
            val velocity=decoder.run(x,muY,time,melMask)[0]
            for(i in x.indices) x[i]+=.1f*velocity[i]
        }
        val mel=FloatArray(80*512)
        for(c in 0 until 80) for(frame in 0 until length) mel[c*512+frame]=x[c*512+frame]*2.116101f-5.536622f
        val wave=vocoder.run(mel)[0]
        return wave.copyOfRange(0,length*256)
    }
    override fun release() { vocoder.close();decoder.close();textEncoder.close();g2p.close() }
}
