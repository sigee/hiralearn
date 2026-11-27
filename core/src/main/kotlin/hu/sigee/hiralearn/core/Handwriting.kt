package hu.sigee.hiralearn.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

data class Point(val x: Float, val y: Float)

typealias Stroke = List<Point>

/**
 * Reference stroke data (KanjiVG, CC BY-SA 3.0), in a 109×109 box, strokes in the correct order
 * and direction. Only single-character kana have stroke data; yōon are written as two characters.
 */
class StrokeLibrary(private val byChar: Map<String, List<Stroke>>) {

    fun strokesFor(kana: Kana): List<Stroke>? = byChar[kana.char]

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
 * Both drawings are normalised (centred, uniformly scaled to a unit box) so size and position on the
 * pad do not matter. With the right stroke count, each drawn stroke is compared point-by-point with
 * the reference stroke of the same index, which also catches wrong order or direction. With a
 * different stroke count only the overall shape is compared, and the answer counts as wrong.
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
        val user = normalize(clean)
        val ref = normalize(reference)

        var hint: StrokeHint? = null
        val (distance, problem) = if (user.size == ref.size) {
            val ordered = orderedDistance(user, ref)
            val coarse = when {
                ordered <= passDistance -> DrawingProblem.NONE
                // Every stroke is in the right place, just drawn backwards somewhere.
                directionFreeDistance(user, ref) <= passDistance -> DrawingProblem.STROKE_DIRECTION
                // Right strokes, wrong order.
                assignmentDistance(user, ref) <= passDistance -> DrawingProblem.STROKE_ORDER
                else -> DrawingProblem.SHAPE
            }
            if (coarse != DrawingProblem.NONE) hint = sameCountHint(user, ref, coarse == DrawingProblem.STROKE_ORDER)
            ordered to when (hint?.fault) {
                StrokeFault.ORDER -> DrawingProblem.STROKE_ORDER
                StrokeFault.REVERSED -> DrawingProblem.STROKE_DIRECTION
                else -> coarse
            }
        } else {
            val shape = shapeDistance(user, ref)
            if (user.size < ref.size) hint = missingStroke(user, reference)
            shape to if (shape <= strokeCountHintDistance || hint != null) DrawingProblem.STROKE_COUNT else DrawingProblem.SHAPE
        }
        val correct = problem == DrawingProblem.NONE

        val lookedLike = if (correct) null else candidates
            .asSequence()
            .filter { it.id != target.id && library.canDraw(it) && it.char != target.char }
            .mapNotNull { other ->
                val otherRef = normalize(library.strokesFor(other) ?: return@mapNotNull null)
                val d = if (otherRef.size == user.size) orderedDistance(user, otherRef) else Float.MAX_VALUE
                if (d <= passDistance) other to d else null
            }
            .minByOrNull { it.second }
            ?.takeIf { it.second < distance }
            ?.first

        return DrawingResult(
            correct = correct,
            score = (1f - distance / (passDistance * 2.5f)).coerceIn(0f, 1f),
            problem = problem,
            expectedStrokes = reference.size,
            drawnStrokes = clean.size,
            lookedLike = lookedLike,
            hint = hint,
        )
    }

    /**
     * Same stroke count, wrong drawing: first a stroke order slip (if matching strokes up differently explains the
     * drawing), then a stroke drawn backwards, then what is most wrong with the worst stroke.
     */
    private fun sameCountHint(user: List<Stroke>, ref: List<Stroke>, orderSure: Boolean): StrokeHint? {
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
        return StrokeHint(diagnose(user[worst], ref[worst]), worst)
    }

    /** One stroke too few: which reference stroke has no drawn counterpart, if every drawn stroke matches one well. */
    private fun missingStroke(user: List<Stroke>, reference: List<Stroke>): StrokeHint? {
        if (reference.size - user.size != 1) return null
        // Drawn strokes keep their order, so the missing one is wherever skipping it fits best. The rest is normalised
        // on its own, as the drawing was: leaving out an outer stroke changes the bounding box.
        return reference.indices.map { skip ->
            val rest = normalize(reference.filterIndexed { i, _ -> i != skip })
            skip to user.indices.maxOf { strokeDistance(user[it], rest[it]) }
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

    private fun strokeDistance(a: Stroke, b: Stroke): Float {
        val ra = resample(a, SAMPLES)
        val rb = resample(b, SAMPLES)
        return ra.indices.map { dist(ra[it], rb[it]) }.average().toFloat()
    }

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

        private fun dist(a: Point, b: Point) = hypot(a.x - b.x, a.y - b.y)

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
