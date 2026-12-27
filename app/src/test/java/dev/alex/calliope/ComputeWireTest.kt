package dev.alex.calliope
import org.junit.Test
import org.junit.Assert.*
import java.io.*

class ComputeWireTest {
    @Test fun largeAudioCrossesPipeProtocolExactlyOnceWithoutBinderSizedMessages() {
        val pcm=ByteArray(800000) { (it%127).toByte() }
        val bytes=ByteArrayOutputStream();val out=DataOutputStream(bytes)
        ComputeWire.start(out,24000);ComputeWire.info(out,"{\"backend\":\"cpu\"}");ComputeWire.audio(out,pcm);ComputeWire.end(out)
        val input=DataInputStream(ByteArrayInputStream(bytes.toByteArray()))
        assertEquals(24000,(ComputeWire.read(input) as ComputeWire.Packet.Start).sampleRate)
        assertTrue((ComputeWire.read(input) as ComputeWire.Packet.Info).json.contains("cpu"))
        val result=ByteArrayOutputStream();var count=0
        while(true) when(val p=ComputeWire.read(input)) {
            is ComputeWire.Packet.Audio -> { assertTrue(p.bytes.size<=ComputeWire.MAX_AUDIO);result.write(p.bytes);count++ }
            ComputeWire.Packet.End -> break
            else -> error("Unexpected packet")
        }
        assertEquals(4,count);assertArrayEquals(pcm,result.toByteArray())
    }
    @Test(expected=IllegalArgumentException::class) fun rejectsUnboundedAudioAllocation() {
        val bytes=ByteArrayOutputStream();val out=DataOutputStream(bytes)
        out.writeInt(ComputeWire.AUDIO);out.writeInt(Int.MAX_VALUE)
        ComputeWire.read(DataInputStream(ByteArrayInputStream(bytes.toByteArray())))
    }
    @Test(expected=EOFException::class) fun nativeProcessDeathProducesEofInsteadOfFalseSuccess() {
        val bytes=ByteArrayOutputStream();val out=DataOutputStream(bytes)
        ComputeWire.start(out,24000);out.writeInt(ComputeWire.AUDIO);out.writeInt(100);out.write(ByteArray(20))
        val input=DataInputStream(ByteArrayInputStream(bytes.toByteArray()))
        ComputeWire.read(input);ComputeWire.read(input)
    }
    @Test fun rejectsInvalidNativeWaveformsBeforePlayback() {
        assertFalse(WaveHealth.valid(floatArrayOf(Float.NaN,.1f)))
        assertFalse(WaveHealth.valid(floatArrayOf(Float.POSITIVE_INFINITY)))
        assertFalse(WaveHealth.valid(FloatArray(20000) { 1f }))
        assertFalse(WaveHealth.valid(FloatArray(20000)))
        assertTrue(WaveHealth.valid(FloatArray(20000) { kotlin.math.sin(it*.1).toFloat()*.3f }))
    }
    @Test fun onsetHintsRoundTripBeforeSmallAudioPackets() {
        val bytes=ByteArrayOutputStream();val out=DataOutputStream(bytes)
        ComputeWire.lead(out,3840);ComputeWire.audio(out,byteArrayOf(1,0))
        val input=DataInputStream(ByteArrayInputStream(bytes.toByteArray()))
        assertEquals(3840,(ComputeWire.read(input) as ComputeWire.Packet.Lead).bytes)
        assertArrayEquals(byteArrayOf(1,0),(ComputeWire.read(input) as ComputeWire.Packet.Audio).bytes)
    }

}
