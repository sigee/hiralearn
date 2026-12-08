package hu.sigee.hiralearn.core

import hu.sigee.hiralearn.core.Fixtures.kana
import hu.sigee.hiralearn.core.Fixtures.strokes
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Drawings a learner made on a phone and was wrongly marked down for, traced from screenshots (pad pixels). Each is a
 * fair hand: a stroke tail a bit long, a loop a bit low, a top bar a bit short.
 */
class FieldDrawingsTest {
    private val grader = HandwritingGrader(strokes)
    private val drawable = Hiragana.all.filter { strokes.canDraw(it) }

    private fun s(vararg xy: Int): Stroke = xy.toList().chunked(2).map { (x, y) -> Point(x.toFloat(), y.toFloat()) }

    private val drawings = listOf(
        "ん" to listOf(
            s(405, 545, 350, 680, 290, 820, 230, 960, 185, 1060, 230, 960, 290, 850, 350, 760, 410, 715, 460, 710, 485, 760,
                470, 880, 460, 1000, 480, 1070, 530, 1080, 580, 1020, 650, 870),
        ),
        "ろ" to listOf(
            s(330, 550, 450, 540, 630, 525, 520, 640, 400, 760, 330, 830, 420, 800, 540, 800, 640, 850, 670, 950, 640, 1050,
                560, 1090, 450, 1090, 370, 1075),
        ),
        "ろ" to listOf(
            s(330, 690, 450, 690, 630, 700, 520, 800, 420, 900, 350, 990, 450, 950, 560, 945, 680, 990, 725, 1070, 690, 1170,
                580, 1240, 440, 1260),
        ),
        "み" to listOf(
            s(310, 630, 400, 600, 510, 580, 480, 660, 420, 780, 350, 900, 260, 990, 170, 1020, 135, 980, 170, 920, 270, 885,
                420, 885, 560, 920, 670, 985),
            s(655, 760, 630, 880, 580, 980, 515, 1065),
        ),
        "み" to listOf(
            s(180, 640, 270, 590, 360, 555, 360, 650, 340, 780, 300, 920, 250, 1000, 205, 1030, 145, 1000, 150, 940, 230, 920,
                370, 915, 500, 925, 620, 975),
            s(620, 730, 600, 850, 560, 960, 510, 1065),
        ),
        "み" to listOf(
            s(185, 625, 300, 590, 430, 560, 430, 640, 390, 760, 330, 880, 260, 980, 170, 1040, 120, 1010, 150, 940, 260, 900,
                400, 895, 530, 920, 670, 985),
            s(660, 770, 620, 880, 560, 990, 500, 1060),
        ),
    )

    @Test
    fun fairDrawingsPass() {
        drawings.forEach { (char, drawn) ->
            val r = grader.grade(drawn, kana(char), drawable)
            assertTrue(r.correct, "$char: $r")
        }
    }

    /**
     * A ら with a flat top bar and a corner where the curve starts: its bar is nearer the top tick of う, so on the plain
     * average over strokes the drawing was "closer to う" and was reported as a mix-up, though its long stroke is a ら.
     */
    private val raWithFlatTop = listOf(
        s(290, 492, 400, 490, 555, 493),
        s(287, 583, 275, 650, 265, 720, 262, 770, 300, 762, 360, 745, 430, 730, 500, 735, 560, 770, 600, 830, 607, 900, 585, 960,
            525, 1005, 445, 1025, 365, 1025),
    )

    @Test
    fun aShortStrokeDoesNotDecideWhichKanaADrawingIs() {
        val r = grader.grade(raWithFlatTop, kana("ら"), drawable)
        assertNotEquals(kana("う"), r.lookedLike, "$r")
        // And by its ink it is a fair ら.
        assertTrue(r.correct, "$r")
    }
}
