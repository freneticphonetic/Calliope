package dev.alex.calliope

/** All sink calls stay on Android's synthesis thread. Completion also follows error
 * and stop paths, as required by SynthesisCallback. Independently testable sink. */
class SynthesisDelivery(
    private val sink: Sink,
    private val cancelled: () -> Boolean,
    private val onsetMs: Int,
    private val errorCode: Int
) : AutoCloseable {
    interface Sink {
        val maxBytes: Int
        fun start(sampleRate: Int): Boolean
        fun audio(bytes: ByteArray, offset: Int, size: Int): Boolean
        fun error(code: Int)
        fun done()
    }
    private var started = false
    private var failed = false
    private var ended = false
    private var closed = false
    private var guard: OnsetGuard? = null
    fun start(rate: Int): Boolean {
        check(!started) { "Duplicate speech format" }
        started = true
        guard = OnsetGuard(rate, onsetMs)
        if (!sink.start(rate)) { fail(errorCode); return false }
        return true
    }
    fun leading(bytes: Int) { guard?.hint(bytes) }
    fun audio(bytes: ByteArray): Boolean {
        check(started) { "Speech audio preceded output format" }
        require(bytes.size % 2 == 0) { "Incomplete PCM sample" }
        if (failed || cancelled()) return false
        return write(guard!!.beforeFirstAudio(bytes)) && write(bytes)
    }
    private fun write(bytes: ByteArray): Boolean {
        val max = sink.maxBytes.let { it - it % 2 }
        check(max >= 2) { "Audio sink cannot accept a PCM sample" }
        var at = 0
        while (at < bytes.size && !cancelled()) {
            val n = minOf(max, bytes.size - at)
            if (!sink.audio(bytes, at, n)) { if (!cancelled()) fail(errorCode); return false }
            at += n
        }
        return !cancelled()
    }
    fun finish() { check(started); ended = true }
    fun fail(code: Int) { if (!failed && !closed) { failed = true; sink.error(code) } }
    override fun close() {
        if (closed) return
        if (!ended && !failed && !cancelled()) fail(errorCode)
        closed = true
        if (started || failed) sink.done()
    }
}
