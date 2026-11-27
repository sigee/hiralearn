package hu.sigee.hiralearn.core

import hu.sigee.hiralearn.core.Fixtures.kana
import hu.sigee.hiralearn.core.Fixtures.strokes
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The stroke-level hint says what to change about which stroke. */
class StrokeHintTest {
    private val grader = HandwritingGrader(strokes)
    private val drawable = Hiragana.all.filter { strokes.canDraw(it) }
    private fun ref(c: String) = strokes.strokesFor(kana(c))!!

    private fun line(x0: Float, y0: Float, x1: Float, y1: Float, n: Int = 12) =
        List(n) { i -> Point(x0 + (x1 - x0) * i / (n - 1), y0 + (y1 - y0) * i / (n - 1)) }

    /** From (x0, y) to (x1, y), bulging by [bulge] (positive = downwards) in the middle. */
    private fun arc(x0: Float, x1: Float, y: Float, bulge: Float, n: Int = 24) =
        List(n) { i ->
            val t = i.toFloat() / (n - 1)
            Point(x0 + (x1 - x0) * t, y + bulge * sin(PI * t).toFloat())
        }

    // diagnose works in the normalised unit box.
    private fun diag(drawn: Stroke, reference: Stroke) =
        grader.diagnose(drawn.map { Point(it.x / 100, it.y / 100) }, reference.map { Point(it.x / 100, it.y / 100) })

    private fun moved(s: Stroke, dx: Float, dy: Float) = s.map { Point(it.x + dx, it.y + dy) }

    @Test
    fun rightDrawingHasNoHint() {
        drawable.forEach { assertNull(grader.grade(strokes.strokesFor(it)!!, it, drawable).hint, it.char) }
    }

    @Test
    fun aMovedStrokeIsNamedWithTheDirectionToMoveItBack() {
        // The moved strokes stay inside the bounding box, so the normalisation doesn't undo the move.
        val ke = ref("け")
        val low = grader.grade(listOf(ke[0], moved(ke[1], 0f, 35f), ke[2]), kana("け"), drawable)
        assertEquals(StrokeHint(StrokeFault.TOO_LOW, 1), low.hint)
        val left = grader.grade(listOf(ke[0], moved(ke[1], -28f, 0f), ke[2]), kana("け"), drawable)
        assertEquals(StrokeHint(StrokeFault.TOO_FAR_LEFT, 1), left.hint)
        val ko = ref("こ")
        assertEquals(StrokeHint(StrokeFault.TOO_HIGH, 1), grader.grade(listOf(ko[0], moved(ko[1], 0f, -30f)), kana("こ"), drawable).hint)
        // Moving the top stroke down shrinks the box: relative to it, the bottom stroke now looks too high, which is just as true.
        val closer = grader.grade(listOf(moved(ko[0], 0f, 30f), ko[1]), kana("こ"), drawable).hint
        assertTrue(closer == StrokeHint(StrokeFault.TOO_LOW, 0) || closer == StrokeHint(StrokeFault.TOO_HIGH, 1), "$closer")
    }

    @Test
    fun aBackwardStrokeIsNamed() {
        val sa = ref("さ")
        val r = grader.grade(listOf(sa[0], sa[1].reversed(), sa[2]), kana("さ"), drawable)
        assertEquals(DrawingProblem.STROKE_DIRECTION, r.problem)
        assertEquals(StrokeHint(StrokeFault.REVERSED, 1), r.hint)
    }

    @Test
    fun aBackwardStrokeIsNamedEvenWhenAnotherStrokeIsSloppy() {
        val ke = ref("け")
        val r = grader.grade(listOf(ke[0].reversed(), moved(ke[1], 0f, -8f), ke[2]), kana("け"), drawable)
        assertEquals(StrokeHint(StrokeFault.REVERSED, 0), r.hint)
    }

    @Test
    fun anyWobblyBackwardStrokeOfAnyKanaIsNamed() {
        var cases = 0
        var named = 0
        drawable.forEachIndexed { k, kana ->
            val s = strokes.strokesFor(kana)!!
            s.indices.forEach { j ->
                val rnd = Random(k * 10 + j)
                val drawn = s.mapIndexed { i, st -> (if (i == j) st.reversed() else st).map { Point(it.x + (rnd.nextFloat() - 0.5f) * 4, it.y + (rnd.nextFloat() - 0.5f) * 4) } }
                val r = grader.grade(drawn, kana, drawable)
                if (!r.correct) {
                    cases++
                    if (r.hint == StrokeHint(StrokeFault.REVERSED, j)) named++
                }
            }
        }
        assertTrue(named * 100 >= cases * 90, "$named of $cases backward strokes named")
    }

    @Test
    fun anyWobblySwapOfNeighbouringStrokesIsNamed() {
        var cases = 0
        var named = 0
        drawable.forEachIndexed { k, kana ->
            val s = strokes.strokesFor(kana)!!
            (0 until s.size - 1).forEach { j ->
                val rnd = Random(k * 10 + j)
                val swapped = s.toMutableList().also { it[j] = s[j + 1]; it[j + 1] = s[j] }
                val drawn = swapped.map { st -> st.map { Point(it.x + (rnd.nextFloat() - 0.5f) * 4, it.y + (rnd.nextFloat() - 0.5f) * 4) } }
                val r = grader.grade(drawn, kana, drawable)
                if (!r.correct) {
                    cases++
                    if (r.hint == StrokeHint(StrokeFault.ORDER, j + 1, drawnAs = j)) named++
                }
            }
        }
        assertTrue(named * 100 >= cases * 90, "$named of $cases swaps named")
    }

    @Test
    fun swappedStrokesSayWhichStrokeWasDrawnWhere() {
        val sa = ref("さ")
        val r = grader.grade(listOf(sa[1], sa[0], sa[2]), kana("さ"), drawable)
        assertEquals(StrokeHint(StrokeFault.ORDER, stroke = 1, drawnAs = 0), r.hint)
        val ke = ref("け")
        val r2 = grader.grade(listOf(ke[0], ke[2], ke[1]), kana("け"), drawable)
        assertEquals(StrokeHint(StrokeFault.ORDER, stroke = 2, drawnAs = 1), r2.hint)
        assertEquals(DrawingProblem.STROKE_ORDER, r2.problem)
    }

    @Test
    fun swappedStrokesWithWobbleAreStillAnOrderHint() {
        listOf("け", "さ", "き", "た", "は").forEach { c ->
            val s = ref(c)
            val swapped = listOf(s[1], s[0]) + s.drop(2)
            repeat(5) { seed ->
                val rnd = Random(seed)
                val wobbly = swapped.map { st -> st.map { Point(it.x + (rnd.nextFloat() - 0.5f) * 6, it.y + (rnd.nextFloat() - 0.5f) * 6) } }
                assertEquals(StrokeHint(StrokeFault.ORDER, 1, 0), grader.grade(wobbly, kana(c), drawable).hint, "$c seed $seed")
            }
        }
    }

    @Test
    fun aLeftOutStrokeIsNamed() {
        drawable.forEach { k ->
            val s = strokes.strokesFor(k)!!
            if (s.size < 2) return@forEach
            s.indices.forEach { skip ->
                val drawn = s.filterIndexed { i, _ -> i != skip }
                val r = grader.grade(drawn, k, drawable)
                assertEquals(DrawingProblem.STROKE_COUNT, r.problem, "${k.char} without ${skip + 1}")
                val hint = r.hint
                // Two identical-looking strokes (the dakuten ticks) can't be told apart: either one is a fine answer.
                assertTrue(hint != null && hint.fault == StrokeFault.MISSING, "${k.char} without ${skip + 1}: $hint")
                val same = HandwritingGrader.normalize(s).let { n -> n[hint.stroke] == n[skip] }
                assertTrue(hint.stroke == skip || same || adjacentTwin(s, hint.stroke, skip), "${k.char} without ${skip + 1}: $hint")
            }
        }
    }

    /** Neighbouring strokes so alike (dakuten ticks) that dropping either leaves nearly the same drawing. */
    private fun adjacentTwin(s: List<Stroke>, a: Int, b: Int): Boolean {
        if (kotlin.math.abs(a - b) != 1) return false
        val n = HandwritingGrader.normalize(s)
        val ra = HandwritingGrader.resample(n[a], 12)
        val rb = HandwritingGrader.resample(n[b], 12)
        return ra.indices.map { kotlin.math.hypot(ra[it].x - rb[it].x, ra[it].y - rb[it].y) }.average() < 0.12
    }

    @Test
    fun twoStrokesTooFewHasNoMissingHint() {
        val sa = ref("さ")
        assertNull(grader.grade(listOf(sa[0]), kana("さ"), drawable).hint)
    }

    @Test
    fun aHopelessDrawingGetsNoHint() {
        assertNull(grader.grade(ref("い"), kana("こ"), emptyList()).hint)
    }

    @Test
    fun diagnoseNamesSizeAngleAndBend() {
        val base = line(20f, 50f, 80f, 50f)
        assertEquals(StrokeFault.TOO_LONG, diag(line(5f, 50f, 95f, 50f), base))
        assertEquals(StrokeFault.TOO_SHORT, diag(line(40f, 50f, 60f, 50f), base))
        assertEquals(StrokeFault.TOO_HIGH, diag(line(20f, 30f, 80f, 30f), base))
        assertEquals(StrokeFault.TOO_LOW, diag(line(20f, 70f, 80f, 70f), base))
        assertEquals(StrokeFault.TOO_FAR_RIGHT, diag(line(40f, 50f, 100f, 50f), base))
        assertEquals(StrokeFault.TOO_FAR_LEFT, diag(line(0f, 50f, 60f, 50f), base))

        // A slightly sloping line drawn flat should be steeper, and the other way round.
        val sloped = rotated(base, 35.0)
        assertEquals(StrokeFault.STEEPER, diag(base, sloped))
        assertEquals(StrokeFault.FLATTER, diag(sloped, base))
        assertEquals(StrokeFault.SLANT, diag(rotated(base, -40.0), rotated(base, 40.0)))

        val curved = arc(20f, 80f, 50f, 15f)
        val flat = arc(20f, 80f, 50f, 0f)
        assertEquals(StrokeFault.MORE_CURVED, diag(flat, curved))
        assertEquals(StrokeFault.STRAIGHTER, diag(curved, flat))
        assertEquals(StrokeFault.BEND_OTHER_WAY, diag(arc(20f, 80f, 50f, -15f), curved))
    }

    @Test
    fun permutationsListEveryOrderIdentityFirst() {
        assertEquals(listOf(emptyList()), HandwritingGrader.permutations(0))
        assertEquals(
            listOf(listOf(0, 1, 2), listOf(0, 2, 1), listOf(2, 0, 1), listOf(1, 0, 2), listOf(1, 2, 0), listOf(2, 1, 0)),
            HandwritingGrader.permutations(3),
        )
        assertEquals(720, HandwritingGrader.permutations(6).toSet().size)
    }

    @Test
    fun sizeIsJudgedAlongTheWholeStrokeNotJustOneAxis() {
        val diagonal = line(30f, 30f, 70f, 70f)
        assertEquals(StrokeFault.TOO_LONG, diag(line(10f, 10f, 90f, 90f), diagonal))
        assertEquals(StrokeFault.TOO_SHORT, diag(line(42f, 42f, 58f, 58f), diagonal))
    }

    @Test
    fun anOrderSlipIsNamedEvenWhenAnotherStrokeIsOff() {
        // さ with its crossbars swapped and its bottom curve squashed: the order hint comes first.
        val sa = ref("さ")
        val squashed = sa[2].map { Point(it.x, sa[2][0].y + (it.y - sa[2][0].y) * 0.4f) }
        val drawn = listOf(moved(sa[1], 3f, 3f), sa[0], squashed)
        assertEquals(StrokeHint(StrokeFault.ORDER, 1, drawnAs = 0), grader.grade(drawn, kana("さ"), drawable).hint)
    }

    @Test
    fun aSwapOfStrokesThatDontMatchWellIsNotCalledAnOrderSlip() {
        // こ drawn as two crossed diagonals: swapping them helps a bit, but neither is recognisably a stroke of こ.
        val drawn = listOf(line(30f, 80f, 75f, 30f), line(30f, 25f, 75f, 85f))
        val hint = grader.grade(drawn, kana("こ"), emptyList()).hint
        assertTrue(hint?.fault != StrokeFault.ORDER, "$hint")
    }

    /** A made-up one-stroke kana: a horizontal line. One stroke, so its own error is the whole drawing's. */
    private val dash = StrokeLibrary.parse("く\t0,50 100,50")

    @Test
    fun aBackwardStrokeThatIsAlsoBentIsStillBackward() {
        val r = HandwritingGrader(dash).grade(listOf(arc(100f, 0f, 50f, 45f)), kana("く"), emptyList())
        assertEquals(StrokeHint(StrokeFault.REVERSED, 0), r.hint)
    }

    @Test
    fun aStrokeAsFarOffEitherWayRoundIsNotBackward() {
        // A line turned upright is just as far from the model forwards as backwards: that's an angle, not a direction.
        val r = HandwritingGrader(dash, passDistance = 0.3f).grade(listOf(line(50f, 0f, 50f, 100f)), kana("く"), emptyList())
        assertEquals(StrokeHint(StrokeFault.FLATTER, 0), r.hint)
    }

    @Test
    fun bendIsTheSidewaysBulgeOverTheChordLength() {
        // An arc on a 0.4-long chord bulging 0.1, tilted 30° and away from the origin: bend = ±0.1 / 0.4.
        fun tilted(bulge: Float) = rotated(arc(0.3f, 0.7f, 0.4f, bulge).map { Point(it.x + 0.2f, it.y + 0.1f) }, 30.0)
        assertEquals(0.25f, HandwritingGrader.bend(tilted(0.1f))!!, 0.002f)
        assertEquals(-0.25f, HandwritingGrader.bend(tilted(-0.1f))!!, 0.002f)
        assertEquals(0f, HandwritingGrader.bend(tilted(0f))!!, 0.002f)
        // A near-closed loop has no meaningful chord.
        val loop = List(30) { i -> (2 * PI * i / 29 * 0.9).let { t -> Point(cos(t).toFloat(), sin(t).toFloat()) } }
        assertNull(HandwritingGrader.bend(loop))
    }

    @Test
    fun aBulgeInTheWrongPlaceIsAShapeProblem() {
        // Same height of bulge, but early in the stroke instead of late: neither more nor less curved.
        fun skewed(peak: Float) = List(25) { i ->
            val t = i / 24f
            val s = if (t < peak) t / peak else (1 - t) / (1 - peak)
            Point(20f + 60f * t, 50f + 12f * sin(PI.toFloat() / 2 * s))
        }
        assertEquals(StrokeFault.SHAPE, diag(skewed(0.2f), skewed(0.8f)))
    }

    @Test
    fun aDotIsOnlyJudgedByWhereItIs() {
        val dot = line(50f, 50f, 54f, 54f)
        assertEquals(StrokeFault.TOO_LOW, diag(moved(dot, 0f, 20f), dot))
        assertEquals(StrokeFault.SHAPE, diag(line(50f, 50f, 54f, 50f), dot))
    }

    @Test
    fun aLoopTurnedAroundIsAnAngleProblem() {
        val loop = List(30) { i ->
            val t = 2 * PI * i / 29 * 0.9
            Point((50 + 25 * cos(t)).toFloat(), (50 + 25 * sin(t)).toFloat())
        }
        assertEquals(StrokeFault.ANGLE, diag(rotated(loop, 60.0), loop))
    }

    private fun rotated(s: Stroke, degrees: Double): Stroke {
        val a = Math.toRadians(degrees)
        val cx = s.map { it.x }.average(); val cy = s.map { it.y }.average()
        return s.map {
            val x = it.x - cx; val y = it.y - cy
            Point((cx + x * cos(a) - y * sin(a)).toFloat(), (cy + x * sin(a) + y * cos(a)).toFloat())
        }
    }
}
