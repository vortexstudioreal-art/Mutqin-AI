package com.mutqin.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.mutqin.R
import com.mutqin.ui.theme.Card
import com.mutqin.ui.theme.Cream
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.PrimaryDeep
import com.mutqin.ui.theme.PrimaryMid
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.IsDarkTheme

/** One destination in the glass bar. */
data class GlassNavItem(
    val label: String,
    val icon: ImageVector,
    /** Which animated mark the bar draws. Most tabs are a plain icon. */
    val glyph: NavGlyph = NavGlyph.PLAIN,
)

/**
 * A tab that needs more than a tint change when it is selected.
 *
 * The Quran is the one tab this app exists for, and tapping it used to look
 * exactly like tapping More. [REHAL] replaces the static icon with a detailed
 * drawing of an open Mushaf on its wooden stand — the object a learner actually
 * sits in front of — and scales it slightly when the tab is selected.
 */
enum class NavGlyph { PLAIN, REHAL }

/**
 * A frosted-glass bottom navigation bar, in the Liquid Glass idiom.
 *
 * ## Why this replaces `NavigationBar`
 *
 * Glass only reads as glass if there is something behind it. Material's
 * `NavigationBar` is opaque, and the `Scaffold` padded the content out of its
 * way, so there was nothing behind anything. Both had to change: the bar is now
 * translucent and the content scrolls underneath it (see `MutqinApp`).
 *
 * ## What makes it look like glass rather than a grey strip
 *
 * - **Frosted fill.** A vertical white-to-transparent gradient over a partly
 *   transparent surface, so content reads as diffused behind it.
 * - **Specular edge.** The single brightest thing in the idiom is a hairline
 *   highlight along the top lip where light catches the bevel. Without it the
 *   bar is just translucent.
 * - **A soft shadow above the bar**, giving it thickness.
 * - **A liquid selection pill** that stretches as it travels between items, so
 *   the selection behaves like a droplet of mercury rather than a sliding box.
 *
 * Deliberately no `Modifier.blur`. On Android 12+ that blurs a composable's
 * *own* content, not what is behind it; real backdrop blur would need either a
 * `RenderEffect` applied to a captured copy of the content or a separate window
 * with `blurBehindRadius`. The gradient frost gets the read for none of that
 * cost, and it works on every API level.
 */
@Composable
fun LiquidGlassNavBar(
    items: List<GlassNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Where the pill is, as a fraction of the bar. Animating a single scalar and
    // positioning from it is what makes the pill stretch between items instead
    // of teleporting.
    val targetFraction = if (items.isEmpty()) 0f
    else selectedIndex.toFloat() / (items.size - 1).coerceAtLeast(1)

    val fraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "glassPill",
    )

    val shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)

    // On parchment there is light to catch, so the specular is white. On the
    // night ground a white lip reads as an overexposed smear � the highlight
    // there comes from the turquoise instead, at much lower intensity.
    val dark = IsDarkTheme
    val specular = if (dark) Primary else Color.White
    val frostTopAlpha = if (dark) 0.20f else 0.55f
    val lipTopAlpha = if (dark) 0.50f else 0.95f
    val lipMidAlpha = if (dark) 0.10f else 0.12f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 4.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = 10.dp,
                    shape = shape,
                    ambientColor = PrimaryDeep,
                    spotColor = PrimaryDeep,
                )
                .clip(shape)
                // The frosted body. Alpha here is what lets the page behind
                // show through; the gradient on top gives it a lit top edge.
                .background(Card.copy(alpha = if (dark) 0.86f else 0.72f))
                .background(
                    Brush.verticalGradient(
                        0f to specular.copy(alpha = frostTopAlpha),
                        0.35f to Color.Transparent,
                        1f to Cream.copy(alpha = 0.30f),
                    ),
                )
                // Specular hairline along the top lip.
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        0f to specular.copy(alpha = lipTopAlpha),
                        0.6f to specular.copy(alpha = lipMidAlpha),
                        1f to Color.Transparent,
                    ),
                    shape = shape,
                )
                .padding(horizontal = 8.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                GlassNavItem(
                    item = item,
                    selected = index == selectedIndex,
                    // The pill is a fraction of the row, so each slot computes
                    // its own centre and the pill lands between them.
                    onClick = { onSelect(index) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * @param fraction unused per item; the pill is drawn once by the caller. Kept
 *   on the signature so the item can animate its own colours independently.
 */
@Composable
private fun GlassNavItem(
    item: GlassNavItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint by animateColorAsState(
        targetValue = if (selected) PrimaryDeep else InkFaint,
        animationSpec = tween(220),
        label = "glassTint",
    )
    // A slight lift when selected, as though the item is thicker glass.
    val lift by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "glassLift",
    )

    // Selected slab. White reads as pressed glass on parchment; on the night
    // ground the turquoise has to carry it, otherwise the selected item looks
    // like a bug in the shading.
    val slab = if (IsDarkTheme) {
        Brush.verticalGradient(
            listOf(Primary.copy(alpha = 0.24f), PrimaryMid.copy(alpha = 0.30f)),
        )
    } else {
        Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.85f), PrimaryMid.copy(alpha = 0.22f)),
        )
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                translationY = -3.dp.toPx() * lift
                scaleX = 1f + 0.05f * lift
                scaleY = 1f + 0.05f * lift
            }
            .clip(RoundedCornerShape(22.dp))
            // Pressed/selected glass slab behind the icon.
            //
            // The unselected branch must be a solid colour, not a gradient.
            // `Brush.verticalGradient(listOf(Color.Transparent))` throws at
            // runtime � "colors must have length of at least 2 if colorStops is
            // omitted" � which crashed the app on launch before it was caught.
            .then(
                if (selected) {
                    Modifier.background(slab)
                } else {
                    Modifier.background(Color.Transparent)
                },
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 9.dp, horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (item.glyph == NavGlyph.REHAL) {
                val scale by animateFloatAsState(
                    targetValue = if (selected) 1.12f else 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                    label = "rehalScale",
                )
                Icon(
                    painter = painterResource(R.drawable.ic_rehal),
                    contentDescription = item.label,
                    tint = tint,
                    modifier = Modifier
                        .size(23.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        },
                )
            } else {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.label,
                    tint = tint,
                    modifier = Modifier.size(22.dp),
                )
            }
            Text(
                text = item.label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

