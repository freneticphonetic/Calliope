package dev.alex.calliope
import org.junit.Test
import org.junit.Assert.*

class AudioTextTest {
    @Test fun literalPronunciationsDoNotCascadeOrMatchInsideWords() {
        assertEquals("Cally Alex Alexander X", AudioText.pronounce("Calliope Alex Alexander A+B", "Calliope=Cally\nCally=wrong\nA+B=X\nAlex=Alex"))
    }
    @Test fun longestPhraseWinsAndUnicodeBoundariesHold() {
        assertEquals("NYC and Yorkie and éAlex", AudioText.pronounce("New York and Yorkie and éAlex", "York=oops\nNew York=NYC\nAlex=oops"))
    }
    @Test fun punctuationAndLongInputsAreBounded() {
        assertEquals(listOf("One.","Two!","Three?"),AudioText.chunks("One. Two! Three?"))
        val chunks=AudioText.chunks("word ".repeat(1000))
        assertTrue(chunks.all { it.length<=220 })
        assertEquals(1000,chunks.sumOf { it.split(' ').size })
    }
    @Test fun chunksPreserveSurrogatePairs() {
        val input="a".repeat(219)+"💜"+"b".repeat(240)
        assertEquals(input,AudioText.chunks(input).joinToString(""))
        assertTrue(AudioText.chunks(input).none { Character.isHighSurrogate(it.last()) })
    }
    @Test fun pcmIsSignedLittleEndianAndClipped() {
        val bytes=AudioText.pcm(floatArrayOf(-2f,0f,2f,Float.NaN),1f,1f)
        assertArrayEquals(byteArrayOf(1,-128,0,0,-1,127,0,0),bytes)
        assertEquals(200,AudioText.pcm(FloatArray(100),1f,1f).size)
        assertEquals(100,AudioText.pcm(FloatArray(100),2f,1f).size)
    }
}
