package hu.sigee.hiralearn.core

import hu.sigee.hiralearn.core.Fixtures.strokes
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * How the grader treats a learner's hand ([Learner]): fair drawings pass, other kana don't. Before the drawing was laid
 * over the model by its ink ([Fit]) and strokes matched elastically, only 76% of the level-1.5 drawings passed, and 6
 * reference drawings of another kana were accepted.
 */
class LearnerDrawingTest {
    private val grader = HandwritingGrader(strokes)
    private val drawable = Hiragana.all.filter { strokes.canDraw(it) }

    private fun passRate(level: Float): Float {
        var pass = 0
        var total = 0
        drawable.forEachIndexed { i, k ->
            repeat(8) { s ->
                total++
                if (grader.grade(Learner.draw(strokes.strokesFor(k)!!, Random(i * 1000 + s), level), k, emptyList()).correct) pass++
            }
        }
        return pass.toFloat() / total
    }

    @Test
    fun neatHandwritingPasses() = assertTrue(passRate(1f) >= 0.99f, "${passRate(1f)}")

    @Test
    fun sloppierHandwritingStillMostlyPasses() = assertTrue(passRate(1.5f) >= 0.94f, "${passRate(1.5f)}")

    @Test
    fun anotherKanaIsNotAccepted() {
        var accepted = 0
        drawable.forEach { target ->
            drawable.filter { it.char != target.char }.forEachIndexed { j, other ->
                if (grader.grade(strokes.strokesFor(other)!!, target, emptyList()).correct) accepted++
                if (grader.grade(Learner.draw(strokes.strokesFor(other)!!, Random(j), 1f), target, emptyList()).correct) accepted++
            }
        }
        assertTrue(accepted <= 2, "$accepted drawings of another kana accepted")
    }
}

/** A learner's drawing: placed and sized anywhere, a little squashed or slanted, strokes a little off, wobbly. */
object Learner {
    fun draw(ref: List<Stroke>, r: Random, level: Float): List<Stroke> {
        fun sym(a: Float) = (r.nextFloat() * 2 - 1) * a * level
        val scale = 1.5f + r.nextFloat()
        val dx = 20f + r.nextFloat() * 40
        val dy = 20f + r.nextFloat() * 40
        val aspect = 1f + sym(0.15f)
        val shear = sym(0.1f)
        val rot = sym(0.05f)
        // Smooth warp: proportions within the kana shift a little (a longer bar, a lower loop).
        val wa = List(4) { sym(4f) }
        val wp = List(4) { r.nextFloat() * 6.28f }
        val warped = ref.map { st ->
            val ox = sym(4f)
            val oy = sym(4f)
            val ss = 1f + sym(0.12f)
            val sr = sym(0.08f)
            val cx = st.map { it.x }.average().toFloat()
            val cy = st.map { it.y }.average().toFloat()
            st.map { p ->
                var x = p.x + wa[0] * sin(p.y / 109f * 6.28f + wp[0]) + wa[1] * sin(p.x / 109f * 6.28f + wp[1])
                var y = p.y + wa[2] * sin(p.x / 109f * 6.28f + wp[2]) + wa[3] * sin(p.y / 109f * 6.28f + wp[3])
                val lx = (x - cx) * ss
                val ly = (y - cy) * ss
                x = cx + lx * cos(sr) - ly * sin(sr) + ox
                y = cy + lx * sin(sr) + ly * cos(sr) + oy
                Point(x, y)
            }
        }
        return warped.map { st ->
            st.map { p ->
                val x = (p.x - 54.5f) * aspect + (p.y - 54.5f) * shear
                val y = (p.y - 54.5f) / aspect
                val xr = x * cos(rot) - y * sin(rot)
                val yr = x * sin(rot) + y * cos(rot)
                Point((xr + 54.5f) * scale + dx + sym(0.8f), (yr + 54.5f) * scale + dy + sym(0.8f))
            }
        }
    }
}

class FitTest {
    private fun ref(c: String) = HandwritingGrader.normalize(strokes.strokesFor(Fixtures.kana(c))!!)
    private fun near(a: List<Stroke>, b: List<Stroke>, tolerance: Float = 1e-3f) {
        assertEquals(a.size, b.size)
        a.flatten().zip(b.flatten()).forEach { (p, q) -> assertTrue(hypot(p.x - q.x, p.y - q.y) < tolerance, "$p vs $q") }
        assertEquals(a.flatten().size, b.flatten().size)
    }
    private fun map(s: List<Stroke>, sx: Float, sy: Float, dx: Float, dy: Float) = s.map { st -> st.map { Point(it.x * sx + dx, it.y * sy + dy) } }

    @Test
    fun aDrawingMovedAndResizedFitsBackExactly() {
        val ref = ref("あ")
        val drawn = map(ref, 40f, 40f, 55f, 30f)
        val fit = Fit.of(drawn, ref)
        near(ref, fit.toReference(drawn))
        near(drawn, fit.toDrawing(ref), 0.05f)
    }

    @Test
    fun aSlightlyNarrowHandIsUndoneButAFarTooNarrowOneOnlyPartly() {
        val ref = ref("け")
        val narrow = map(ref, 0.9f, 1.1f, 0f, 0f)
        // Not exact: stretching changes stroke lengths, which weigh the points.
        near(ref, Fit.of(narrow, ref).toReference(narrow), 0.02f)
        val squeezed = map(ref, 0.5f, 1f, 0f, 0f)
        val placed = Fit.of(squeezed, ref).toReference(squeezed).flatten()
        val width = placed.maxOf { it.x } - placed.minOf { it.x }
        val height = placed.maxOf { it.y } - placed.minOf { it.y }
        val refPoints = ref.flatten()
        val refRatio = (refPoints.maxOf { it.x } - refPoints.minOf { it.x }) / (refPoints.maxOf { it.y } - refPoints.minOf { it.y })
        // Stretching is capped at MAX_STRETCH per axis, so the ratio comes back by at most MAX_STRETCH².
        assertEquals(refRatio * 0.5f * Fit.MAX_STRETCH * Fit.MAX_STRETCH, width / height, 0.01f)
    }

    @Test
    fun aDotHardlyMovesTheFit() {
        val line = listOf(listOf(Point(0f, 0f), Point(1f, 0f), Point(1f, 1f)))
        val withDot = line + listOf(listOf(Point(3f, 3f), Point(3.01f, 3f)))
        // Laid over the bare line, the line of the drawing with a dot lands nearly where it is: the dot has little ink.
        // Counted like the line, the dot would pull the centre more than a whole unit away.
        val placed = Fit.of(withDot, line).toReference(line)
        near(line, placed, 0.15f)
    }

    @Test
    fun aSingleStraightStrokeOrADotStillFits() {
        val bar = listOf(listOf(Point(10f, 50f), Point(90f, 50f)))
        val ref = listOf(listOf(Point(-0.5f, 0f), Point(0.5f, 0f)))
        near(ref, Fit.of(bar, ref).toReference(bar))
        val dot = listOf(listOf(Point(5f, 5f)))
        near(listOf(listOf(Point(0f, 0f))), Fit.of(dot, ref).toReference(dot))
    }
}

class LookAlikeTest {
    private val grader = HandwritingGrader(strokes)
    private fun ref(c: String) = strokes.strokesFor(Fixtures.kana(c))!!

    @Test
    fun closeToTheTargetButClearlyCloserToALookAlikeIsWrong() {
        // わ is near れ on average (they differ only in how stroke 2 ends), but it is much nearer to わ.
        val r = grader.grade(ref("わ"), Fixtures.kana("れ"), listOf(Fixtures.kana("わ")))
        assertEquals(DrawingProblem.SHAPE, r.problem)
        assertEquals(StrokeHint(StrokeFault.SHAPE, 1), r.hint)
        assertEquals(Fixtures.kana("わ"), r.lookedLike)
        assertTrue(r.score >= 0.6f, "close on average: ${r.score}")
    }

    @Test
    fun aSmallKanaIsNoRivalToItsFullSizeForm() {
        assertTrue(grader.grade(ref("つ"), Fixtures.kana("つ"), emptyList()).correct)
        // っ has stroke data (for words) but no card of its own.
        assertTrue(grader.grade(strokes.all.getValue("っ"), Fixtures.kana("つ"), emptyList()).correct, "same shape, smaller")
    }

    @Test
    fun theModelIsLaidOverTheDrawingAndLeftOutWhenTheCountDiffers() {
        val drawn = ref("す").map { s -> s.map { Point(it.x * 0.6f + 20f, it.y * 0.6f + 30f) } }
        val model = grader.grade(drawn, Fixtures.kana("す"), emptyList()).model!!
        assertEquals(2, model.size)
        model.flatten().zip(drawn.flatten()).forEach { (m, d) -> assertTrue(hypot(m.x - d.x, m.y - d.y) < 0.5f, "$m vs $d") }
        assertNull(grader.grade(drawn.take(1), Fixtures.kana("す"), emptyList()).model)
    }
}
