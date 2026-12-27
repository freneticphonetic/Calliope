package dev.alex.calliope

import org.junit.Assert.*
import org.junit.Test

class SynthesisDeliveryTest {
    private class Sink : SynthesisDelivery.Sink {
        override var maxBytes = 5
        val events = mutableListOf<String>()
        val pcm = mutableListOf<Byte>()
        var accept = true
        override fun start(sampleRate: Int): Boolean { events += "start:$sampleRate"; return true }
        override fun audio(bytes: ByteArray, offset: Int, size: Int): Boolean {
            check(size <= maxBytes && size % 2 == 0)
            events += "audio"; pcm.addAll(bytes.slice(offset until offset + size)); return accept
        }
        override fun error(code: Int) { events += "error:$code" }
        override fun done() { events += "done" }
    }
    @Test fun normalStreamingCompletesOnceWithoutChangingSamples() {
        val sink = Sink(); val d = SynthesisDelivery(sink, { false }, 0, -3)
        d.start(24000); assertTrue(d.audio(byteArrayOf(1, 2, 3, 4, 5, 6))); d.finish(); d.close(); d.close()
        assertArrayEquals(byteArrayOf(1,2,3,4,5,6), sink.pcm.toByteArray())
        assertEquals(listOf("start:24000", "audio", "audio", "done"), sink.events)
    }
    @Test fun failureCompletesAndroidRequestInsteadOfLeavingClientWaiting() {
        val sink = Sink(); val d = SynthesisDelivery(sink, { false }, 0, -3)
        d.start(24000); d.fail(-3); d.close()
        assertEquals(listOf("start:24000", "error:-3", "done"), sink.events)
    }
    @Test fun rejectedPcmAndTruncatedProducerBothFinishWithError() {
        val sink = Sink().apply { accept = false }; val d = SynthesisDelivery(sink, { false }, 0, -3)
        d.start(24000); assertFalse(d.audio(byteArrayOf(1,0))); d.close()
        assertEquals(listOf("start:24000", "audio", "error:-3", "done"), sink.events)
        val truncated = Sink(); SynthesisDelivery(truncated, { false }, 0, -3).use { it.start(24000) }
        assertEquals(listOf("start:24000", "error:-3", "done"), truncated.events)
    }
    @Test fun cancellationCompletesWithoutReportingSynthesisFailure() {
        var stopped = false
        val sink = Sink(); val d = SynthesisDelivery(sink, { stopped }, 0, -3)
        d.start(24000); stopped = true; assertFalse(d.audio(byteArrayOf(1,0))); d.close()
        assertEquals(listOf("start:24000", "done"), sink.events)
    }
}
