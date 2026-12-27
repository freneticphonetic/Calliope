package dev.alex.calliope
import org.junit.Test
import org.junit.Assert.*
class FlowPlannerTest {
 private fun parts(text: String,fast: Boolean): List<String> {
  val p=FlowPlanner(text,fast);val out=mutableListOf<String>()
  while(true) { val part=p.next(0) ?: break;out.add(part) };return out
 }
 @Test fun fastStartPreservesEveryWordAndPunctuation() {
  val text="Please preserve the beginning of every word. This voice should continue naturally, across several phrases and sentences."
  val out=parts(text,true)
  assertEquals("Please preserve the beginning",out.first())
  assertEquals(text,out.joinToString(" "))
 }
 @Test fun budgetGrowsOnlyWhenAudioCanCoverMoreInference() {
  val p=FlowPlanner("word ".repeat(200));p.next(0);p.observed(30,900)
  p.emitted(1000.0,0);p.next(0);assertEquals(32,p.lastTarget)
  p.emitted(6000.0,0);p.next(0);assertEquals(175,p.lastTarget)
  p.next(10000);assertEquals(32,p.lastTarget)
 }
 @Test fun disablingAdaptiveFlowRestoresPreviousBoundaries() {
  val text="Before we begin, take a quiet breath and listen closely, because the next sentence carries a thought. Then another."
  assertEquals(AudioText.chunks(text),parts(text,false))
 }
 @Test fun wholeLongWordsAndUnicodeAreRetained() {
  val word="pneumonoultramicroscopicsilicovolcanoconiosis"
  assertEquals(word,parts("$word is a word.",true).first())
  val input="a".repeat(219)+"💜"+"b".repeat(240)
  val out=parts(input,true);assertEquals(input,out.joinToString(""))
  assertTrue(out.none { Character.isHighSurrogate(it.last()) })
 }
}
