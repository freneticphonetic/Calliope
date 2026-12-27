package dev.alex.calliope

import kotlin.math.*

/** Convert a generated waveform progressively: 5 ms opening packet, then 20 ms.
 * Every packet uses the same global resampling positions as the former encoder. */
object PcmPackets {
    fun warm(rate: Int,pitch: Float,gain: Float) {
        val samples=FloatArray(rate/4) { sin(it*.071).toFloat()*.1f }
        check(WaveHealth.valid(samples))
        val selected=range(samples,rate,false)
        leadingBytes(samples,selected,rate,pitch,gain)
        stream(samples,selected,rate,pitch,gain) { true }
    }
    data class Range(val start: Int,val end: Int) { val size get()=end-start }
    fun range(samples: FloatArray,rate: Int,preserveHead: Boolean): Range {
        var first=0
        while(first<samples.size && samples[first]==0f) first++
        if(first==samples.size) return Range(0,samples.size)
        var end=samples.size
        while(end>first && samples[end-1]==0f) end--
        val start=if(preserveHead) 0 else max(0,first-rate/50)
        return Range(start,min(samples.size,end+rate/25))
    }
    fun leadingBytes(samples: FloatArray,range: Range,rate: Int,pitch: Float,gain: Float): Int {
        if(range.size==0) return 0
        val count=min(max(1,(range.size/pitch).toInt()),rate*300/1000)
        var i=0
        while(i<count) {
            val pos=(i*pitch).coerceAtMost((range.size-1).toFloat())
            val a=pos.toInt();val f=pos-a
            val left=samples[range.start+a].takeIf { it.isFinite() } ?: 0f
            val right=samples[range.start+min(a+1,range.size-1)].takeIf { it.isFinite() } ?: 0f
            val value=(left*(1-f)+right*f)*gain
            val pcm=(if(value.isFinite()) value.coerceIn(-1f,1f)*32767 else 0f).toInt()
            if(pcm!=0) break
            i++
        }
        return i*2
    }
    fun stream(samples: FloatArray,range: Range,rate: Int,pitch: Float,gain: Float,emit: (ByteArray)->Boolean): Boolean {
        require(rate>0 && pitch.isFinite() && pitch>0 && gain.isFinite())
        require(range.start>=0 && range.end<=samples.size && range.end>=range.start)
        if(range.size==0) return true
        val count=max(1,(range.size/pitch).toInt())
        var offset=0
        while(offset<count) {
            val packetSamples=min(count-offset,max(1,rate*(if(offset==0) 5 else 20)/1000))
            val bytes=ByteArray(packetSamples*2)
            for(j in 0 until packetSamples) {
                val pos=((offset+j)*pitch).coerceAtMost((range.size-1).toFloat())
                val a=pos.toInt();val fraction=pos-a
                val left=samples[range.start+a].takeIf { it.isFinite() } ?: 0f
                val right=samples[range.start+min(a+1,range.size-1)].takeIf { it.isFinite() } ?: 0f
                val value=(left*(1-fraction)+right*fraction)*gain
                val pcm=(if(value.isFinite()) value.coerceIn(-1f,1f)*32767 else 0f).toInt()
                bytes[j*2]=pcm.toByte();bytes[j*2+1]=(pcm shr 8).toByte()
            }
            if(!emit(bytes)) return false
            offset+=packetSamples
        }
        return true
    }
}
