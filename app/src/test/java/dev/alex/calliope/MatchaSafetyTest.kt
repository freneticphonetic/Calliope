package dev.alex.calliope
import org.junit.Test
import org.junit.Assert.*
class MatchaSafetyTest {
    @Test fun tooManyPhonemesRaiseCapacityInsteadOfDroppingText() {
        SpeechLimits.checkPhonemes(127)
        try { SpeechLimits.checkPhonemes(128);fail("Expected capacity boundary") } catch(_: SpeechCapacity) {}
    }
    @Test fun exactFrameLimitFitsAndLongerSpeechMustSplit() {
        assertEquals(512,SpeechLimits.frames(512f))
        for(value in listOf(513f,Float.NaN,Float.POSITIVE_INFINITY)) {
            try { SpeechLimits.frames(value);fail("Expected capacity boundary") } catch(_: SpeechCapacity) {}
        }
    }
    @Test fun splittingRetainsEveryWordInOrder() {
        val original="one two three four five six seven eight nine ten"
        val (a,b)=SpeechLimits.split(original)
        assertEquals(original,"$a $b")
        assertTrue(a.isNotEmpty() && b.isNotEmpty())
    }
    @Test(expected=IllegalStateException::class) fun singleTokenCannotBeSilentlyCut() { SpeechLimits.split("a".repeat(300)) }
    @Test fun matchingWaveformsPassAndZeroOrInvalidDoNot() {
        val ref=FloatArray(1000) { kotlin.math.sin(it*.1).toFloat() }
        assertEquals(1.0,WaveComparison.correlation(ref,ref),1e-9)
        assertEquals(1.0,WaveComparison.correlation(ref,ref.map { it*.8f }.toFloatArray()),1e-7)
        assertEquals(.8,WaveComparison.rmsRatio(ref,ref.map { it*.8f }.toFloatArray()),1e-7)
        assertTrue(WaveComparison.rmsRatio(ref,ref.map { it*.001f }.toFloatArray())<.75)
        assertEquals(-1.0,WaveComparison.correlation(ref,FloatArray(1000)),0.0)
    }
    @Test fun mismatchedWaveformLengthsAreRejected() { assertEquals(-1.0,WaveComparison.correlation(floatArrayOf(1f),floatArrayOf(1f,2f)),0.0) }
    @Test fun phaseInvertedOrNonfiniteOutputFailsComparison() {
        val ref=floatArrayOf(.1f,-.3f,.2f)
        assertEquals(-1.0,WaveComparison.correlation(ref,ref.map { -it }.toFloatArray()),1e-9)
        assertEquals(-1.0,WaveComparison.correlation(ref,floatArrayOf(1f,Float.NaN,1f)),0.0)
    }
}
