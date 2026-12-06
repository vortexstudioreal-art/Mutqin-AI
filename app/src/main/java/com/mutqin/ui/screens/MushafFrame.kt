package com.mutqin.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import com.mutqin.ui.theme.Cream
import com.mutqin.ui.theme.CreamDeep

/**
 * The paper a page sits on — and nothing else.
 *
 * The reader used to draw a full Madinah-print frame: an outer rule, a repeating
 * blossom band, corner rosettes and juz' cartouches. At phone size it competed
 * with the fifteen lines it was supposed to surround, and the page stopped
 * looking like a mushaf and started looking like a decorated card. The brief is
 * explicit: no borders, no ornament — the surah's own name is the only design.
 *
 * What remains is the paper. It is still drawn rather than a flat colour, because
 * a very slight vertical gradient is what makes the text read as ink on a page
 * instead of ink on a screen, and it costs one rectangle.
 */
@Composable
internal fun MushafPlate(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val paper = Cream
    val paperEdge = CreamDeep

    Box(modifier = modifier) {
        Canvas(Modifier.fillMaxSize()) {
            drawPaper(paper, paperEdge)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                // Just enough inset that a glyph never touches the screen edge.
                // Was 10dp; the page was throwing away a fifth of its width on
                // margins, which is type the fitter could not use.
                .padding(horizontal = 4.dp, vertical = 3.dp),
            content = content,
        )
    }
}

/** Warm paper, very slightly lit from the top like a bound page. */
private fun DrawScope.drawPaper(paper: androidx.compose.ui.graphics.Color, edge: androidx.compose.ui.graphics.Color) {
    drawRect(
        brush = Brush.verticalGradient(
            0f to paper,
            0.65f to paper,
            1f to edge,
        ),
        size = size,
    )
}
