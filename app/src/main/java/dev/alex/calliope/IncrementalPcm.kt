package dev.alex.calliope

import java.io.ByteArrayOutputStream
import kotlin.math.*

/** Carry interpolation phase across neural frames, including quiet frames.
 * Only the previous sample is retained; there is no whole-passage audio buffer. */
class IncrementalPcm(private val pitch: Float, private val gain: Float) {
    init { require(pitch.isFinite() && pitch > 0 && gain.isFinite()) }
    private var frames = 0L
    private var outputFrames = 0L
    private var last = 0f
    private var finished = false
    fun push(samples: FloatArray): ByteArray {
        check(!finished)
        if(samples.isEmpty()) return ByteArray(0)
        require(samples.all { it.isFinite() })
        val begin = frames
        val end = begin + samples.size
        val out = ByteArrayOutputStream()
        fun at(index: Long) = if(index < begin) last else samples[(index-begin).toInt()]
        while(true) {
            val position=outputFrames.toDouble()*pitch
            val left=floor(position).toLong()
            if(left+1 >= end) break
            val blend=(position-left).toFloat()
            write(out,at(left)*(1-blend)+at(left+1)*blend)
            outputFrames++
        }
        frames=end;last=samples.last()
        return out.toByteArray()
    }
    fun finish(): ByteArray {
        check(!finished);finished=true
        val out=ByteArrayOutputStream()
        if(frames>0) {
            val target=maxOf(1L,ceil(frames.toDouble()/pitch).toLong())
            while(outputFrames<target) { write(out,last);outputFrames++ }
        }
        return out.toByteArray()
    }
    private fun write(out: ByteArrayOutputStream, sample: Float) {
        val value=(sample*gain).coerceIn(-1f,1f)
        val pcm=(if(value.isFinite()) value*32767 else 0f).toInt()
        out.write(pcm and 255);out.write((pcm shr 8) and 255)
    }
}
