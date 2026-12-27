package dev.alex.calliope
import org.junit.Assert.*
import org.junit.Test
class IncrementalPcmTest {
 @Test fun slicingFramesDoesNotChangeSpeechAtNormalPitch() {
  val samples=FloatArray(3001) { kotlin.math.sin(it*.071).toFloat()*.4f }
  val encoder=IncrementalPcm(1f,1f)
  val result=samples.toList().chunked(137).flatMap { encoder.push(it.toFloatArray()).toList() }.toByteArray()+encoder.finish()
  assertArrayEquals(AudioText.pcm(samples,1f,1f),result)
 }
 @Test fun quietFramesSurviveAndPitchKeepsItsPhaseAcrossEveryBoundary() {
  val samples=FloatArray(4501) { if(it in 250..1400) 0f else kotlin.math.sin(it*.043).toFloat()*.2f }
  for(pitch in listOf(.75f,.981f,1.3f)) {
   val whole=IncrementalPcm(pitch,1.06f);val expected=whole.push(samples)+whole.finish()
   val pieces=IncrementalPcm(pitch,1.06f)
   val actual=samples.toList().chunked(113).flatMap { pieces.push(it.toFloatArray()).toList() }.toByteArray()+pieces.finish()
   assertArrayEquals(expected,actual)
   assertEquals(kotlin.math.ceil(samples.size.toDouble()/pitch).toInt()*2,actual.size)
  }
 }
}
