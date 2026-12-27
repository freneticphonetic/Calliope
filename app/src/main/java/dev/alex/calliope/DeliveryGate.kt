package dev.alex.calliope

/** Preserve START → onset hint → PCM ordering, including accelerator fallback. */
class DeliveryGate(private val emit: (SpeechStream.Event)->Boolean) {
    var delivered=false;private set
    private var started=false
    private var rate=24000
    private var activeRate=0
    private var hint: Int?=null
    fun beginAttempt() { check(!delivered);rate=24000;hint=null }
    private fun start(): Boolean {
        if(started) return true
        if(!emit(SpeechStream.Event.Start(rate))) return false
        activeRate=rate;started=true;return true
    }
    fun primeCpu(): Boolean=start()
    fun format(sampleRate: Int,prime: Boolean): Boolean {
        check(!started || sampleRate==activeRate) { "Output sample rate changed after START" }
        rate=sampleRate
        return !prime || start()
    }
    fun leading(bytes: Int) { hint=bytes }
    fun audio(bytes: ByteArray): Boolean {
        if(!delivered) {
            if(!start()) return false
            hint?.let { if(!emit(SpeechStream.Event.Lead(it))) return false }
        }
        if(!emit(SpeechStream.Event.Audio(bytes))) return false
        delivered=true;return true
    }
    fun finish(): Boolean=start()
}
