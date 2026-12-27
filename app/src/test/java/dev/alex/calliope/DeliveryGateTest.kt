package dev.alex.calliope
import org.junit.Test
import org.junit.Assert.*
class DeliveryGateTest {
 @Test fun cpuStartsBeforeInferenceAndKeepsOneStart() {
  val events=mutableListOf<SpeechStream.Event>();val g=DeliveryGate { events.add(it);true }
  g.primeCpu();g.beginAttempt();g.format(24000,true);g.leading(3840);g.audio(byteArrayOf(1,0));g.finish()
  assertEquals(3,events.size);assertTrue(events[0] is SpeechStream.Event.Start)
  assertTrue(events[1] is SpeechStream.Event.Lead);assertTrue(events[2] is SpeechStream.Event.Audio)
 }
 @Test fun deferredExperimentalStartDoesNotLoseItsOnsetHint() {
  val events=mutableListOf<SpeechStream.Event>();val g=DeliveryGate { events.add(it);true }
  g.beginAttempt();g.format(22050,false);g.leading(3528)
  assertTrue(events.isEmpty());g.audio(byteArrayOf(1,0))
  assertEquals(22050,(events[0] as SpeechStream.Event.Start).sampleRate)
  assertEquals(3528,(events[1] as SpeechStream.Event.Lead).bytes)
  assertTrue(events[2] is SpeechStream.Event.Audio)
 }
 @Test fun fallbackResetsAnUnplayedFormatsHintAndStartsCpuCorrectly() {
  val events=mutableListOf<SpeechStream.Event>();val g=DeliveryGate { events.add(it);true }
  g.beginAttempt();g.format(22050,false);g.leading(3528)
  g.beginAttempt();g.format(24000,true);g.leading(3840);g.audio(byteArrayOf(1,0))
  assertEquals(24000,(events[0] as SpeechStream.Event.Start).sampleRate)
  assertEquals(3840,(events[1] as SpeechStream.Event.Lead).bytes)
 }
 @Test(expected=IllegalStateException::class) fun noRetryAfterAudioWasDelivered() {
  val g=DeliveryGate { true };g.beginAttempt();g.audio(byteArrayOf(1,0));g.beginAttempt()
 }
}
