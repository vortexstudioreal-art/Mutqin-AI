package com.mutqin.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.mutqin.ui.theme.Cream
import com.mutqin.ui.theme.CreamDeep
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.GoldDeep
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The printed plate a page sits on.
 *
 * Modelled on the Madinah mushaf of 1405 AH, which is the page most huffaz
 * actually memorise from: black script on pale paper, all the colour carried by
 * a **floral frame** rather than by the text. Three things make that frame read
 * as a print instead of as a card:
 *
 * 1. a repeating blossom band, not a hairline;
 * 2. a square corner block with a larger rosette, which breaks the band the way
 *    a printed corner ornament does;
 * 3. side cartouches at the vertical midpoint, where the print marks a juz' or
 *    hizb division.
 *
 * Everything here is drawn, not bundled. A full-page scan set would add over
 * 100 MB; these rules are a handful of rectangles and a few dozen petals, and
 * they stay crisp at any density.
 *
 * The palette is read in the composable and passed into the draw functions:
 * `Cream` and `Gold` are `@Composable` getters backed by the theme, so they
 * cannot be touched from a plain `DrawScope` extension.
 */
@Composable
internal fun MushafPlate(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val paper = Cream
    val paperEdge = CreamDeep
    val gold = Gold
    val deep = GoldDeep

    Box(modifier = modifier) {
        Canvas(Modifier.fillMaxSize()) {
            drawPaper(paper, paperEdge)
            drawFrame(paper, gold, deep)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                // Inset past the innermost rule so no glyph touches the frame.
                .padding(horizontal = 16.dp, vertical = 15.dp),
            content = content,
        )
    }
}

/** Warm paper, very slightly lit from the top like a bound page. */
private fun DrawScope.drawPaper(paper: Color, edge: Color) {
    drawRect(
        brush = Brush.verticalGradient(
            0f to paper,
            0.65f to paper,
            1f to edge,
        ),
        size = size,
    )
}

/**
 * The frame, in four passes: outer rule, floral band, inner rules, ornaments.
 *
 * The band is 7 dp thick. Thinner and the blossoms collapse into noise at phone
 * density; thicker and the frame starts to eat the fifteen lines it is supposed
 * to surround.
 */
private fun DrawScope.drawFrame(paper: Color, gold: Color, deep: Color) {
    val outer = 3.dp.toPx()
    val bandStart = 4.dp.toPx()
    val bandThickness = 7.dp.toPx()
    val bandEnd = bandStart + bandThickness
    val innerRule = bandEnd + 1.dp.toPx()
    val hairline = innerRule + 2.dp.toPx()

    // Outer rule: the line the page is trimmed to.
    rule(outer, deep.copy(alpha = 0.85f), 1.2.dp.toPx())

    floralBand(bandStart, bandThickness, gold, deep)

    // Inner rules close the band against the text block. The first is the
    // strong one, the second a hairline so the frame fades rather than stops.
    rule(innerRule, deep.copy(alpha = 0.75f), 0.9.dp.toPx())
    rule(hairline, gold.copy(alpha = 0.40f), 0.6.dp.toPx())

    cornerBlocks(paper, bandStart, bandThickness, gold, deep)
    sideCartouches(bandStart, bandThickness, gold, deep)
}

/** One square rule at [inset] from every edge. */
private fun DrawScope.rule(inset: Float, color: Color, width: Float) {
    drawRect(
        color = color,
        topLeft = Offset(inset, inset),
        size = Size(size.width - inset * 2, size.height - inset * 2),
        style = Stroke(width = width),
    )
}

/**
 * The repeating blossom band.
 *
 * A gold wash carries the colour, two deep rules bound it, and a small six-petal
 * blossom repeats along its centre line. The pitch is 17 dp: close enough to read
 * as a continuous pattern, far enough that the petals do not merge into a smear.
 */
private fun DrawScope.floralBand(
    start: Float,
    thickness: Float,
    gold: Color,
    deep: Color,
) {
    val w = size.width
    val h = size.height
    val end = start + thickness
    val mid = start + thickness / 2f
    val wash = gold.copy(alpha = 0.13f)

    // Ground: four runs, meeting under the corner blocks.
    drawRect(wash, Offset(start, start), Size(w - start * 2, thickness))
    drawRect(wash, Offset(start, h - end), Size(w - start * 2, thickness))
    drawRect(wash, Offset(start, start), Size(thickness, h - start * 2))
    drawRect(wash, Offset(w - end, start), Size(thickness, h - start * 2))

    // The two rules that bound the band.
    rule(start, deep.copy(alpha = 0.55f), 0.7.dp.toPx())
    rule(end, deep.copy(alpha = 0.55f), 0.7.dp.toPx())

    val pitch = 17.dp.toPx()
    val petal = 2.1.dp.toPx()

    // Horizontal runs, skipping the corner blocks at each end.
    var x = start + thickness + pitch / 2f
    while (x < w - end - thickness) {
        blossom(Offset(x, mid), petal, gold, deep)
        blossom(Offset(x, h - mid), petal, gold, deep)
        x += pitch
    }

    // Vertical runs, same skip.
    var y = start + thickness + pitch / 2f
    while (y < h - end - thickness) {
        blossom(Offset(mid, y), petal, gold, deep)
        blossom(Offset(w - mid, y), petal, gold, deep)
        y += pitch
    }
}

/**
 * A square cartouche at each corner with a larger rosette inside.
 *
 * This is the piece that makes the frame look printed: the band stops, a block
 * takes over, and the block is what the eye lands on. Sized from the band so it
 * stays proportional.
 */
private fun DrawScope.cornerBlocks(
    paper: Color,
    bandStart: Float,
    bandThickness: Float,
    gold: Color,
    deep: Color,
) {
    val half = bandThickness * 1.15f
    val centreInset = bandStart + bandThickness / 2f
    val corners = listOf(
        Offset(centreInset, centreInset),
        Offset(size.width - centreInset, centreInset),
        Offset(centreInset, size.height - centreInset),
        Offset(size.width - centreInset, size.height - centreInset),
    )

    corners.forEach { centre ->
        // Paper ground so the band's wash does not show through the block.
        drawRect(
            color = paper,
            topLeft = Offset(centre.x - half, centre.y - half),
            size = Size(half * 2, half * 2),
        )
        drawRect(
            color = gold.copy(alpha = 0.20f),
            topLeft = Offset(centre.x - half, centre.y - half),
            size = Size(half * 2, half * 2),
        )
        drawRect(
            color = deep.copy(alpha = 0.70f),
            topLeft = Offset(centre.x - half, centre.y - half),
            size = Size(half * 2, half * 2),
            style = Stroke(width = 0.8.dp.toPx()),
        )
        drawRect(
            color = gold.copy(alpha = 0.45f),
            topLeft = Offset(centre.x - half * 0.78f, centre.y - half * 0.78f),
            size = Size(half * 1.56f, half * 1.56f),
            style = Stroke(width = 0.5.dp.toPx()),
        )
        rosette(centre, half * 0.62f, gold, deep)
    }
}

/**
 * The juz'/hizb cartouches at the vertical midpoint of each side.
 *
 * A pointed arch, the shape the print uses for a margin medallion, with a small
 * blossom inside. Kept to two so they read as markers, not as decoration.
 */
private fun DrawScope.sideCartouches(
    bandStart: Float,
    bandThickness: Float,
    gold: Color,
    deep: Color,
) {
    val width = bandThickness * 1.6f
    val height = bandThickness * 2.6f
    val midY = size.height / 2f
    val leftX = bandStart + bandThickness / 2f
    val rightX = size.width - leftX

    listOf(leftX, rightX).forEach { x ->
        val arch = Path().apply {
            moveTo(x, midY - height / 2f)
            lineTo(x + width / 2f, midY - height / 2f + width * 0.45f)
            lineTo(x + width / 2f, midY + height / 2f - width * 0.45f)
            lineTo(x, midY + height / 2f)
            lineTo(x - width / 2f, midY + height / 2f - width * 0.45f)
            lineTo(x - width / 2f, midY - height / 2f + width * 0.45f)
            close()
        }
        drawPath(arch, color = gold.copy(alpha = 0.16f))
        drawPath(arch, color = deep.copy(alpha = 0.65f), style = Stroke(width = 0.7.dp.toPx()))
        blossom(Offset(x, midY), bandThickness * 0.30f, gold, deep)
    }
}

/**
 * Six petals and a centre.
 *
 * Drawn as filled circles rather than a path: at this size a petal is two or
 * three pixels, and a stroked path would alias into a grey smudge.
 */
private fun DrawScope.blossom(centre: Offset, radius: Float, gold: Color, deep: Color) {
    for (i in 0 until 6) {
        val angle = i * PI / 3.0
        val at = Offset(
            centre.x + cos(angle).toFloat() * radius * 0.72f,
            centre.y + sin(angle).toFloat() * radius * 0.72f,
        )
        drawCircle(color = gold.copy(alpha = 0.60f), radius = radius * 0.58f, center = at)
    }
    drawCircle(color = deep.copy(alpha = 0.60f), radius = radius * 0.26f, center = centre)
}

/** Eight petals and a centre: the corner ornament. */
private fun DrawScope.rosette(centre: Offset, radius: Float, gold: Color, deep: Color) {
    val petal = radius * 0.32f
    for (i in 0 until 8) {
        val angle = i * PI / 4.0
        val at = Offset(
            centre.x + cos(angle).toFloat() * radius * 0.55f,
            centre.y + sin(angle).toFloat() * radius * 0.55f,
        )
        drawCircle(color = gold.copy(alpha = 0.55f), radius = petal, center = at)
        drawCircle(
            color = deep.copy(alpha = 0.40f),
            radius = petal,
            center = at,
            style = Stroke(width = 0.5.dp.toPx()),
        )
    }
    drawCircle(color = deep.copy(alpha = 0.70f), radius = radius * 0.17f, center = centre)
    // A thin ring ties the petals together so the ornament reads as one mark.
    drawCircle(
        color = deep.copy(alpha = 0.35f),
        radius = radius * 0.86f,
        center = centre,
        style = Stroke(width = 0.5.dp.toPx()),
    )
}
