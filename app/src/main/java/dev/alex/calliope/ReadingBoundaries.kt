package dev.alex.calliope

import java.text.BreakIterator
import java.util.Locale

/** Adapted from StoryShelf 0.5.5 NarrationPlan. Inspect full remaining text,
 * not a truncated window that could turn a title into a sentence. */
object ReadingBoundaries {
    private val title = Regex("""\b(?:Dr|Mr|Mrs|Ms|Prof|Rev|Capt|Gen|Lt|Sgt|St)\.$""")
    private val closed = Regex("[.!?…][”’\"»]$")
    private val attribution = Regex("""^(?:he|she|they|I|we|you|[\p{Lu}][\p{L}'’-]*)\s+(?i:said|asked|replied|answered|whispered|shouted|murmured|added)\b""")
    fun firstEnd(text: String, limit: Int): Int? {
        val iterator = BreakIterator.getSentenceInstance(Locale.US).apply { setText(text) }
        var end = iterator.next()
        while (end != BreakIterator.DONE && end <= limit) {
            val current = text.substring(0,end).trimEnd()
            val next = text.substring(end).trimStart()
            if (!(title.containsMatchIn(current) && next.firstOrNull()?.isUpperCase() == true) &&
                !(closed.containsMatchIn(current) && attribution.containsMatchIn(next))) return end
            end = iterator.next()
        }
        return null
    }
}
