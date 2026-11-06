package com.itqan.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.itqan.core.learn.DAILY_MINUTE_PRESETS
import com.itqan.core.learn.DEFAULT_DAILY_MINUTES
import com.itqan.core.learn.DEFAULT_MINUTES_PER_AYAH
import com.itqan.core.learn.LearningGoal
import com.itqan.core.learn.LearningProfile
import com.itqan.core.learn.LearningStyle
import com.itqan.core.learn.estimateAyahs
import com.itqan.core.learn.formatDailyMinutes
import com.itqan.ui.theme.Gold
import com.itqan.ui.theme.Ink
import com.itqan.ui.theme.InkFaint
import com.itqan.ui.theme.InkSoft
import com.itqan.ui.theme.OnPrimary
import com.itqan.ui.theme.Primary
import com.itqan.ui.theme.PrimarySoft

/**
 * Three questions, asked once.
 *
 * Shown before Home on first launch because every screen behind it depends on
 * the answers: the goal decides which surah the plan opens on, the pace decides
 * what "today's work" means, and the style decides whether the learner sees one
 * ayah at a time or a whole page.
 *
 * No back button and no skip: the last step is the finish, and the defaults are
 * all pre-selected, so a learner who does not care can tap Continue three times.
 */
@Composable
fun OnboardingScreen(onFinish: (LearningProfile) -> Unit) {
    var step by remember { mutableIntStateOf(0) }
    var goal by remember { mutableStateOf(LearningGoal.SHORT_SURAHS) }
    var dailyMinutes by remember { mutableIntStateOf(DEFAULT_DAILY_MINUTES) }
    var style by remember { mutableStateOf(LearningStyle.DEEP_FOCUS) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(48.dp))

        Text(
            text = "ITQAN AI",
            style = MaterialTheme.typography.displaySmall,
            color = Primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = "LET US SET YOUR PATH",
            style = MaterialTheme.typography.labelSmall,
            color = Gold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        )

        // Three dots rather than "1 of 3": the count is less useful than seeing
        // how much is left at a glance.
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            repeat(3) { index ->
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .size(width = if (index == step) 22.dp else 8.dp, height = 8.dp)
                        .clip(CircleShape)
                        .background(if (index <= step) Primary else PrimarySoft),
                )
            }
        }

        AnimatedContent(
            targetState = step,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "onboardingStep",
            modifier = Modifier.weight(1f),
        ) { current ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (current) {
                    0 -> {
                        StepHeading(
                            "What is your goal?",
                            "This decides where your plan starts.",
                        )
                        LearningGoal.entries.forEach { option ->
                            ChoiceRow(
                                title = option.label,
                                detail = option.detail,
                                selected = goal == option,
                                onClick = { goal = option },
                            )
                        }
                    }

                    1 -> {
                        StepHeading(
                            "How much time can you give each day?",
                            "Little and constant beats a burst that stops. You can change this later.",
                        )
                        DurationPresets(
                            selectedMinutes = dailyMinutes,
                            onSelect = { dailyMinutes = it },
                        )
                        EstimateCard(minutes = dailyMinutes)
                    }

                    else -> {
                        StepHeading(
                            "Which learning style?",
                            "You can change this later in More → Quran Settings.",
                        )
                        LearningStyle.entries.forEach { option ->
                            ChoiceRow(
                                title = "${option.label}  (${option.shortLabel})",
                                detail = option.detail,
                                selected = style == option,
                                onClick = { style = option },
                            )
                        }
                    }
                }
            }
        }

        Button(
            onClick = {
                if (step < 2) {
                    step++
                } else {
                    onFinish(LearningProfile(goal = goal, dailyMinutes = dailyMinutes, style = style))
                }
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = Primary,
                contentColor = OnPrimary,
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(bottom = 0.dp)
                .padding(vertical = 0.dp),
        ) {
            Text(if (step < 2) "Continue" else "Begin", fontWeight = FontWeight.SemiBold)
        }

        Spacer(Modifier.height(32.dp))
    }
}

/**
 * Nine durations from ten minutes to three hours.
 *
 * A grid of real answers rather than a slider: a slider on a phone is hard to
 * land on a round number, and the exact value matters less than the estimate it
 * produces directly below.
 */
@Composable
private fun DurationPresets(
    selectedMinutes: Int,
    onSelect: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DAILY_MINUTE_PRESETS.chunked(3).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEach { minutes ->
                    val selected = minutes == selectedMinutes
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) Primary else MaterialTheme.colorScheme.surface)
                            .clickable { onSelect(minutes) }
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = compactDuration(minutes),
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) OnPrimary else Ink,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
    }
}

/** What the chosen time actually buys, before the learner has logged a lesson. */
@Composable
private fun EstimateCard(minutes: Int) {
    val ayat = estimateAyahs(minutes, DEFAULT_MINUTES_PER_AYAH)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(PrimarySoft)
            .padding(16.dp),
    ) {
        Text(
            text = "About $ayat ayat a day",
            style = MaterialTheme.typography.titleMedium,
            color = Primary,
        )
        Text(
            text = "${formatDailyMinutes(minutes)} at roughly three minutes an ayah. " +
                "Full Flow groups them for you; Deep Focus always works one ayah at a time. " +
                "The estimate updates itself as you finish lessons.",
            style = MaterialTheme.typography.bodyMedium,
            color = InkSoft,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** `90` -> `"1h 30"`, `120` -> `"2h"`. Short enough for three columns. */
private fun compactDuration(minutes: Int): String {
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        hours == 0 -> "${rest}m"
        rest == 0 -> "${hours}h"
        else -> "${hours}h ${rest}"
    }
}

@Composable
private fun StepHeading(title: String, subtitle: String) {
    Column(Modifier.padding(bottom = 8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = Ink,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = InkSoft,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun ChoiceRow(
    title: String,
    detail: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) PrimarySoft else MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (selected) Primary else Color.Transparent)
                .then(
                    if (selected) Modifier else Modifier.background(InkFaint.copy(alpha = 0.18f)),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = OnPrimary,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (selected) Primary else Ink,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodyMedium,
                color = InkSoft,
            )
        }
    }
}
