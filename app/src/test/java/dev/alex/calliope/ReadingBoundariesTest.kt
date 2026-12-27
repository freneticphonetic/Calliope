package dev.alex.calliope
import org.junit.Assert.*
import org.junit.Test
class ReadingBoundariesTest {
    @Test fun titleAndDecimalAreNotSentenceEndings() {
        assertNull(ReadingBoundaries.firstEnd("Dr. Smith paid 3.14 dollars. Then left.", 4))
        assertEquals(29, ReadingBoundaries.firstEnd("Dr. Smith paid 3.14 dollars. Then left.", 32))
    }
    @Test fun dialogueKeepsAttributionInItsSentence() {
        val t="\"Hello!\" she said. Then she left."
        assertNull(ReadingBoundaries.firstEnd(t, 10))
        assertEquals(19,ReadingBoundaries.firstEnd(t, 25))
    }
    @Test fun shortOpeningStillPreservesAllSourceWords() {
        val text="Dr. Smith whispered, \"Hello!\" Then she checked 3.14 on the display. A soft ending."
        val p=FlowPlanner(text);assertEquals(text,generateSequence { p.next(0) }.joinToString(" "))
    }
}
