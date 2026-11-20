package com.mutqin.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mutqin.core.ajr.AJR_PER_RECALL
import com.mutqin.core.hifz.freshPass
import com.mutqin.core.quran.bundledSurahs
import com.mutqin.data.StoreHolder
import com.mutqin.ui.components.AppCard
import com.mutqin.ui.components.MemmuMascot
import com.mutqin.ui.components.MemmuMood
import com.mutqin.ui.components.ProgressBar
import com.mutqin.ui.components.drawBookGlyph
import com.mutqin.ui.theme.CorrectGreen
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.OnPrimary
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.PrimarySoft
import com.mutqin.ui.theme.WrongRed

/**
 * **Keep it fresh**: a hide-and-reveal pass over ayat already held.
 *
 * ## Why not a revision lesson
 *
 * Revision already exists as a graded sitting with the mic, and it is the right
 * tool when the learner has time. What was missing was the thirty-second version:
 * open the app, be shown four old ayat with the text covered, say them, look, and
 * find out. That is retrieval practice, and it is the single most effective thing
 * a hafiz can do in a spare moment. The old card navigated to the graded reader,
 * which meant "Keep it fresh" was a promise the screen did not keep.
 *
 * ## The credit rule
 *
 * A pass pays [AJR_PER_RECALL] per ayah, once a day, and does not extend the
 * streak. Those are both deliberate: the ayah is already counted in the lifetime
 * total, and a warm-up must not be able to hold the chain open on a day with no
 * new memorisation. The copy on the screen says so rather than leaving the
 * learner to discover it.
 */
@Composable
fun FreshScreen(
    surahId: Int,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }
    val surah = remember(surahId) {
        bundledSurahs.firstOrNull { it.id == surahId } ?: bundledSurahs.first()
    }

    // Frozen on entry. The pass is over ayat already memorised, and the credits
    // this screen writes must not reshuffle the ayat under the learner's eyes.
    val opening = remember(surah.id) { freshPass(store.ajr.credits, surah) }
    var queue by remember(surah.id) { mutableStateOf(opening) }
    var position by remember(surah.id) { mutableIntStateOf(0) }
    var revealed by remember(surah.id) { mutableStateOf(false) }
    var recalled by remember(surah.id) { mutableIntStateOf(0) }
    var shaky by remember(surah.id) { mutableIntStateOf(0) }
    var earned by remember(surah.id) { mutableIntStateOf(0) }
    var finished by remember(surah.id) { mutableStateOf(opening.isEmpty()) }

    val markers = remember(surah) { ayahInlineContent(surah) }
    val colors = ayahTextColors()

    fun anotherPass() {
        queue = freshPass(store.ajr.credits, surah)
        position = 0
        revealed = false
        recalled = 0
        shaky = 0
        earned = 0
        finished = queue.isEmpty()
    }

    fun advance(hadIt: Boolean) {
        val ayah = queue.getOrNull(position) ?: return
        if (hadIt) {
            recalled++
            earned += store.creditRecall(surah.id, listOf(ayah))
        } else {
            shaky++
            // One second look, not a loop: a pass that keeps requeueing the same
            // ayah stops being a recall and becomes a reading exercise.
            if (queue.count { it == ayah } < 2) queue = queue + ayah
        }
        revealed = false
        if (position + 1 >= queue.size) finished = true else position++
    }

    val total = queue.size
    val ayahNumber = queue.getOrNull(position)
    val verseIdx = ayahNumber?.let { surah.indexOfRealAyah(it) } ?: -1

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = 12.dp,
            bottom = LIST_BOTTOM_PADDING,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Primary,
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "KEEP IT FRESH",
                        style = MaterialTheme.typography.labelSmall,
                        color = Gold,
                    )
                    Text(
                        text = if (finished) {
                            "${surah.name} · pass complete"
                        } else {
                            "${surah.name} · ${position + 1} of $total"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = Primary,
                    )
                }
                if (total > 0) {
                    Text(
                        text = "Ayah $ayahNumber",
                        style = MaterialTheme.typography.labelMedium,
                        color = InkFaint,
                    )
                }
            }
        }

        if (total > 0) {
            item {
                ProgressBar(
                    progress = if (total <= 0) 0f else position.toFloat() / total,
                    progressColor = Gold,
                )
            }
        }

        if (finished) {
            item {
                AppCard(container = PrimarySoft) {
                    Column {
                        Text(
                            text = if (total == 0) "Nothing to revise here yet" else "Pass complete",
                            style = MaterialTheme.typography.headlineSmall,
                            color = Primary,
                        )
                        Text(
                            text = if (total == 0) {
                                "This surah has no ayat to show. Memorise a little of it first, " +
                                    "then come back — the pass is drawn from what you already hold."
                            } else {
                                "You recalled $recalled of $total without help" +
                                    if (shaky > 0) " and asked for $shaky second look." else "."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSoft,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        if (earned > 0) {
                            Text(
                                text = "+${earned * AJR_PER_RECALL} Ajr · recall pays half rate " +
                                    "and does not extend the streak.",
                                style = MaterialTheme.typography.labelMedium,
                                color = Gold,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                        Row(
                            modifier = Modifier.padding(top = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (total > 0) {
                                OutlinedButton(
                                    onClick = ::anotherPass,
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Text("Another pass", color = Primary)
                                }
                            }
                            Button(
                                onClick = onBack,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Primary,
                                    contentColor = OnPrimary,
                                ),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Text("Done")
                            }
                        }
                    }
                }
            }
            return@LazyColumn
        }

        item {
            Text(
                text = "Say the ayah from memory first. The text stays veiled until you ask.",
                style = MaterialTheme.typography.bodyMedium,
                color = InkSoft,
            )
        }

        item {
            MushafPlate(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 210.dp)
                    .clickable { revealed = !revealed },
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CompositionLocalProvider(
                            LocalLayoutDirection provides LayoutDirection.Rtl,
                        ) {
                            AyahText(
                                text = if (revealed) {
                                    buildAyahText(
                                        surah = surah,
                                        verseIdx = verseIdx,
                                        statuses = null,
                                        currentVerseIdx = -1,
                                        breathOn = false,
                                        colors = colors,
                                    )
                                } else {
                                    buildHiddenAyah(
                                        surah = surah,
                                        verseIdx = verseIdx,
                                        visibleFraction = 0f,
                                        colors = colors,
                                    )
                                },
                                inlineContent = markers,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        TextButton(
                            onClick = { revealed = !revealed },
                            modifier = Modifier.padding(top = 4.dp),
                        ) {
                            Icon(
                                Icons.Filled.Visibility,
                                contentDescription = null,
                                tint = InkFaint,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (revealed) "Hide it again" else "Show the ayah",
                                color = InkFaint,
                            )
                        }
                    }
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MemmuMascot(
                    mood = if (revealed) MemmuMood.HAPPY else MemmuMood.THINKING,
                    size = 52.dp,
                    contentDescription = if (revealed) {
                        "MEMMU, pleased"
                    } else {
                        "MEMMU, waiting while you remember"
                    },
                )
                ReadingBook(
                    page = if (revealed) 1f else 0.55f,
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .size(42.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = if (revealed) {
                        "There it is. Compare it with what you said, then be honest with " +
                            "the two buttons."
                    } else {
                        "MEMMU is keeping the page covered. Take your time — the ayah is " +
                            "still there."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSoft,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item {
            if (revealed) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { advance(true) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Primary,
                            contentColor = OnPrimary,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("I had it")
                    }
                    OutlinedButton(
                        onClick = { advance(false) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Not yet", color = WrongRed)
                    }
                }
            } else {
                Button(
                    onClick = { revealed = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Primary,
                        contentColor = OnPrimary,
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp),
                ) {
                    Text("Reveal")
                }
            }
        }

        item {
            Text(
                text = if (revealed && recalled == 0 && shaky == 0) {
                    "Recalling old ayat earns a small Ajr credit. It is not new " +
                        "memorisation, so it does not add to the streak."
                } else {
                    "$recalled had · $shaky not yet · ${earned * AJR_PER_RECALL} Ajr this pass"
                },
                style = MaterialTheme.typography.labelSmall,
                color = InkFaint,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * The book MEMMU is reading, at the foot of the ayah.
 *
 * [page] is a static position, not an animation: the page turns when the learner
 * reveals the ayah, which ties the drawing to the action instead of distracting
 * from it. At 0.55 the book sits open with a leaf half-turned, which is what a
 * book being held open looks like.
 */
@Composable
private fun ReadingBook(page: Float, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "reading-book")
    // A slow breath of alpha so the book does not look pasted on.
    val breath by transition.animateFloat(
        initialValue = 0.75f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2_600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "bookBreath",
    )
    val tint = Gold
    Canvas(modifier) {
        drawBookGlyph(
            tint = tint.copy(alpha = breath),
            open = 1f,
            page = page,
            unit = size.minDimension / 24f,
        )
    }
}
