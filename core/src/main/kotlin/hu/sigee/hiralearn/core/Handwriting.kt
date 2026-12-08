package hu.sigee.hiralearn.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

data class Point(val x: Float, val y: Float)

typealias Stroke = List<Point>

/**
 * Reference stroke data (KanjiVG, CC BY-SA 3.0), in a 109×109 box, strokes in the correct order
 * and direction. Only single-character kana have stroke data; yōon are written as two characters.
 */
class StrokeLibrary(private val byChar: Map<String, List<Stroke>>) {

    fun strokesFor(kana: Kana): List<Stroke>? = byChar[kana.char]

    /** Every character with stroke data, with its strokes. */
    internal val all: Map<String, List<Stroke>> get() = byChar

    fun canDraw(kana: Kana): Boolean = kana.group != KanaGroup.YOON && byChar.containsKey(kana.char)

    companion object {
        const val BOX = 109f

        fun parse(text: String): StrokeLibrary {
            val map = text.lineSequence()
                .filter { it.isNotBlank() && !it.startsWith("#") }
                .associate { line ->
                    val (char, data) = line.split('\t', limit = 2)
                    char to data.split(';').map { stroke ->
                        stroke.trim().split(' ').map { pair ->
                            val (x, y) = pair.split(',')
                            Point(x.toFloat(), y.toFloat())
                        }
                    }
                }
            return StrokeLibrary(map)
        }

        /** Loads the bundled resource; works on the JVM and on Android (Java resources are packaged in the APK). */
        fun loadBundled(): StrokeLibrary {
            val stream = StrokeLibrary::class.java.getResourceAsStream("/hiragana_strokes.txt")
                ?: error("hiragana_strokes.txt missing from resources")
            return parse(stream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        }
    }
}

enum class DrawingProblem { NONE, STROKE_COUNT, STROKE_ORDER, STROKE_DIRECTION, SHAPE }

data class DrawingResult(
    val correct: Boolean,
    /** 0..1, how close the drawing is to the reference. */
    val score: Float,
    val problem: DrawingProblem,
    val expectedStrokes: Int,
    val drawnStrokes: Int,
    /** A different kana the drawing matches well — the learner probably mixed them up. */
    val lookedLike: Kana?,
    /** What to fix, stroke by stroke; null when the drawing is right or too far off to say. */
    val hint: StrokeHint? = null,
    /**
     * The reference strokes laid over the learner's drawing (same position, size and proportions as their writing), so
     * that the model shown with it is the one it was compared with. Null when the stroke counts differ (then only the
     * whole shape was compared, and the plain reference is the better guide).
     */
    val model: List<Stroke>? = null,
)

/** The one thing about one stroke that would bring a wrong drawing closest to right. */
enum class StrokeFault {
    /** A drawn stroke belongs elsewhere in the order. */
    ORDER,

    /** The drawing lacks this stroke (and only this one). */
    MISSING,
    REVERSED,
    TOO_HIGH,
    TOO_LOW,
    TOO_FAR_LEFT,
    TOO_FAR_RIGHT,
    TOO_LONG,
    TOO_SHORT,

    /** Should be closer to vertical. */
    STEEPER,

    /** Should be closer to horizontal. */
    FLATTER,

    /** Leans the mirrored way (/ instead of \ or back). */
    SLANT,

    /** Turned, but not simply steeper or flatter (a looped or hooked stroke). */
    ANGLE,
    MORE_CURVED,
    STRAIGHTER,
    BEND_OTHER_WAY,

    /** The reference stroke loops (crosses itself); the drawn one does not. */
    LOOP,

    /** Off in a way none of the above describes. */
    SHAPE,
}

/**
 * [stroke] is the 0-based index of the reference stroke the hint is about (the one to highlight on the model).
 * For [StrokeFault.ORDER], [drawnAs] is the 0-based index under which the learner drew it.
 */
data class StrokeHint(val fault: StrokeFault, val stroke: Int, val drawnAs: Int = stroke)

/**
 * Grades a handwritten kana against reference strokes.
 *
 * The reference is scaled to a unit box and the drawing laid over it ([Fit]), so size, position on the pad and slightly
 * narrow or wide proportions do not matter. With the right stroke count, each drawn stroke is matched along its length
 * with the reference stroke of the same index ([warpedDistance]), which also catches wrong order or direction; the
 * drawing passes when it is close on average and not clearly closer to another kana. With a different stroke count
 * only the overall shape is compared, and the answer counts as wrong.
 */
class HandwritingGrader(
    private val library: StrokeLibrary,
    private val passDistance: Float = 0.12f,
    /**
     * How close the overall shape must be to say "right shape, wrong stroke count". Point-cloud distance ignores
     * stroke structure, so it needs a much tighter bound than [passDistance]: at 0.12, over half of all drawings of a
     * *different* kana got the stroke-count hint. Half of it keeps every merged or split stroke (with wobble) and
     * misfires on ~2% of other kana, mostly a base kana drawn for its dakuten form, which is a stroke-count slip anyway.
     */
    private val strokeCountHintDistance: Float = passDistance / 2,
) {
    fun grade(drawn: List<Stroke>, target: Kana, candidates: Collection<Kana>): DrawingResult {
        val reference = library.strokesFor(target) ?: error("No strokes for ${target.char}")
        val clean = drawn.filter { it.isNotEmpty() }
        if (clean.isEmpty()) {
            return DrawingResult(false, 0f, DrawingProblem.SHAPE, reference.size, 0, null)
        }
        val ref = normalize(reference)
        val fit = Fit.of(clean, ref)
        val user = fit.toReference(clean)

        var hint: StrokeHint? = null
        val (distance, problem) = if (user.size == ref.size) {
            val perStroke = user.indices.map { strokeDistance(user[it], ref[it]) }
            val ordered = perStroke.average().toFloat()
            // Close on average, and every stroke recognisably its own (one short stroke drawn backwards hardly moves the average).
            val near = ordered <= passDistance && perStroke.all { it <= passDistance * STROKE_LIMIT }
            // A loop is a small part of a stroke, so the distance hardly notices it missing: a check mark and an arc were a す.
            val loopless = firstLooplessStroke(user, ref)
            val close = near && loopless == null
            val coarse = when {
                close && !closerKana(clean, target, inkDistance(user, ref)) -> DrawingProblem.NONE
                // Close, but clearly closer to a look-alike, or a loop left out.
                near -> DrawingProblem.SHAPE
                // Every stroke is in the right place, just drawn backwards somewhere.
                directionFreeDistance(user, ref) <= passDistance -> DrawingProblem.STROKE_DIRECTION
                // Right strokes, wrong order.
                assignmentDistance(user, ref) <= passDistance -> DrawingProblem.STROKE_ORDER
                else -> DrawingProblem.SHAPE
            }
            hint = when {
                coarse == DrawingProblem.NONE -> null
                close -> StrokeHint(StrokeFault.SHAPE, perStroke.indices.maxBy { perStroke[it] })
                near -> StrokeHint(StrokeFault.LOOP, loopless!!)
                else -> sameCountHint(clean, user, ref, coarse == DrawingProblem.STROKE_ORDER)
            }
            // The score tells how close the drawing came; a stroke over its own limit, or a loop left out, counts as over the
            // pass mark too.
            maxOf(ordered, perStroke.max() / STROKE_LIMIT, if (loopless != null) passDistance else 0f) to when (hint?.fault) {
                StrokeFault.ORDER -> DrawingProblem.STROKE_ORDER
                StrokeFault.REVERSED -> DrawingProblem.STROKE_DIRECTION
                else -> coarse
            }
        } else {
            // No stroke-by-stroke match to fit on: compare the whole shapes as both fill their box.
            val boxed = normalize(clean)
            val shape = shapeDistance(boxed, ref)
            if (boxed.size < ref.size) hint = missingStroke(boxed, reference)
            shape to if (shape <= strokeCountHintDistance || hint != null) DrawingProblem.STROKE_COUNT else DrawingProblem.SHAPE
        }
        val correct = problem == DrawingProblem.NONE

        val lookedLike = if (correct) null else candidates
            .asSequence()
            .filter { it.id != target.id && library.canDraw(it) && it.char != target.char }
            .mapNotNull { other ->
                val otherRef = normalize(library.strokesFor(other) ?: return@mapNotNull null)
                if (otherRef.size != user.size) return@mapNotNull null
                val placed = Fit.of(clean, otherRef).toReference(clean)
                val d = orderedDistance(placed, otherRef)
                if (d <= passDistance && firstLooplessStroke(placed, otherRef) == null) Triple(other, d, inkDistance(placed, otherRef)) else null
            }
            // Which kana a drawing resembles more is judged by its ink: a short tick (the first stroke of ら or う) can't
            // outweigh the long stroke that makes the kana.
            .minByOrNull { it.third }
            ?.takeIf { if (user.size == ref.size) it.third < inkDistance(user, ref) else it.second < distance }
            ?.first

        return DrawingResult(
            correct = correct,
            score = (1f - distance / (passDistance * 2.5f)).coerceIn(0f, 1f),
            problem = problem,
            expectedStrokes = reference.size,
            drawnStrokes = clean.size,
            lookedLike = lookedLike,
            hint = hint,
            model = if (clean.size == ref.size) fit.toDrawing(ref) else null,
        )
    }

    /**
     * Same stroke count, wrong drawing: first a stroke order slip (if matching strokes up differently explains the
     * drawing), then a stroke drawn backwards, then what is most wrong with the worst stroke.
     */
    private fun sameCountHint(drawn: List<Stroke>, user: List<Stroke>, ref: List<Stroke>, orderSure: Boolean): StrokeHint? {
        val cost = user.map { u -> ref.map { r -> strokeDistance(u, r) } }
        val perm = permutations(user.size).minBy { p -> p.indices.sumOf { cost[it][p[it]].toDouble() } }
        val misplaced = perm.indices.filter { perm[it] != it }
        if (misplaced.isNotEmpty()) {
            val convincing = misplaced.all { cost[it][perm[it]] <= passDistance * LOOSE_MATCH }
            if (orderSure || convincing) return StrokeHint(StrokeFault.ORDER, perm[misplaced[0]], drawnAs = misplaced[0])
        }
        val distances = user.indices.map { strokeDistance(user[it], ref[it]) }
        user.indices.firstOrNull { i ->
            val back = strokeDistance(user[i].reversed(), ref[i])
            distances[i] > passDistance && back <= passDistance * LOOSE_MATCH && back < distances[i] * REVERSE_GAIN
        }?.let { return StrokeHint(StrokeFault.REVERSED, it) }
        val worst = distances.indices.maxBy { distances[it] }
        if (distances[worst] > passDistance * HOPELESS) return null
        return StrokeHint(diagnose(placedByTheOthers(drawn, ref, worst) ?: user[worst], ref[worst]), worst)
    }

    /**
     * Stroke [i] of the drawing laid over the reference by a fit to the other strokes alone. Fitted to the whole drawing,
     * a misplaced stroke drags the frame along: a こ with its strokes too close got blown up until its strokes read as
     * too long. Null when the other strokes carry too little ink to fit on (a dot or two).
     */
    private fun placedByTheOthers(drawn: List<Stroke>, ref: List<Stroke>, i: Int): Stroke? {
        fun ink(s: List<Stroke>) = s.sumOf { length(resample(it, SAMPLES)).toDouble() }
        val others = ref.filterIndexed { j, _ -> j != i }
        if (ink(others) < ink(ref) * MIN_FRAME_INK) return null
        val fit = Fit.of(drawn.filterIndexed { j, _ -> j != i }, others)
        return fit.toReference(listOf(drawn[i]))[0]
    }

    /** One stroke too few: which reference stroke has no drawn counterpart, if every drawn stroke matches one well. */
    private fun missingStroke(user: List<Stroke>, reference: List<Stroke>): StrokeHint? {
        if (reference.size - user.size != 1) return null
        // Drawn strokes keep their order, so the missing one is wherever skipping it fits best. The rest is normalised
        // on its own, as the drawing was: leaving out an outer stroke changes the bounding box.
        return reference.indices.map { skip ->
            val rest = normalize(reference.filterIndexed { i, _ -> i != skip })
            skip to user.indices.maxOf { lockstepDistance(user[it], rest[it]) }
        }.minBy { it.second }.takeIf { it.second <= passDistance }?.let { StrokeHint(StrokeFault.MISSING, it.first) }
    }


    /**
     * Splits the error of one stroke into position, size, rotation and bend, and names the biggest. Each part is how
     * much the distance drops once that part is undone (the bend is what is left after undoing the others).
     */
    internal fun diagnose(drawn: Stroke, reference: Stroke): StrokeFault {
        val u = resample(drawn, SAMPLES)
        val r = resample(reference, SAMPLES)
        val d = meanDistance(u, r)
        // Anchored at the middle of the chord, so a missing bend doesn't read as a shift; loops use their centroid.
        val cu = anchor(u)
        val cr = anchor(r)
        val shift = Point(cr.x - cu.x, cr.y - cu.y)
        val a = u.map { Point(it.x - cu.x, it.y - cu.y) }
        val b = r.map { Point(it.x - cr.x, it.y - cr.y) }
        val translated = meanDistance(a, b)
        val positionGain = d - translated

        val positionFault = when {
            abs(shift.x) > abs(shift.y) -> if (shift.x > 0) StrokeFault.TOO_FAR_LEFT else StrokeFault.TOO_FAR_RIGHT
            else -> if (shift.y > 0) StrokeFault.TOO_HIGH else StrokeFault.TOO_LOW
        }
        // A dot or tick has no meaningful size, angle or bend at this resolution.
        if (length(r) < SHORT_STROKE) return if (hypot(shift.x, shift.y) >= MIN_SHIFT) positionFault else StrokeFault.SHAPE

        // Least-squares similarity (Procrustes) of the centred drawn stroke onto the centred reference.
        val norm = a.sumOf { (it.x * it.x + it.y * it.y).toDouble() }.coerceAtLeast(1e-9)
        val dot = a.indices.sumOf { (a[it].x * b[it].x + a[it].y * b[it].y).toDouble() }
        val cross = a.indices.sumOf { (a[it].x * b[it].y - a[it].y * b[it].x).toDouble() }
        val scale = (hypot(dot, cross) / norm).toFloat()
        val angle = atan2(cross, dot).toFloat()
        val sizeGain = translated - meanDistance(a.map { Point(it.x * scale, it.y * scale) }, b)
        val angleGain = translated - meanDistance(rotate(a, angle, 1f), b)
        val residual = meanDistance(rotate(a, angle, scale), b)

        return when (maxOf(positionGain, sizeGain, angleGain, residual)) {
            positionGain -> positionFault
            sizeGain -> if (scale > 1f) StrokeFault.TOO_SHORT else StrokeFault.TOO_LONG
            angleGain -> angleFault(u, r)
            else -> bendFault(u, r)
        }
    }

    private fun angleFault(u: List<Point>, r: List<Point>): StrokeFault {
        val cu = chord(u)
        val cr = chord(r)
        // Loops and hooks: the chord says little about which way the stroke points.
        if (hypot(cu.x, cu.y) < length(u) * STRAIGHTISH || hypot(cr.x, cr.y) < length(r) * STRAIGHTISH) return StrokeFault.ANGLE
        fun steepness(c: Point) = Math.toDegrees(atan2(abs(c.y), abs(c.x)).toDouble())
        val diff = steepness(cr) - steepness(cu)
        return when {
            diff > MIN_TILT_DEGREES -> StrokeFault.STEEPER
            diff < -MIN_TILT_DEGREES -> StrokeFault.FLATTER
            // Same steepness, but one leans like / and the other like \ (y grows downwards).
            ((cu.x > 0) == (cu.y > 0)) != ((cr.x > 0) == (cr.y > 0)) -> StrokeFault.SLANT
            else -> StrokeFault.ANGLE
        }
    }

    private fun bendFault(u: List<Point>, r: List<Point>): StrokeFault {
        val bu = bend(u) ?: return StrokeFault.SHAPE
        val br = bend(r) ?: return StrokeFault.SHAPE
        return when {
            (bu > 0) != (br > 0) && abs(br) > CLEAR_BEND && abs(bu) > CLEAR_BEND / 2 -> StrokeFault.BEND_OTHER_WAY
            abs(br) - abs(bu) > BEND_DIFFERENCE -> StrokeFault.MORE_CURVED
            abs(bu) - abs(br) > BEND_DIFFERENCE -> StrokeFault.STRAIGHTER
            else -> StrokeFault.SHAPE
        }
    }

    /**
     * Whether the drawing matches another kana better than [target] (at [distance], by [inkDistance]). Close on average
     * can still be the look-alike when two kana differ only in a small loop or hook (る for ろ, ぬ for め, ね for れ).
     */
    private fun closerKana(drawn: List<Stroke>, target: Kana, distance: Float): Boolean {
        val ref = normalize(library.strokesFor(target)!!)
        return library.all.any { (char, strokes) ->
            if (char == target.char || strokes.size != drawn.size) return@any false
            val other = normalize(strokes)
            // A shape that can't be told apart from the target once size is set aside (っ for つ) is no rival.
            orderedDistance(Fit.of(other, ref).toReference(other), ref) > passDistance * INDISTINGUISHABLE &&
                Fit.of(drawn, other).toReference(drawn).let { placed ->
                    inkDistance(placed, other) < distance * CLEARLY_CLOSER && firstLooplessStroke(placed, other) == null
                }
        }
    }

    /**
     * The first stroke of [ref] that loops while its counterpart in [user] (laid over [ref]) does not come back near
     * itself, or null. A loop drawn a little open, or smaller than the model's, still counts.
     */
    private fun firstLooplessStroke(user: List<Stroke>, ref: List<Stroke>): Int? =
        ref.indices.firstOrNull { loops(ref[it]) && !loops(user[it], span = 2) && selfGap(user[it]) > LOOP_GAP }

    /** Like [orderedDistance], but each stroke counts by the length of its reference stroke. */
    private fun inkDistance(user: List<Stroke>, ref: List<Stroke>): Float {
        val ink = ref.map { length(resample(it, SAMPLES)) }
        return user.indices.sumOf { (strokeDistance(user[it], ref[it]) * ink[it]).toDouble() }.toFloat() / ink.sum()
    }

    private fun orderedDistance(user: List<Stroke>, ref: List<Stroke>): Float =
        user.indices.map { strokeDistance(user[it], ref[it]) }.average().toFloat()

    private fun directionFreeDistance(user: List<Stroke>, ref: List<Stroke>): Float =
        user.indices.map { minOf(strokeDistance(user[it], ref[it]), strokeDistance(user[it].reversed(), ref[it])) }
            .average().toFloat()

    /** Greedy best matching of drawn strokes to reference strokes, ignoring order. */
    private fun assignmentDistance(user: List<Stroke>, ref: List<Stroke>): Float {
        val pairs = user.indices.flatMap { u -> ref.indices.map { r -> Triple(u, r, strokeDistance(user[u], ref[r])) } }
            .sortedBy { it.third }
        val usedU = mutableSetOf<Int>()
        val usedR = mutableSetOf<Int>()
        var total = 0f
        for ((u, r, d) in pairs) {
            if (u in usedU || r in usedR) continue
            usedU += u; usedR += r; total += d
        }
        return total / user.size
    }

    private fun strokeDistance(a: Stroke, b: Stroke): Float = warpedDistance(resample(a, SAMPLES), resample(b, SAMPLES))

    /** Point-by-point mean distance, without the elastic match: stricter, for telling which stroke is missing. */
    private fun lockstepDistance(a: Stroke, b: Stroke): Float = meanDistance(resample(a, SAMPLES), resample(b, SAMPLES))

    /** Symmetric mean nearest-point distance between the two drawings as point clouds. */
    private fun shapeDistance(user: List<Stroke>, ref: List<Stroke>): Float {
        val u = user.flatMap { resample(it, SAMPLES) }
        val r = ref.flatMap { resample(it, SAMPLES) }
        fun oneWay(from: List<Point>, to: List<Point>) = from.map { p -> to.minOf { dist(p, it) } }.average()
        return ((oneWay(u, r) + oneWay(r, u)) / 2).toFloat()
    }

    companion object {
        private const val SAMPLES = 24

        /** A stroke this close to a reference stroke (in passDistances) is recognisably that stroke. */
        private const val LOOSE_MATCH = 1.5f

        /** A stroke further off than this (in passDistances) gets no specific hint: it is just not the right stroke. */
        private const val HOPELESS = 4f

        /** Two kana whose references are this close (in passDistances) look the same once size is set aside. */
        private const val INDISTINGUISHABLE = 0.25f

        /** No single stroke may be further off than this (in passDistances), however good the rest. */
        private const val STROKE_LIMIT = 1.25f

        /** Share of the ink the other strokes must hold to place one stroke by them. */
        private const val MIN_FRAME_INK = 0.4f

        /** A look-alike wins only when the drawing is this much closer to it, so a fair but sloppy hand keeps the benefit of the doubt. */
        private const val CLEARLY_CLOSER = 0.8f

        /** Reversing must cut a stroke's distance at least this much to call it backwards. */
        private const val REVERSE_GAIN = 0.6f

        /** Strokes shorter than this (unit box) are dots: only their position is judged. */
        private const val SHORT_STROKE = 0.15f
        private const val MIN_SHIFT = 0.05f

        /** A chord shorter than this share of the path means a looped or hooked stroke. */
        private const val STRAIGHTISH = 0.45f
        private const val MIN_TILT_DEGREES = 12.0

        /** Bend = largest sideways distance from the chord, relative to the chord. */
        private const val CLEAR_BEND = 0.08f
        private const val BEND_DIFFERENCE = 0.06f

        /**
         * How far a drawn loop may stay open (unit box). Fair hands come within 0.04 of themselves; the arc drawn for the
         * looped stroke of す in a check-mark-and-arc と stayed 0.34 away.
         */
        private const val LOOP_GAP = 0.1f

        /** Samples along a stroke for finding loops, and how many apart two of them must be to close one. */
        private const val LOOP_SAMPLES = 48
        private const val LOOP_SPAN = LOOP_SAMPLES / 4

        /** How far (in samples) the elastic match may run ahead or behind along a stroke. */
        private const val WARP_BAND = SAMPLES / 6

        private fun dist(a: Point, b: Point) = hypot(a.x - b.x, a.y - b.y)

        /**
         * Mean distance between two equally sampled strokes, matching points along them elastically (dynamic time
         * warping within [WARP_BAND]): a bar drawn a bit short or a loop a bit large shifts where the rest of the stroke
         * falls along it, which point-by-point matching would count against every later point. Both ends stay
         * matched to each other, so a stroke drawn backwards is still far off. Diagonal steps weigh 2 and the sum is
         * divided by the two lengths, so lock-step matching gives exactly the plain mean distance.
         */
        internal fun warpedDistance(a: List<Point>, b: List<Point>): Float {
            val n = a.size
            val m = b.size
            val acc = Array(n) { FloatArray(m) { Float.POSITIVE_INFINITY } }
            for (i in 0 until n) {
                for (j in maxOf(0, i - WARP_BAND)..minOf(m - 1, i + WARP_BAND)) {
                    val c = dist(a[i], b[j])
                    acc[i][j] = when {
                        i == 0 && j == 0 -> 2 * c
                        else -> minOf(
                            if (i > 0 && j > 0) acc[i - 1][j - 1] + 2 * c else Float.POSITIVE_INFINITY,
                            if (i > 0) acc[i - 1][j] + c else Float.POSITIVE_INFINITY,
                            if (j > 0) acc[i][j - 1] + c else Float.POSITIVE_INFINITY,
                        )
                    }
                }
            }
            return acc[n - 1][m - 1] / (n + m)
        }

        /** Whether the stroke crosses itself somewhere a loop could be (not just where a sharp turn doubles back on itself). */
        internal fun loops(stroke: Stroke, span: Int = LOOP_SPAN): Boolean {
            val p = resample(stroke, LOOP_SAMPLES)
            for (i in p.indices) for (j in i + span until p.lastIndex) if (segmentsCross(p[i], p[i + 1], p[j], p[j + 1])) return true
            return false
        }

        /** How near the stroke comes to itself between points at least [LOOP_SPAN] samples apart. */
        internal fun selfGap(stroke: Stroke): Float {
            val p = resample(stroke, LOOP_SAMPLES)
            var best = Float.POSITIVE_INFINITY
            for (i in p.indices) for (j in i + LOOP_SPAN until p.size) best = minOf(best, dist(p[i], p[j]))
            return best
        }

        private fun segmentsCross(a: Point, b: Point, c: Point, d: Point): Boolean {
            fun side(p: Point, q: Point, r: Point) = (q.x - p.x) * (r.y - p.y) - (q.y - p.y) * (r.x - p.x)
            return side(a, b, c) * side(a, b, d) < 0 && side(c, d, a) * side(c, d, b) < 0
        }

        private fun meanDistance(a: List<Point>, b: List<Point>) = a.indices.map { dist(a[it], b[it]) }.average().toFloat()

        /**
         * Every order of 0 until [n], the identity first (so it wins ties). Hiragana have at most 6 strokes: 720 orders,
         * few enough to try them all.
         */
        internal fun permutations(n: Int): List<List<Int>> =
            if (n == 0) listOf(emptyList()) else permutations(n - 1).flatMap { p -> (p.size downTo 0).map { p.take(it) + (n - 1) + p.drop(it) } }

        private fun anchor(p: List<Point>): Point {
            val c = chord(p)
            return if (hypot(c.x, c.y) >= length(p) * STRAIGHTISH) {
                Point((p.first().x + p.last().x) / 2, (p.first().y + p.last().y) / 2)
            } else {
                Point(p.map { it.x }.average().toFloat(), p.map { it.y }.average().toFloat())
            }
        }

        private fun length(p: List<Point>) = (1 until p.size).sumOf { dist(p[it - 1], p[it]).toDouble() }.toFloat()

        private fun chord(p: List<Point>) = Point(p.last().x - p.first().x, p.last().y - p.first().y)

        private fun rotate(p: List<Point>, angle: Float, scale: Float): List<Point> {
            val c = cos(angle) * scale
            val s = sin(angle) * scale
            return p.map { Point(it.x * c - it.y * s, it.x * s + it.y * c) }
        }

        /** Signed largest deviation from the start–end chord, relative to the chord; null for loops and hooks. */
        internal fun bend(p: List<Point>): Float? {
            val c = chord(p)
            val len = hypot(c.x, c.y)
            if (len < 1e-6f || len < length(p) * STRAIGHTISH) return null
            val s = p.first()
            return p.map { (c.x * (it.y - s.y) - c.y * (it.x - s.x)) / len }.maxBy { abs(it) } / len
        }

        /** Centre the drawing and scale its larger side to 1, keeping the aspect ratio. */
        fun normalize(strokes: List<Stroke>): List<Stroke> {
            val all = strokes.flatten()
            val minX = all.minOf { it.x }; val maxX = all.maxOf { it.x }
            val minY = all.minOf { it.y }; val maxY = all.maxOf { it.y }
            val size = max(max(maxX - minX, maxY - minY), 1e-3f)
            val cx = (minX + maxX) / 2; val cy = (minY + maxY) / 2
            return strokes.map { s -> s.map { Point((it.x - cx) / size, (it.y - cy) / size) } }
        }

        /** Resample a polyline to [n] points evenly spaced along its length. */
        fun resample(stroke: Stroke, n: Int): List<Point> {
            if (stroke.size == 1) return List(n) { stroke[0] }
            val lengths = FloatArray(stroke.size)
            for (i in 1 until stroke.size) lengths[i] = lengths[i - 1] + dist(stroke[i - 1], stroke[i])
            val total = lengths.last()
            if (total < 1e-6f) return List(n) { stroke[0] }
            val out = ArrayList<Point>(n)
            var seg = 1
            for (k in 0 until n) {
                val target = total * k / (n - 1)
                while (seg < stroke.lastIndex && lengths[seg] < target) seg++
                val segLen = lengths[seg] - lengths[seg - 1]
                val t = if (segLen < 1e-6f) 0f else ((target - lengths[seg - 1]) / segLen).coerceIn(0f, 1f)
                val a = stroke[seg - 1]; val b = stroke[seg]
                out += Point(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
            }
            return out
        }
    }
}

/**
 * Places a drawing over a reference: centres it on the reference and scales it to the same spread, letting its
 * proportions differ a little (a slightly narrow or wide hand is still the same kana).
 *
 * Centre and spread are ink-weighted means over every stroke, not the bounding box. With the bounding box, one stroke
 * whose tail runs a bit long moved and shrank every other stroke, so a well-placed stroke could be judged misplaced.
 */
internal class Fit private constructor(
    private val from: Point,
    private val to: Point,
    private val sx: Float,
    private val sy: Float,
) {
    fun toReference(strokes: List<Stroke>): List<Stroke> =
        strokes.map { s -> s.map { Point((it.x - from.x) * sx + to.x, (it.y - from.y) * sy + to.y) } }

    /** The reference (in its own frame) placed over the drawing. */
    fun toDrawing(strokes: List<Stroke>): List<Stroke> =
        strokes.map { s -> s.map { Point((it.x - to.x) / sx + from.x, (it.y - to.y) / sy + from.y) } }

    private class Spread(val centre: Point, val vx: Float, val vy: Float)

    companion object {
        /** How much the drawing may be stretched along one axis (and squeezed along the other) to match. */
        const val MAX_STRETCH = 1.15f
        private const val TINY = 1e-6f

        fun of(drawn: List<Stroke>, reference: List<Stroke>): Fit {
            val d = spread(drawn)
            val r = spread(reference)
            if (d.vx + d.vy < TINY) return Fit(d.centre, r.centre, 1f, 1f)
            // Stretch x by f and y by 1/f so the width-to-height ratios agree, within limits.
            val f = if (d.vx < TINY || d.vy < TINY || r.vx < TINY || r.vy < TINY) 1f
            else sqrt(sqrt((r.vx / r.vy) / (d.vx / d.vy))).coerceIn(1 / MAX_STRETCH, MAX_STRETCH)
            val k = sqrt((r.vx + r.vy) / (d.vx * f * f + d.vy / (f * f)))
            return Fit(d.centre, r.centre, k * f, k / f)
        }

        /** Ink-weighted centre and variance: each stroke counts by its length, so a dot hardly moves the centre. */
        private fun spread(strokes: List<Stroke>): Spread {
            val samples = strokes.filter { it.isNotEmpty() }.map { s ->
                val len = (1 until s.size).sumOf { hypot(s[it].x - s[it - 1].x, s[it].y - s[it - 1].y).toDouble() }
                HandwritingGrader.resample(s, SAMPLES) to len.coerceAtLeast(1e-3)
            }
            val total = samples.sumOf { it.second * SAMPLES }
            fun mean(f: (Point) -> Float) = samples.sumOf { (pts, w) -> pts.sumOf { f(it) * w } } / total
            val cx = mean { it.x }
            val cy = mean { it.y }
            val vx = mean { (it.x - cx).toFloat().let { d -> d * d } }
            val vy = mean { (it.y - cy).toFloat().let { d -> d * d } }
            return Spread(Point(cx.toFloat(), cy.toFloat()), vx.toFloat(), vy.toFloat())
        }

        private const val SAMPLES = 24
    }
}
