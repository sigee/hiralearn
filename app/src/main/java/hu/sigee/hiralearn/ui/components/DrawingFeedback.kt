package hu.sigee.hiralearn.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import hu.sigee.hiralearn.R
import hu.sigee.hiralearn.core.DrawingProblem
import hu.sigee.hiralearn.core.DrawingResult
import hu.sigee.hiralearn.core.StrokeFault
import hu.sigee.hiralearn.core.StrokeHint

/**
 * What went wrong with a drawing of [char], as specific as the grader could tell: the stroke-level hint when there is
 * one, else the general problem. [shape] is the screen's own wording for "doesn't look right".
 */
@Composable
fun drawingFeedback(result: DrawingResult, char: String, shape: String, nice: String): String {
    val count = pluralStringResource(R.plurals.draw_stroke_count, result.expectedStrokes, char, result.expectedStrokes, result.drawnStrokes)
    val hint = result.hint?.let { hintText(it) }
    return when (result.problem) {
        DrawingProblem.NONE -> nice
        DrawingProblem.STROKE_COUNT -> listOfNotNull(count, hint).joinToString(" ")
        DrawingProblem.STROKE_ORDER -> hint ?: stringResource(R.string.draw_order)
        DrawingProblem.STROKE_DIRECTION -> hint ?: stringResource(R.string.draw_direction)
        DrawingProblem.SHAPE -> hint ?: shape
    }
}

/** "Stroke 2: make it longer. The blue lines show the model over your writing; this stroke is in red." */
@Composable
private fun hintText(hint: StrokeHint): String {
    val phrase = when (hint.fault) {
        StrokeFault.ORDER -> stringResource(R.string.hint_order, hint.drawnAs + 1)
        StrokeFault.MISSING -> stringResource(R.string.hint_missing)
        StrokeFault.REVERSED -> stringResource(R.string.hint_reversed)
        StrokeFault.TOO_HIGH -> stringResource(R.string.hint_too_high)
        StrokeFault.TOO_LOW -> stringResource(R.string.hint_too_low)
        StrokeFault.TOO_FAR_LEFT -> stringResource(R.string.hint_too_far_left)
        StrokeFault.TOO_FAR_RIGHT -> stringResource(R.string.hint_too_far_right)
        StrokeFault.TOO_LONG -> stringResource(R.string.hint_too_long)
        StrokeFault.TOO_SHORT -> stringResource(R.string.hint_too_short)
        StrokeFault.STEEPER -> stringResource(R.string.hint_steeper)
        StrokeFault.FLATTER -> stringResource(R.string.hint_flatter)
        StrokeFault.SLANT -> stringResource(R.string.hint_slant)
        StrokeFault.ANGLE -> stringResource(R.string.hint_angle)
        StrokeFault.MORE_CURVED -> stringResource(R.string.hint_more_curved)
        StrokeFault.STRAIGHTER -> stringResource(R.string.hint_straighter)
        StrokeFault.BEND_OTHER_WAY -> stringResource(R.string.hint_bend_other_way)
        StrokeFault.LOOP -> stringResource(R.string.hint_loop)
        StrokeFault.SHAPE -> stringResource(R.string.hint_shape)
    }
    return stringResource(R.string.hint_stroke, hint.stroke + 1, phrase) + " " + stringResource(R.string.hint_marked)
}
