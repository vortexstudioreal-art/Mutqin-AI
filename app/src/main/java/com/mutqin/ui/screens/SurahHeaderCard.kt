package com.mutqin.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mutqin.core.quran.Surah
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.GoldDeep
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.QuranFont
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * A surah's opening: its name inside the printed plate, then the Basmala.
 *
 * The mushaf prints a surah heading as a ruled cartouche with the name in the
 * middle and, below it, the Basmala before the first ayah. Both the reader and
 * the Halaqa recite page use this one composable, so the two cannot disagree
 * about what a surah opening looks like.
 *
 * The Basmala is part of the heading, not a separate list item. Rendering it
 * separately is what made it read as "ayah zero" — a numbered entry that the
 * grader knows is not a verse. [BismillahHeader] still decides whether this
 * surah has one at all (Al-Fatiha's is ayah 1, At-Tawbah has none).
 */
@Composable
internal fun SurahHeaderCard(surah: Surah, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SurahNamePlate(surah = surah)
        Text(
            text = "${surah.name} · ${surah.revelation.label} · ${surah.ayahCount} ayahs",
            style = MaterialTheme.typography.labelSmall,
            color = InkFaint,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 2.dp),
        )
        BismillahHeader(surah)
    }
}

/**
 * «سُورَةُ …» inside a ruled, rosetted cartouche.
 *
 * Drawn rather than an image so it is correct at any size, in both themes, and
 * on the printed page where the type is fitted to the line rather than fixed.
 * The rule is doubled — a brass outer line and a deeper inner one — because a
 * single stroke reads as a UI border, while two read as engraving.
 */
@Composable
internal fun SurahNamePlate(
    surah: Surah,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 27.sp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 22.dp, vertical = 7.dp),
) {
    val outer = Gold
    val inner = GoldDeep
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val inset = size.height * 0.06f
            val outerStroke = size.height * 0.02f
            val innerStroke = outerStroke * 0.55f
            val radius = CornerRadius(size.height * 0.22f, size.height * 0.22f)

            drawRoundRect(
                color = outer,
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2f, size.height - inset * 2f),
                cornerRadius = radius,
                style = Stroke(width = outerStroke),
            )
            val gap = inset + outerStroke * 1.8f
            drawRoundRect(
                color = inner,
                topLeft = Offset(gap, gap),
                size = Size(size.width - gap * 2f, size.height - gap * 2f),
                cornerRadius = CornerRadius(radius.x * 0.8f, radius.y * 0.8f),
                style = Stroke(width = innerStroke),
            )

            // Corner rosettes: six petals each, the print's way of finishing a rule.
            val petalR = size.height * 0.055f
            val orbit = petalR * 1.55f
            listOf(
                Offset(inset * 1.6f, inset * 1.6f),
                Offset(size.width - inset * 1.6f, inset * 1.6f),
                Offset(inset * 1.6f, size.height - inset * 1.6f),
                Offset(size.width - inset * 1.6f, size.height - inset * 1.6f),
            ).forEach { centre ->
                for (i in 0 until 6) {
                    val a = (i * 60f) * (PI / 180f).toFloat()
                    drawCircle(
                        color = outer,
                        radius = petalR,
                        center = Offset(centre.x + cos(a) * orbit, centre.y + sin(a) * orbit),
                    )
                }
                drawCircle(color = inner, radius = petalR * 0.75f, center = centre)
            }

            // Edge lozenges, left and right: the two ends of the rule.
            val lozenge = size.height * 0.05f
            listOf(
                Offset(inset * 1.4f, size.height / 2f),
                Offset(size.width - inset * 1.4f, size.height / 2f),
            ).forEach { centre ->
                rotate(45f, pivot = centre) {
                    drawRect(
                        color = inner,
                        topLeft = Offset(centre.x - lozenge, centre.y - lozenge),
                        size = Size(lozenge * 2f, lozenge * 2f),
                    )
                }
            }
        }
        Text(
            text = "سُورَةُ ${surah.nameArabic}",
            style = QuranTextStyleForPlate(fontSize),
            color = Primary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.padding(contentPadding),
        )
    }
}

/** The plate's own text style: the Quranic face, with the caller's size. */
@Composable
private fun QuranTextStyleForPlate(fontSize: TextUnit) = androidx.compose.ui.text.TextStyle(
    fontFamily = QuranFont,
    fontSize = fontSize,
    lineHeight = (fontSize.value * 1.9f).sp,
    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
)
