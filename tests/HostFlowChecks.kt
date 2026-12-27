import dev.alex.calliope.*
fun main() {
 check(ReadingBoundaries.firstEnd("Dr. Smith arrived. Then he left.", 20) == 19)
 check(ReadingBoundaries.firstEnd("Dr. Smith arrived.", 4) == null)
 val text="Please preserve the beginning of every word. This voice should continue naturally, across several phrases and sentences."
 val p=FlowPlanner(text); val out=generateSequence { p.next(0) }.toList(); check(out.joinToString(" ")==text); check(out.first()=="Please preserve the beginning")
 val u="a".repeat(219)+"💜"+"b".repeat(240); val q=FlowPlanner(u); check(generateSequence { q.next(0) }.joinToString("")==u)
 println("4 host checks passed")
}
