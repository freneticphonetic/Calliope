package dev.alex.calliope

import kotlin.math.*

/** Chooses inference work to fit the audio already ahead of playback.
 * It never invents punctuation, drops words or changes the acoustic model. */
class FlowPlanner(text: String,private val adaptive: Boolean=true,private val openingCharacters: Int=32) {
    private var rest=text.trim()
    private val legacy=if(adaptive) null else AudioText.chunks(text).iterator()
    private var first=true
    private var msPerChar=0.0
    private var emittedMs=0.0
    private var firstOutputAt: Long?=null
    var lastTarget=0; private set
    fun aheadMs(now: Long): Double = max(0.0,emittedMs-(firstOutputAt?.let { now-it } ?: 0L))
    fun emitted(milliseconds: Double,now: Long) {
        require(milliseconds.isFinite() && milliseconds>=0)
        if(firstOutputAt==null) firstOutputAt=now
        emittedMs+=milliseconds
    }
    fun observed(characters: Int,inferenceMs: Long) {
        if(characters>0 && inferenceMs>0) {
            val measured=inferenceMs.toDouble()/characters
            msPerChar=if(msPerChar==0.0) measured else msPerChar*.65+measured*.35
        }
    }
    fun next(now: Long): String? {
        legacy?.let { if(!it.hasNext()) return null;return it.next().also { part -> lastTarget=part.length } }
        if(rest.isEmpty()) return null
        val target=if(!adaptive) { if(first) 96 else 220 }
            else if(first || msPerChar==0.0) openingCharacters.coerceIn(32,96)
            else floor(aheadMs(now)*.75/msPerChar).toInt().coerceIn(32,220)
        lastTarget=target
        var limit=min(target,rest.length)
        if(limit<rest.length && Character.isHighSurrogate(rest[limit-1])) limit--
        val window=rest.substring(0,limit)
        val sentence=ReadingBoundaries.firstEnd(rest,limit)
        val clause=if(adaptive && limit<rest.length) Regex("[,;:](?=\\s)").findAll(window).lastOrNull { it.range.first>=24 } else null
        var cut=sentence ?: clause?.range?.last?.plus(1)
            ?: if(limit<rest.length) window.lastIndexOf(' ').takeIf { it>0 }?.plus(1) ?: rest.indexOf(' ',limit).takeIf { it in limit..220 } ?: min(220,rest.length) else limit
        if(cut<rest.length && Character.isHighSurrogate(rest[cut-1])) cut--
        cut=cut.coerceAtLeast(1)
        val part=rest.substring(0,cut).trim()
        rest=rest.substring(cut).trimStart();first=false
        return part
    }
}
