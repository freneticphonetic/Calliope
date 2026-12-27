package dev.alex.calliope

import java.io.DataInputStream
import java.io.DataOutputStream

/** Small framed records over an OS pipe: audio never approaches Binder's payload limit. */
object ComputeWire {
    const val SYNTH=1; const val PROBE=2; const val CANCEL=3
    const val START=1; const val AUDIO=2; const val INFO=3; const val END=4; const val ERROR=5; const val PID=6; const val LEAD=7
    const val MAX_AUDIO=262144
    sealed class Packet {
        data class Start(val sampleRate: Int): Packet()
        data class Lead(val bytes: Int): Packet()
        data class ProcessId(val pid: Int): Packet()
        data class Audio(val bytes: ByteArray): Packet()
        data class Info(val json: String): Packet()
        data class Error(val message: String): Packet()
        data object End: Packet()
    }
    fun read(input: DataInputStream): Packet = when(input.readInt()) {
        PID -> Packet.ProcessId(input.readInt().also { require(it>0) })
        LEAD -> Packet.Lead(input.readInt().also { require(it in 0..115200 && it%2==0) })
        START -> Packet.Start(input.readInt().also { require(it in 8000..192000) })
        AUDIO -> {
            val n=input.readInt(); require(n in 2..MAX_AUDIO && n%2==0)
            Packet.Audio(ByteArray(n).also { input.readFully(it) })
        }
        INFO -> Packet.Info(input.readUTF())
        ERROR -> Packet.Error(input.readUTF())
        END -> Packet.End
        else -> error("Invalid compute protocol record")
    }
    fun lead(out: DataOutputStream,bytes: Int) { require(bytes in 0..115200 && bytes%2==0);out.writeInt(LEAD);out.writeInt(bytes);out.flush() }
    fun pid(out: DataOutputStream,pid: Int) { out.writeInt(PID);out.writeInt(pid);out.flush() }
    fun start(out: DataOutputStream, rate: Int) { out.writeInt(START); out.writeInt(rate); out.flush() }
    fun audio(out: DataOutputStream, bytes: ByteArray) {
        require(bytes.size%2==0)
        var offset=0
        while(offset<bytes.size) {
            val size=minOf(MAX_AUDIO,bytes.size-offset)
            out.writeInt(AUDIO); out.writeInt(size); out.write(bytes,offset,size); out.flush(); offset+=size
        }
    }
    fun info(out: DataOutputStream,json: String) { out.writeInt(INFO); out.writeUTF(json); out.flush() }
    fun end(out: DataOutputStream) { out.writeInt(END); out.flush() }
    fun error(out: DataOutputStream,message: String) { out.writeInt(ERROR); out.writeUTF(message.take(2000)); out.flush() }
}

object WaveHealth {
    fun valid(samples: FloatArray): Boolean {
        if(samples.isEmpty()) return false
        var rail=0; var peak=0f
        for(s in samples) {
            if(!s.isFinite()) return false
            val a=kotlin.math.abs(s); if(a>=.999f) rail++; if(a>peak) peak=a
        }
        return peak>1e-6f && rail.toDouble()/samples.size<.10
    }
}

object WaveComparison {
    fun correlation(reference: FloatArray, actual: FloatArray): Double {
        if(reference.size!=actual.size || reference.isEmpty()) return -1.0
        var xx=0.0;var yy=0.0;var xy=0.0
        for(i in reference.indices) {
            val x=reference[i].toDouble();val y=actual[i].toDouble()
            if(!x.isFinite() || !y.isFinite()) return -1.0
            xx+=x*x;yy+=y*y;xy+=x*y
        }
        return if(xx>0 && yy>0) xy/kotlin.math.sqrt(xx*yy) else -1.0
    }
}

fun WaveComparison.rmsRatio(reference: FloatArray,actual: FloatArray): Double {
    if(reference.size!=actual.size || reference.isEmpty()) return -1.0
    var expected=0.0;var measured=0.0
    for(i in reference.indices) {
        if(!reference[i].isFinite() || !actual[i].isFinite()) return -1.0
        expected+=reference[i].toDouble()*reference[i];measured+=actual[i].toDouble()*actual[i]
    }
    return if(expected>0) kotlin.math.sqrt(measured/expected) else -1.0
}
