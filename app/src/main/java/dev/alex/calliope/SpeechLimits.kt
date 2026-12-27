package dev.alex.calliope

class SpeechCapacity: Exception()
object SpeechLimits {
    fun checkPhonemes(count: Int) { require(count>0);if(count>127) throw SpeechCapacity() }
    fun frames(total: Float): Int {
        if(!total.isFinite() || total>512) throw SpeechCapacity()
        return total.toInt().coerceAtLeast(1)
    }
    fun split(text: String): Pair<String,String> {
        val positions=text.indices.filter { text[it].isWhitespace() && it>0 && it<text.lastIndex }
        val cut=positions.minByOrNull { kotlin.math.abs(it-text.length/2) } ?: error("A single token exceeds the speech model capacity")
        return text.substring(0,cut).trim() to text.substring(cut).trim()
    }
}
