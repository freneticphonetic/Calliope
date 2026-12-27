package dev.alex.calliope
import org.junit.Test
import org.junit.Assert.*
import java.io.ByteArrayOutputStream
class PcmPacketsTest {
 @Test fun packetizedResamplingIsBitExactToPreviousEncoder() {
  val samples=FloatArray(24117) { kotlin.math.sin(it*.043).toFloat()*.8f }
  samples[18]=Float.NaN;samples[91]=Float.POSITIVE_INFINITY
  for(pitch in listOf(.75f,.981f,1f,1.3f)) for(gain in listOf(0f,1f,1.6f)) {
   val out=ByteArrayOutputStream()
   PcmPackets.stream(samples,PcmPackets.Range(0,samples.size),24000,pitch,gain) { out.write(it);true }
   assertArrayEquals(AudioText.pcm(samples,pitch,gain),out.toByteArray())
  }
 }
 @Test fun compactionRangesRetainSoftSpeechAndMatchPreviousOutput() {
  val input=FloatArray(10000)+FloatArray(18000) { if(it%2==0) .000001f else .2f }+FloatArray(14000)
  for(first in listOf(true,false)) {
   val r=PcmPackets.range(input,24000,first)
   assertArrayEquals(AudioText.compactDigitalSilence(input,24000,first),input.copyOfRange(r.start,r.end),0f)
  }
 }
 @Test fun firstPacketHasFiveMillisecondsAndCancellationStopsEncoding() {
  val sizes=mutableListOf<Int>()
  assertFalse(PcmPackets.stream(FloatArray(24000) { .2f },PcmPackets.Range(0,24000),24000,1f,1f) { sizes.add(it.size);sizes.size<2 })
  assertEquals(listOf(240,960),sizes)
 }
 @Test fun nativeLeadingSilenceDoesNotDoubleTheOnsetCushionWithTinyPackets() {
  for(zeros in listOf(0,120,960,1920,4000)) {
   val samples=FloatArray(zeros)+FloatArray(2400) { .01f }
   val full=AudioText.pcm(samples,1f,1f)
   val expected=OnsetGuard(24000,80).beforeFirstAudio(full).size
   val guard=OnsetGuard(24000,80)
   val range=PcmPackets.Range(0,samples.size)
   guard.hint(PcmPackets.leadingBytes(samples,range,24000,1f,1f))
   var actual=-1
   PcmPackets.stream(samples,range,24000,1f,1f) { actual=guard.beforeFirstAudio(it).size;false }
   assertEquals(expected,actual)
  }
 }
 @Test fun fastOpeningCutsOnlyLiteralZerosAndRetainsQuietConsonants() {
  val quiet=floatArrayOf(.000001f,-.000001f,.002f,.3f)
  val samples=FloatArray(24000)+quiet
  val range=PcmPackets.range(samples,24000,false)
  assertEquals(23520,range.start)
  assertArrayEquals(quiet,samples.copyOfRange(range.end-4,range.end),0f)
  val guard=OnsetGuard(24000,80)
  guard.hint(PcmPackets.leadingBytes(samples,range,24000,1f,1f))
  val first=ByteArrayOutputStream()
  PcmPackets.stream(samples,range,24000,1f,1f) { first.write(guard.beforeFirstAudio(it));first.write(it);true }
  assertTrue(first.size()>=3840)
 }

}
