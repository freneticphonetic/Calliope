package dev.alex.calliope

import org.junit.Test
import org.junit.Assert.*
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicBoolean

class SpeechStreamTest {
    @Test fun computesAheadWhileConsumerHoldsPreviousAudio() {
        val executor=Executors.newSingleThreadExecutor()
        val secondProduced=CountDownLatch(1)
        val stream=SpeechStream(executor) { false }
        try {
            stream.start { s ->
                s.emit(SpeechStream.Event.Start(24000))
                s.emit(SpeechStream.Event.Audio(byteArrayOf(1,0)))
                s.emit(SpeechStream.Event.Audio(byteArrayOf(2,0)))
                secondProduced.countDown()
                s.emit(SpeechStream.Event.Audio(byteArrayOf(3,0)))
            }
            assertTrue(stream.next() is SpeechStream.Event.Start)
            assertArrayEquals(byteArrayOf(1,0),(stream.next() as SpeechStream.Event.Audio).bytes)
            // Sink has not requested the next audio yet; inference still advanced.
            assertTrue(secondProduced.await(1,TimeUnit.SECONDS))
            assertArrayEquals(byteArrayOf(2,0),(stream.next() as SpeechStream.Event.Audio).bytes)
            assertArrayEquals(byteArrayOf(3,0),(stream.next() as SpeechStream.Event.Audio).bytes)
            assertSame(SpeechStream.Event.End,stream.next())
        } finally { stream.close(); executor.shutdownNow() }
    }
    @Test fun closingAFullQueueReleasesWorkerAndDoesNotLeakOldAudio() {
        val executor=Executors.newSingleThreadExecutor()
        val filled=CountDownLatch(1)
        val stream=SpeechStream(executor) { false }
        try {
            stream.start { s ->
                repeat(2048) { s.emit(SpeechStream.Event.Audio(byteArrayOf(1,0))) }
                filled.countDown()
                s.emit(SpeechStream.Event.Audio(byteArrayOf(3)))
            }
            assertTrue(filled.await(1,TimeUnit.SECONDS))
            stream.close()
            assertEquals(42,executor.submit<Int> { 42 }.get(1,TimeUnit.SECONDS).toInt())
            assertNull(stream.next())
            val fresh=SpeechStream(executor) { false }
            try {
                fresh.start { it.emit(SpeechStream.Event.Audio(byteArrayOf(9))) }
                assertArrayEquals(byteArrayOf(9),(fresh.next() as SpeechStream.Event.Audio).bytes)
                assertSame(SpeechStream.Event.End,fresh.next())
            } finally { fresh.close() }
        } finally { stream.close(); executor.shutdownNow() }
    }
    @Test fun failureIsDeliveredInsteadOfHangingConsumer() {
        val executor=Executors.newSingleThreadExecutor()
        val stream=SpeechStream(executor) { false }
        try {
            stream.start { throw IllegalStateException("failed") }
            assertTrue((stream.next() as SpeechStream.Event.Failure).cause is IllegalStateException)
        } finally { stream.close(); executor.shutdownNow() }
    }
    @Test fun generationCancellationUnblocksWaitingConsumer() {
        val executor=Executors.newSingleThreadExecutor()
        val cancelled=AtomicBoolean(true)
        val stream=SpeechStream(executor) { cancelled.get() }
        try { assertNull(stream.next()); assertFalse(stream.emit(SpeechStream.Event.End)) }
        finally { stream.close(); executor.shutdownNow() }
    }
    @Test fun onsetPaddingNeverOverwritesFirstWordOrRepeatsAtSentenceBoundaries() {
        val guard=OnsetGuard(24000,80)
        val onset=byteArrayOf(1,0,2,0,3,0)
        val prefix=guard.beforeFirstAudio(onset)
        assertEquals(3840,prefix.size)
        assertTrue(prefix.all { it==0.toByte() })
        assertArrayEquals(onset,(prefix+onset).takeLast(onset.size).toByteArray())
        assertEquals(0,guard.beforeFirstAudio(onset).size)
        assertEquals(0,OnsetGuard(24000,0).beforeFirstAudio(onset).size)
        // Existing neural lead-in counts toward the cushion; no extra delay.
        assertEquals(0,OnsetGuard(24000,80).beforeFirstAudio(ByteArray(4800)+onset).size)
    }
    @Test fun onlyExactDigitalSilenceIsShortenedAndSoftConsonantsSurvive() {
        val quiet=FloatArray(600) { .000001f }
        val voice=floatArrayOf(.01f,.4f,.02f)
        val input=FloatArray(4800)+quiet+voice+quiet+FloatArray(7200)
        val first=AudioText.compactDigitalSilence(input,24000,true)
        assertEquals(4800+quiet.size+voice.size+quiet.size+960,first.size)
        assertArrayEquals(input.take(first.size-960).toFloatArray(),first.dropLast(960).toFloatArray(),0f)
        val next=AudioText.compactDigitalSilence(input,24000,false)
        assertEquals(480+quiet.size+voice.size+quiet.size+960,next.size)
        assertArrayEquals(quiet+voice+quiet,next.copyOfRange(480,next.size-960),0f)
    }
    @Test fun smallPacketsKeepAnAudioDurationBudgetAndWakeOnConsumption() {
        val executor=Executors.newSingleThreadExecutor()
        val full=CountDownLatch(1);val third=CountDownLatch(1)
        val stream=SpeechStream(executor,{ false },1)
        try {
            stream.start { output ->
                output.emit(SpeechStream.Event.Start(24000))
                repeat(2) { output.emit(SpeechStream.Event.Audio(ByteArray(24000))) }
                full.countDown()
                output.emit(SpeechStream.Event.Audio(ByteArray(24000)));third.countDown()
            }
            assertTrue(full.await(1,TimeUnit.SECONDS));assertFalse(third.await(30,TimeUnit.MILLISECONDS))
            assertTrue(stream.next() is SpeechStream.Event.Start)
            assertTrue(stream.next() is SpeechStream.Event.Audio)
            assertTrue(third.await(1,TimeUnit.SECONDS))
        } finally { stream.close();executor.shutdownNow() }
    }

}
