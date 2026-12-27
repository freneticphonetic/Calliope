package dev.alex.calliope

import java.util.ArrayDeque
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** A single inference producer can run ahead while Android applies audio backpressure.
 * The consumer alone calls Android's synthesis callback. Native ownership stays on
 * one executor, including warmup and release. Cancellation never frees a live model. */
class SpeechStream(private val executor: ExecutorService, private val cancelled: () -> Boolean, private val aheadSeconds: Int) {
    constructor(executor: ExecutorService,cancelled: ()->Boolean): this(executor,cancelled,12)
    sealed class Event {
        data class Start(val sampleRate: Int): Event()
        data class Job(val id: Int): Event()
        data class Lead(val bytes: Int): Event()
        data class Audio(val bytes: ByteArray): Event()
        data object End: Event()
        data class Failure(val cause: Throwable): Event()
    }
    private val closed=AtomicBoolean(false)
    private val lock=ReentrantLock()
    private val changed=lock.newCondition()
    private val queue=ArrayDeque<Event>()
    private var queuedBytes=0
    private var budget=24000*2*aheadSeconds.coerceIn(1,12)
    private var future: Future<*>?=null
    fun isStopped()=closed.get() || cancelled() || Thread.currentThread().isInterrupted
    fun emit(event: Event): Boolean = lock.withLock {
        val bytes=(event as? Event.Audio)?.bytes?.size ?: 0
        while(!isStopped() && (queue.size>=2048 || (queuedBytes>0 && queuedBytes+bytes>budget))) changed.await(25,TimeUnit.MILLISECONDS)
        if(isStopped()) return false
        if(event is Event.Start) budget=event.sampleRate*2*aheadSeconds.coerceIn(1,12)
        queue.addLast(event);queuedBytes+=bytes;changed.signalAll();true
    }
    fun start(produce: (SpeechStream)->Unit) {
        future=executor.submit {
            try {
                if(!isStopped()) produce(this)
                emit(Event.End)
            } catch(e: InterruptedException) { Thread.currentThread().interrupt() }
              catch(e: Exception) { emit(Event.Failure(e)) }
              catch(e: LinkageError) { emit(Event.Failure(e)) }
        }
    }
    fun next(): Event? = lock.withLock {
        while(!isStopped() && queue.isEmpty()) changed.await(25,TimeUnit.MILLISECONDS)
        if(isStopped()) return null
        val event=queue.removeFirst()
        queuedBytes-=(event as? Event.Audio)?.bytes?.size ?: 0
        changed.signalAll();event
    }
    fun close() {
        closed.set(true)
        lock.withLock { queue.clear();queuedBytes=0;changed.signalAll() }
        // Never interrupt an executing JNI call. It exits via its progress callback.
        future?.cancel(false)
    }
}

/** Only prepend silence; do not trim, fade, or overwrite any generated onset. */
class OnsetGuard(private val sampleRate: Int, private val durationMs: Int) {
    private var sent=false
    private var knownLeading=0
    fun hint(bytes: Int) { if(!sent) knownLeading=bytes.coerceAtLeast(0) }
    fun beforeFirstAudio(audio: ByteArray): ByteArray {
        if(sent) return ByteArray(0)
        sent=true
        val wanted=(sampleRate.toLong()*durationMs.coerceIn(0,300)/1000*2).toInt()
        var leading=0
        while(leading+1<audio.size && audio[leading]==0.toByte() && audio[leading+1]==0.toByte()) leading+=2
        return ByteArray((wanted-maxOf(leading,knownLeading)).coerceAtLeast(0))
    }
}

/** JNI looks up the concrete invoke(float[]): Integer method by signature.
 * Kotlin's invokedynamic lambdas expose only erased invoke(Object): Object.
 * Keep this typed bridge explicit on both ART and the host JVM. */
class NativeAudioCallback(private val accept: (FloatArray)->Int): (FloatArray)->Int {
    override fun invoke(samples: FloatArray): Int = accept(samples)
}
