package com.mutqin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mutqin.core.memmu.Memmu
import com.mutqin.core.memmu.MemmuPassage
import com.mutqin.core.memmu.MemmuReply
import com.mutqin.ui.components.AppCard
import com.mutqin.ui.components.AppChip
import com.mutqin.ui.components.MemmuMascot
import com.mutqin.ui.components.memmuMoodForStreak
import com.mutqin.ui.theme.Cream
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.GoldDeep
import com.mutqin.ui.theme.GoldWash
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.OnPrimary
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.PrimarySoft

/** One turn in the conversation. Passages only ever come from the bundled text. */
private data class MemmuTurn(
    val fromUser: Boolean,
    val text: String,
    val passages: List<MemmuPassage> = emptyList(),
    /** How to read the answer, generated from its shape, never from outside it. */
    val explanation: String = "",
    /** Other themes the app holds that are close to the question. */
    val related: List<String> = emptyList(),
)

/**
 * Starter questions, chosen to be the phrasings people actually type.
 *
 * One is a feeling rather than a topic, one is a plea ("A dua for anxiety"),
 * and one is a bare reference ("2:255"). If a chip ever falls back, the engine
 * needs work rather than the chip.
 */
private val starterQuestions = listOf(
    "I am going through a hard time",
    "How do I become patient?",
    "A dua for anxiety",
    "What does the Qur'an say about gratitude?",
    "I keep sinning and feel hopeless",
    "2:255",
)

/**
 * Memmu chat.
 *
 * No network and no model: every answer on this screen is a passage from the
 * Qur'an or hadith data already in the app, shown with the reference it came
 * from. That is the whole design constraint — the assistant is allowed to be
 * unhelpful about something it does not hold, and is never allowed to sound
 * confident about something it made up.
 */
@Composable
fun MemmuChatScreen(
    onBack: () -> Unit,
    /** Surah and ayah, so "read in the Qur'an" lands on the verse, not the top. */
    onOpenSurah: (Int, Int) -> Unit = { _, _ -> },
) {
    val turns = remember {
        mutableStateListOf(
            MemmuTurn(
                fromUser = false,
                text = "Assalamu alaykum. Ask me about what you are memorising, or " +
                    "name a verse such as 2:255. I answer from the Qur'an and hadith " +
                    "in this app and show you the reference.",
            ),
        )
    }
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    fun send(question: String) {
        val trimmed = question.trim()
        if (trimmed.isEmpty()) return
        turns.add(MemmuTurn(fromUser = true, text = trimmed))
        val reply: MemmuReply = Memmu.answer(trimmed)
        turns.add(
            MemmuTurn(
                fromUser = false,
                text = reply.text,
                passages = reply.passages,
                explanation = reply.explanation,
                related = reply.related,
            ),
        )
        input = ""
    }

    // The newest answer is the point of the screen; without this a long reply
    // lands below the fold and looks like nothing happened.
    LaunchedEffect(turns.size) {
        if (turns.isNotEmpty()) listState.animateScrollToItem(turns.size - 1)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Cream),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 6.dp, end = 16.dp, top = 6.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Ink,
                )
            }
            MemmuMascot(
                mood = memmuMoodForStreak(3),
                size = 40.dp,
                contentDescription = "MEMMU",
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Memmu",
                    style = MaterialTheme.typography.titleMedium,
                    color = Ink,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Answers offline · every answer carries its reference",
                    style = MaterialTheme.typography.labelSmall,
                    color = Gold,
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(turns.size) { index ->
                val turn = turns[index]
                if (turn.fromUser) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Text(
                            text = turn.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = OnPrimary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp))
                                .background(Primary)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                } else {
                    Column(Modifier.fillMaxWidth()) {
                        AppCard(container = PrimarySoft) {
                            Column {
                                Text(
                                    text = "MEMMU · FROM THIS APP ONLY",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GoldDeep,
                                )
                                Text(
                                    text = turn.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Ink,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                        }
                        if (turn.explanation.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            ExplanationCard(turn.explanation)
                        }
                        turn.passages.forEach { passage ->
                            Spacer(Modifier.height(8.dp))
                            PassageCard(passage = passage, onOpenSurah = onOpenSurah)
                        }
                        if (turn.related.isNotEmpty()) {
                            RelatedThemes(
                                themes = turn.related,
                                onPick = { send("What does the app hold on $it?") },
                            )
                        }
                        if (turn.passages.isNotEmpty()) {
                            Text(
                                text = "Quoted, not paraphrased. Check each reference " +
                                    "before you rely on it.",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkFaint,
                                modifier = Modifier.padding(top = 6.dp, start = 2.dp),
                            )
                        }
                    }
                }
            }
        }

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(starterQuestions.size) { index ->
                AppChip(
                    label = starterQuestions[index],
                    selected = false,
                    onClick = { send(starterQuestions[index]) },
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it.take(240) },
                placeholder = { Text("Ask Memmu…", color = InkFaint) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = { send(input) },
                enabled = input.isNotBlank(),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send",
                    tint = if (input.isNotBlank()) Primary else InkFaint,
                )
            }
        }
    }
}

/**
 * The "how to read this" paragraph.
 *
 * Deliberately a different surface from the answer itself: it is Memmu talking
 * about the texts, so it should not look like another quotation. A brass edge
 * marks it as guidance without borrowing the gold of the Arabic.
 */
@Composable
private fun ExplanationCard(explanation: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(GoldWash.copy(alpha = 0.6f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height(36.dp)
                .clip(RoundedCornerShape(50))
                .background(Gold),
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                text = "HOW TO READ THIS",
                style = MaterialTheme.typography.labelSmall,
                color = GoldDeep,
            )
            Text(
                text = explanation,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 19.sp),
                color = InkSoft,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/**
 * Themes near the question that the app can actually answer, as taps.
 *
 * A scrolling row, not a fixed `Row`: three long theme names overflowed the
 * width and pushed the last chip off-screen. The chips are the only horizontal
 * scroller here, so it reads as a strip of suggestions rather than a wall.
 */
@Composable
private fun RelatedThemes(themes: List<String>, onPick: (String) -> Unit) {
    Column(Modifier.padding(top = 10.dp)) {
        Text(
            text = "ALSO IN THE APP",
            style = MaterialTheme.typography.labelSmall,
            color = GoldDeep,
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(themes.size) { index ->
                AppChip(
                    label = themes[index],
                    selected = false,
                    onClick = { onPick(themes[index]) },
                )
            }
        }
    }
}

/** One quoted passage: Arabic when the app has it, then the meaning and source. */
@Composable
private fun PassageCard(passage: MemmuPassage, onOpenSurah: (Int, Int) -> Unit) {
    AppCard {
        Column {
            Text(
                text = passage.topic,
                style = MaterialTheme.typography.labelSmall,
                color = Gold,
                fontWeight = FontWeight.SemiBold,
            )
            passage.arabic?.let { arabic ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                ) {
                    Text(
                        text = arabic,
                        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 24.sp),
                        color = Primary,
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    text = "Meaning",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkFaint,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Text(
                text = passage.body,
                style = MaterialTheme.typography.bodyMedium,
                color = Ink,
                modifier = Modifier.padding(top = if (passage.arabic == null) 8.dp else 2.dp),
            )
            Text(
                text = passage.reference,
                style = MaterialTheme.typography.labelSmall,
                color = InkSoft,
                modifier = Modifier.padding(top = 6.dp),
            )
            if (passage.surahId > 0) {
                TextButton(
                    onClick = { onOpenSurah(passage.surahId, passage.ayah) },
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.MenuBook,
                        contentDescription = null,
                        tint = Primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Read in the Qur'an", color = Primary)
                }
            }
        }
    }
}
