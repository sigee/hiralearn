package hu.sigee.hiralearn.core

import hu.sigee.hiralearn.core.Fixtures.kana
import hu.sigee.hiralearn.core.Fixtures.strokes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A stroke that loops in the model must loop in the drawing: the distance alone hardly notices a loop left out. */
class LoopTest {
    private val grader = HandwritingGrader(strokes)
    private val drawable = Hiragana.all.filter { strokes.canDraw(it) }

    private fun s(vararg xy: Int): Stroke = xy.toList().chunked(2).map { (x, y) -> Point(x.toFloat(), y.toFloat()) }
    private fun ref(c: String) = strokes.strokesFor(kana(c))!!

    /**
     * A tester's と, traced from a screenshot (pad pixels): a wide check mark ending top right, then an arc from there down
     * and round to the right. It has no loop, yet it passed as す and was reported as "you wrote す".
     */
    private val checkMarkAndArc = listOf(
        s(272, 600, 320, 680, 400, 745, 470, 745, 560, 715, 688, 575),
        s(688, 575, 620, 650, 560, 715, 500, 775, 450, 850, 420, 940, 435, 1015, 490, 1060, 560, 1068, 640, 1055),
    )

    @Test
    fun aDrawingWithoutTheLoopIsNotTheLoopedKana() {
        val asTo = grader.grade(checkMarkAndArc, kana("と"), drawable)
        assertFalse(asTo.correct)
        assertNull(asTo.lookedLike, "not a す: its second stroke has a loop")

        val asSu = grader.grade(checkMarkAndArc, kana("す"), drawable)
        assertFalse(asSu.correct)
        assertEquals(DrawingProblem.SHAPE, asSu.problem)
        assertEquals(StrokeHint(StrokeFault.LOOP, 1), asSu.hint)
        assertTrue(asSu.score < 0.61f, "a loop left out scores no better than the pass mark: ${asSu.score}")
    }

    @Test
    fun theLoopedStrokesOfTheModelsAreFound() {
        assertTrue(HandwritingGrader.loops(ref("す")[1]))
        assertFalse(HandwritingGrader.loops(ref("す")[0]))
        assertFalse(HandwritingGrader.loops(ref("と")[1]))
        // A sharp turn doubling back is no loop.
        assertFalse(HandwritingGrader.loops(ref("て")[0]))
        val looped = drawable.filter { it.group == KanaGroup.BASIC }
            .flatMap { k -> ref(k.char).indices.filter { HandwritingGrader.loops(ref(k.char)[it]) }.map { "${k.char}${it + 1}" } }
        assertEquals(listOf("あ3", "お2", "す2", "な4", "ぬ2", "は3", "ほ4", "ま3", "み1", "む2", "め2", "よ2"), looped)
    }

    @Test
    fun aLoopDrawnSlightlyOpenStillCounts() {
        // The loop of す (samples ~24–38 of its second stroke) pulled open sideways at its crossing.
        val su = ref("す")
        val p = HandwritingGrader.resample(su[1], 48)
        val crossing = p.indices.flatMap { i -> (i + 12 until p.size).map { j -> Triple(i, j, kotlin.math.hypot(p[i].x - p[j].x, p[i].y - p[j].y)) } }
            .minBy { it.third }
        val opened = p.mapIndexed { k, pt -> if (k in crossing.first until crossing.second) Point(pt.x - 3f, pt.y) else pt }
        assertTrue(grader.grade(listOf(su[0], opened), kana("す"), emptyList()).correct)
    }
}
