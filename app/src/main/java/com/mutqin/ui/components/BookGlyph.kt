package com.mutqin.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.PI
import kotlin.math.sin

/**
 * An open book, drawn on a 24-unit grid.
 *
 * Two callers, one shape: the Quran tab in the glass bar (22 dp, where the book
 * opens on selection) and the reader on *Keep it fresh* (44 dp, where the book is
 * always open and a page turns on a loop). Sharing the path means the tab and the
 * page it leads to are visibly the same object.
 *
 * @param open 0 is a closed book, 1 fully open. Values above 1 are fine; the
 *   leaves simply sit a little wider.
 * @param page 0..1 through one page turn. Invisible at both ends, wide in the
 *   middle, so a looping caller gets a clean sweep.
 * @param unit pixels per grid square; pass `size.minDimension / 24`.
 */
internal fun DrawScope.drawBookGlyph(
    tint: Color,
    open: Float,
    page: Float,
    unit: Float,
) {
    val gap = 0.45f + 0.20f * open
    val top = 6.6f - 0.7f * open
    val bottom = 17.4f + 0.7f * open
    val reach = 3.1f - 0.9f * open

    fun leaf(isLeft: Boolean): Path {
        val outer = if (isLeft) reach else 24f - reach
        val spine = if (isLeft) 12f - gap else 12f + gap
        val mid = (outer + spine) / 2f
        return Path().apply {
            moveTo(spine * unit, (top + 0.5f) * unit)
            cubicTo(
                mid * unit, (top - 0.7f) * unit,
                outer * unit, (top - 0.2f) * unit,
                outer * unit, (top + 1.4f) * unit,
            )
            lineTo(outer * unit, (bottom - 1.4f) * unit)
            cubicTo(
                outer * unit, (bottom + 0.2f) * unit,
                mid * unit, (bottom + 0.7f) * unit,
                spine * unit, (bottom - 0.5f) * unit,
            )
            close()
        }
    }

    drawPath(leaf(true), color = tint)
    drawPath(leaf(false), color = tint)

    // The bound centre. Without it the two leaves read as two shapes.
    drawLine(
        color = tint.copy(alpha = 0.55f),
        start = Offset(12f * unit, (top + 1.2f) * unit),
        end = Offset(12f * unit, (bottom - 1.2f) * unit),
        strokeWidth = 0.7f * unit,
        cap = StrokeCap.Round,
    )

    // The turning page: widest mid-sweep, invisible at both ends.
    val sweep = sin(page * PI.toFloat()).coerceAtLeast(0f)
    val width = sweep * 7.6f
    if (page > 0.001f && page < 0.999f && width > 0.15f) {
        val spine = 12f + gap
        val outer = spine + width
        val mid = (spine + outer) / 2f
        val path = Path().apply {
            moveTo(spine * unit, (top + 1.2f) * unit)
            cubicTo(
                mid * unit, (top + 0.2f) * unit,
                outer * unit, (top + 0.9f) * unit,
                outer * unit, (top + 2.2f) * unit,
            )
            lineTo(outer * unit, (bottom - 2.2f) * unit)
            cubicTo(
                outer * unit, (bottom - 0.9f) * unit,
                mid * unit, (bottom - 0.2f) * unit,
                spine * unit, (bottom - 1.2f) * unit,
            )
            close()
        }
        drawPath(path, color = tint.copy(alpha = 0.45f + 0.25f * (1f - sweep)))
    }
}
