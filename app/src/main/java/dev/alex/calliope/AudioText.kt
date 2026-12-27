package dev.alex.calliope

import kotlin.math.*

object AudioText {
    // Longest literal match wins; one pass prevents replacement cascades.
    fun pronounce(text: String, dictionary: String): String {
        val rules = dictionary.lineSequence().filter { '=' in it }.map {
            val pair = it.split('=',limit=2); pair[0].trim() to pair[1].trim()
        }.filter { it.first.isNotEmpty() }.toList().sortedByDescending { it.first.length }.distinctBy { it.first.lowercase() }
        if (rules.isEmpty()) return text
        val lookup = rules.associate { it.first.lowercase() to it.second }
        val regex = Regex("(?<![\\p{L}\\p{N}_])(?:"+rules.joinToString("|") { Regex.escape(it.first) }+")(?![\\p{L}\\p{N}_])",RegexOption.IGNORE_CASE)
        return regex.replace(text) { lookup[it.value.lowercase()] ?: it.value }
    }
    fun chunks(text: String): List<String> {
        val parts = mutableListOf<String>()
        var rest = text.trim()
        while (rest.isNotEmpty()) {
            val target = if(parts.isEmpty()) 96 else 220
            var limit = min(target,rest.length)
            if (limit < rest.length && Character.isHighSurrogate(rest[limit-1])) limit--
            val window = rest.substring(0,limit)
            val sentence = Regex("[.!?;\\n](?:\\s|$)").find(window)
            val clause=if(parts.isEmpty() && limit<rest.length) Regex("[,;:](?=\\s)").findAll(window).lastOrNull { it.range.first>=28 } else null
            var cut = sentence?.range?.last?.plus(1) ?: clause?.range?.last?.plus(1) ?: if (limit<rest.length) window.lastIndexOf(' ').takeIf { it>target/2 }?.plus(1) ?: limit else limit
            cut = cut.coerceAtLeast(1)
            rest.substring(0,cut).trim().takeIf { it.isNotEmpty() }?.let(parts::add)
            rest=rest.substring(cut).trimStart()
        }
        return parts
    }
    // Trim only bit-exact zero padding, never an energy threshold. Quiet speech
    // survives unchanged. Preserve the entire first generated onset.
    fun compactDigitalSilence(samples: FloatArray, sampleRate: Int, preserveHead: Boolean): FloatArray {
        var first=0
        while(first<samples.size && samples[first]==0f) first++
        if(first==samples.size) return samples
        var end=samples.size
        while(end>first && samples[end-1]==0f) end--
        val start=if(preserveHead) 0 else (first-sampleRate/50).coerceAtLeast(0)
        end=(end+sampleRate/25).coerceAtMost(samples.size)
        return if(start==0 && end==samples.size) samples else samples.copyOfRange(start,end)
    }
    // Resample after neural duration compensation. Pitch also changes timbre.
    fun pcm(samples: FloatArray, pitch: Float, gain: Float): ByteArray {
        if(samples.isEmpty()) return ByteArray(0)
        val count = max(1,(samples.size/pitch).toInt())
        val bytes = ByteArray(count*2)
        for(i in 0 until count) {
            val pos=(i*pitch).coerceAtMost((samples.size-1).toFloat())
            val a=pos.toInt(); val f=pos-a
            val left=samples[a].takeIf { it.isFinite() } ?: 0f
            val right=samples[min(a+1,samples.lastIndex)].takeIf { it.isFinite() } ?: 0f
            val v=(left*(1-f)+right*f)*gain
            val s=(if(v.isFinite()) v.coerceIn(-1f,1f)*32767 else 0f).toInt()
            bytes[i*2]=s.toByte(); bytes[i*2+1]=(s shr 8).toByte()
        }
        return bytes
    }
}
