package com.mutqin.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mutqin.core.goal.GoalRange
import com.mutqin.core.goal.GoalSchedule
import com.mutqin.core.goal.GoalScope
import com.mutqin.core.goal.GoalType
import com.mutqin.core.goal.PaceUnit
import com.mutqin.core.goal.QuranGoal
import com.mutqin.core.quran.QuranPages
import com.mutqin.core.quran.bundledSurahs
import com.mutqin.core.salah.formatClock
import com.mutqin.ui.components.AppChip
import com.mutqin.ui.theme.CardAlt
import com.mutqin.ui.theme.Cream
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.OnPrimary
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.PrimarySoft
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * The six-step New Goal flow.
 *
 * Six steps sounds heavy for a form, but each one is a single decision and the
 * alternative — one long scroll with eleven fields — makes the learner parse
 * the whole model before they can create a goal. The steps are the order a
 * person actually decides in: what, where, how much, when, whether to be
 * reminded, and only then the optional refinements.
 *
 * The dialog never invents a range: [GoalRange.validationError] is the same
 * rule the domain uses, so a goal that cannot be built cannot be created here
 * either.
 */
@Composable
internal fun QuranGoalDialog(
    onDismiss: () -> Unit,
    onCreate: (QuranGoal) -> Unit,
) {
    val context = LocalContext.current
    var step by rememberSaveable { mutableStateOf(GoalStep.TYPE) }
    var type by rememberSaveable { mutableStateOf(GoalType.RECITE) }
    var scope by rememberSaveable { mutableStateOf(GoalScope.SURAH) }
    var surahId by rememberSaveable { mutableIntStateOf(112) }
    var juz by rememberSaveable { mutableIntStateOf(30) }
    var from by rememberSaveable { mutableStateOf("1") }
    var to by rememberSaveable { mutableStateOf("4") }
    var startDate by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var targetDate by rememberSaveable { mutableStateOf<String?>(null) }
    var schedule by rememberSaveable { mutableStateOf(GoalSchedule.ONE_OFF) }
    var reminder by rememberSaveable { mutableStateOf(false) }
    var reminderMinute by rememberSaveable { mutableIntStateOf(20 * 60) }
    var pace by rememberSaveable { mutableStateOf("") }
    var paceUnit by rememberSaveable { mutableStateOf(PaceUnit.AYAH) }

    val surah = bundledSurahs.firstOrNull { it.id == surahId } ?: bundledSurahs.first()
    val juzPages = QuranPages.pagesOfJuz(juz)
    val range = GoalRange(
        scope = scope,
        surahId = surahId,
        juz = juz,
        from = from.toIntOrNull() ?: 0,
        to = to.toIntOrNull() ?: 0,
    )
    val rangeError = range.validationError()
    val startDay = runCatching { LocalDate.parse(startDate) }.getOrNull()
    val targetDay = targetDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val scheduleError = when {
        startDay == null -> "Choose a start date."
        schedule == GoalSchedule.ONE_OFF && targetDay != null && targetDay.isBefore(startDay) ->
            "The target date cannot be before the start date."
        else -> null
    }

    fun setScope(next: GoalScope) {
        scope = next
        if (next == GoalScope.SURAH) {
            from = "1"
            to = "${surah.ayahCount}"
        } else {
            from = "${juzPages.first}"
            to = "${juzPages.last}"
        }
    }

    fun chooseSurah(id: Int) {
        val picked = bundledSurahs.firstOrNull { it.id == id } ?: return
        surahId = picked.id
        from = "1"
        to = "${picked.ayahCount}"
    }

    fun chooseJuz(number: Int) {
        juz = number
        val pages = QuranPages.pagesOfJuz(number)
        from = "${pages.first}"
        to = "${pages.last}"
    }

    fun pickDate(initial: String, onPicked: (String) -> Unit) {
        val date = runCatching { LocalDate.parse(initial) }.getOrElse { LocalDate.now() }
        DatePickerDialog(
            context,
            { _, year, month, day ->
                onPicked(LocalDate.of(year, month + 1, day).toString())
            },
            date.year,
            date.monthValue - 1,
            date.dayOfMonth,
        ).show()
    }

    fun canAdvance(): Boolean = when (step) {
        GoalStep.TYPE, GoalStep.SCOPE -> true
        GoalStep.RANGE -> rangeError == null
        GoalStep.SCHEDULE -> scheduleError == null
        GoalStep.REMINDER, GoalStep.EXTRAS -> true
    }

    fun buildGoal(): QuranGoal = QuranGoal(
        id = UUID.randomUUID().toString(),
        type = type,
        range = GoalRange(
            scope = scope,
            surahId = surahId,
            juz = juz,
            from = from.toIntOrNull() ?: 1,
            to = to.toIntOrNull() ?: 1,
        ),
        startDate = startDate,
        targetDate = if (schedule == GoalSchedule.ONE_OFF) targetDate else null,
        schedule = schedule,
        reminderEnabled = reminder,
        reminderMinute = reminderMinute,
        dailyPace = pace.toIntOrNull()?.coerceAtLeast(0) ?: 0,
        paceUnit = paceUnit,
        reciterId = "alafasy",
        createdAt = Instant.now().toString(),
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Cream,
        title = {
            Column {
                Text(
                    text = "New Quran goal",
                    style = MaterialTheme.typography.titleLarge,
                    color = Ink,
                )
                Text(
                    text = "Step ${step.ordinal + 1} of 6 \u00b7 ${step.title}",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkSoft,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 430.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                when (step) {
                    GoalStep.TYPE -> StepType(type = type, onPick = { type = it })
                    GoalStep.SCOPE -> StepScope(scope = scope, onPick = ::setScope)
                    GoalStep.RANGE -> StepRange(
                        scope = scope,
                        surah = surah,
                        surahId = surahId,
                        juz = juz,
                        juzPages = juzPages,
                        from = from,
                        to = to,
                        onChooseSurah = ::chooseSurah,
                        onChooseJuz = ::chooseJuz,
                        onFrom = { from = it },
                        onTo = { to = it },
                        error = rangeError,
                    )

                    GoalStep.SCHEDULE -> StepSchedule(
                        startDate = startDate,
                        targetDate = targetDate,
                        schedule = schedule,
                        onStartDate = {
                            pickDate(startDate) { startDate = it }
                        },
                        onTargetDate = {
                            pickDate(targetDate ?: startDate) { targetDate = it }
                        },
                        onClearTarget = { targetDate = null },
                        onSchedule = { schedule = it },
                        error = scheduleError,
                    )

                    GoalStep.REMINDER -> StepReminder(
                        enabled = reminder,
                        minuteOfDay = reminderMinute,
                        onEnabled = { reminder = it },
                        onPickTime = {
                            TimePickerDialog(
                                context,
                                { _, hour, minute -> reminderMinute = hour * 60 + minute },
                                reminderMinute / 60,
                                reminderMinute % 60,
                                true,
                            ).show()
                        },
                    )

                    GoalStep.EXTRAS -> StepExtras(
                        pace = pace,
                        paceUnit = paceUnit,
                        onPace = { pace = it.filter(Char::isDigit).take(4) },
                        onPaceUnit = { paceUnit = it },
                        type = type,
                        range = range,
                        schedule = schedule,
                        startDate = startDate,
                        reminderEnabled = reminder,
                        reminderMinute = reminderMinute,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canAdvance(),
                onClick = {
                    if (step == GoalStep.EXTRAS) {
                        onCreate(buildGoal())
                    } else {
                        step = GoalStep.entries[step.ordinal + 1]
                    }
                },
            ) {
                Text(
                    text = if (step == GoalStep.EXTRAS) "Create goal" else "Next",
                    color = if (canAdvance()) Primary else InkFaint,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (step != GoalStep.TYPE) {
                    TextButton(onClick = {
                        step = GoalStep.entries[step.ordinal - 1]
                    }) {
                        Text("Back", color = InkSoft)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = InkSoft)
                }
            }
        },
    )
}

private enum class GoalStep(val title: String) {
    TYPE("Type"),
    SCOPE("Scope"),
    RANGE("Range"),
    SCHEDULE("Schedule"),
    REMINDER("Reminder"),
    EXTRAS("Optional"),
}

@Composable
private fun StepType(type: GoalType, onPick: (GoalType) -> Unit) {
    Text(
        text = "What do you want to do with this portion?",
        style = MaterialTheme.typography.bodyMedium,
        color = InkSoft,
    )
    GoalType.entries.forEach { option ->
        ChoiceRow(
            title = option.label,
            body = when (option) {
                GoalType.RECITE -> "Read it aloud, with the Ustadh listening."
                GoalType.MEMORIZE -> "Take it from the page into memory."
                GoalType.REVISE -> "Bring back ayat you already hold."
            },
            selected = type == option,
            onClick = { onPick(option) },
        )
    }
}

@Composable
private fun StepScope(scope: GoalScope, onPick: (GoalScope) -> Unit) {
    Text(
        text = "How is the portion addressed?",
        style = MaterialTheme.typography.bodyMedium,
        color = InkSoft,
    )
    GoalScope.entries.forEach { option ->
        ChoiceRow(
            title = option.label,
            body = when (option) {
                GoalScope.SURAH -> "Pick a surah and an ayah range."
                GoalScope.JUZ -> "Pick a juz and the mushaf pages inside it."
            },
            selected = scope == option,
            onClick = { onPick(option) },
        )
    }
}

@Composable
private fun StepRange(
    scope: GoalScope,
    surah: com.mutqin.core.quran.Surah,
    surahId: Int,
    juz: Int,
    juzPages: IntRange,
    from: String,
    to: String,
    onChooseSurah: (Int) -> Unit,
    onChooseJuz: (Int) -> Unit,
    onFrom: (String) -> Unit,
    onTo: (String) -> Unit,
    error: String?,
) {
    var surahMenu by rememberSaveable { mutableStateOf(false) }
    var juzMenu by rememberSaveable { mutableStateOf(false) }

    val surahOptions = remember {
        bundledSurahs.map { option ->
            PickerOption(
                id = option.id,
                label = "${option.id}. ${option.name}",
                detail = "${option.nameArabic} \u00b7 ${option.ayahCount} ayat",
            )
        }
    }
    val juzOptions = remember {
        (1..QuranPages.juzCount).map { number ->
            val pages = QuranPages.pagesOfJuz(number)
            PickerOption(
                id = number,
                label = "Juz $number",
                detail = "Pages ${pages.first}\u2013${pages.last}",
            )
        }
    }

    if (scope == GoalScope.SURAH) {
        PickerField(
            label = "Surah",
            value = "${surah.id}. ${surah.name} \u00b7 ${surah.nameArabic}",
            onClick = { surahMenu = true },
        )
        if (surahMenu) {
            PickerDialog(
                title = "Choose a surah",
                options = surahOptions,
                selectedId = surahId,
                onDismiss = { surahMenu = false },
                onPick = { id ->
                    onChooseSurah(id)
                    surahMenu = false
                },
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            NumberField(
                label = "From ayah",
                value = from,
                onValue = onFrom,
                modifier = Modifier.weight(1f),
            )
            NumberField(
                label = "To ayah",
                value = to,
                onValue = onTo,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = "${surah.name} has ${surah.ayahCount} ayat.",
            style = MaterialTheme.typography.labelSmall,
            color = InkFaint,
            modifier = Modifier.padding(top = 6.dp),
        )
    } else {
        PickerField(
            label = "Juz",
            value = "Juz $juz",
            onClick = { juzMenu = true },
        )
        if (juzMenu) {
            PickerDialog(
                title = "Choose a juz",
                options = juzOptions,
                selectedId = juz,
                onDismiss = { juzMenu = false },
                onPick = { number ->
                    onChooseJuz(number)
                    juzMenu = false
                },
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            NumberField(
                label = "From page",
                value = from,
                onValue = onFrom,
                modifier = Modifier.weight(1f),
            )
            NumberField(
                label = "To page",
                value = to,
                onValue = onTo,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = "Juz $juz covers pages ${juzPages.first}\u2013${juzPages.last}.",
            style = MaterialTheme.typography.labelSmall,
            color = InkFaint,
            modifier = Modifier.padding(top = 6.dp),
        )
    }

    if (error != null) {
        Text(
            text = error,
            style = MaterialTheme.typography.labelSmall,
            color = Gold,
            modifier = Modifier.padding(top = 10.dp),
        )
    } else {
        Text(
            text = "This range is ${rangeCount(scope, surahId, juz, from, to)} ayat.",
            style = MaterialTheme.typography.labelSmall,
            color = InkFaint,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

/** One row in a [PickerDialog]. */
private data class PickerOption(
    val id: Int,
    val label: String,
    val detail: String,
)

/**
 * A list picker that is its own dialog.
 *
 * The previous picker was a `DropdownMenu` popup anchored inside this dialog's
 * own vertically scrolling body: a popup inside a dialog inside a scroll
 * container, where all three have to agree on a height none of them controls.
 * It was already documented as throwing on open once, and the crash came back.
 * This is one window with one explicit height and one `LazyColumn`, so there is
 * no measurement left to disagree about, and 114 surahs do not all compose at
 * once.
 */
@Composable
private fun PickerDialog(
    title: String,
    options: List<PickerOption>,
    selectedId: Int,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Cream,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = Ink,
            )
        },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                items(options, key = { it.id }) { option ->
                    val selected = option.id == selectedId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) PrimarySoft else Color.Transparent)
                            .clickable { onPick(option.id) }
                            .padding(horizontal = 10.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Ink,
                            )
                            Text(
                                text = option.detail,
                                style = MaterialTheme.typography.labelSmall,
                                color = InkSoft,
                            )
                        }
                        if (selected) {
                            Text(
                                text = "Selected",
                                style = MaterialTheme.typography.labelSmall,
                                color = Primary,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = InkSoft)
            }
        },
    )
}

private fun rangeCount(
    scope: GoalScope,
    surahId: Int,
    juz: Int,
    from: String,
    to: String,
): Int = GoalRange(
    scope = scope,
    surahId = surahId,
    juz = juz,
    from = from.toIntOrNull() ?: 0,
    to = to.toIntOrNull() ?: 0,
).ayat().size

@Composable
private fun StepSchedule(
    startDate: String,
    targetDate: String?,
    schedule: GoalSchedule,
    onStartDate: () -> Unit,
    onTargetDate: () -> Unit,
    onClearTarget: () -> Unit,
    onSchedule: (GoalSchedule) -> Unit,
    error: String?,
) {
    PickerField(label = "Start date", value = startDate, onClick = onStartDate)
    Text(
        text = "How often?",
        style = MaterialTheme.typography.labelSmall,
        color = InkSoft,
        modifier = Modifier.padding(top = 14.dp, bottom = 6.dp),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GoalSchedule.entries.forEach { option ->
            AppChip(
                label = option.label,
                selected = schedule == option,
                onClick = { onSchedule(option) },
            )
        }
    }
    Text(
        text = when (schedule) {
            GoalSchedule.ONE_OFF -> "Shown on Home every day until the range is covered."
            GoalSchedule.DAILY -> "Due every day; the range still pays out only when it is finished."
            GoalSchedule.WEEKLY -> "Due every seven days from the start date."
        },
        style = MaterialTheme.typography.labelSmall,
        color = InkFaint,
        modifier = Modifier.padding(top = 8.dp),
    )

    if (schedule == GoalSchedule.ONE_OFF) {
        PickerField(
            label = "Target date (optional)",
            value = targetDate ?: "No target date",
            onClick = onTargetDate,
        )
        if (targetDate != null) {
            TextButton(onClick = onClearTarget) {
                Text("Clear target date", color = InkSoft)
            }
        }
    }

    if (error != null) {
        Text(
            text = error,
            style = MaterialTheme.typography.labelSmall,
            color = Gold,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

@Composable
private fun StepReminder(
    enabled: Boolean,
    minuteOfDay: Int,
    onEnabled: (Boolean) -> Unit,
    onPickTime: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "Remind me",
                style = MaterialTheme.typography.titleSmall,
                color = Ink,
            )
            Text(
                text = "A local notification on this device when the goal is due.",
                style = MaterialTheme.typography.bodyMedium,
                color = InkSoft,
            )
        }
        Switch(
            checked = enabled,
            onCheckedChange = onEnabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = OnPrimary,
                checkedTrackColor = Primary,
            ),
        )
    }

    if (enabled) {
        PickerField(
            label = "Reminder time",
            value = formatClock(minuteOfDay / 60.0),
            onClick = onPickTime,
        )
    }
}

@Composable
private fun StepExtras(
    pace: String,
    paceUnit: PaceUnit,
    onPace: (String) -> Unit,
    onPaceUnit: (PaceUnit) -> Unit,
    type: GoalType,
    range: GoalRange,
    schedule: GoalSchedule,
    startDate: String,
    reminderEnabled: Boolean,
    reminderMinute: Int,
) {
    Text(
        text = "Optional. You can change these later by creating a new goal.",
        style = MaterialTheme.typography.bodyMedium,
        color = InkSoft,
    )

    OutlinedTextField(
        value = pace,
        onValueChange = onPace,
        label = { Text("Daily pace (optional)") },
        placeholder = { Text("No pace") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
    )
    Row(
        modifier = Modifier.padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PaceUnit.entries.forEach { option ->
            AppChip(
                label = option.label,
                selected = paceUnit == option,
                onClick = { onPaceUnit(option) },
            )
        }
    }

    Text(
        text = "Reciter",
        style = MaterialTheme.typography.labelSmall,
        color = InkSoft,
        modifier = Modifier.padding(top = 16.dp, bottom = 6.dp),
    )
    ChoiceRow(
        title = "Mishary Rashid Alafasy",
        body = "Bundled with the app \u00b7 the same voice the reader plays.",
        selected = true,
        onClick = {},
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(PrimarySoft)
            .padding(12.dp),
    ) {
        Text(
            text = "${type.label} \u00b7 ${range.label()}",
            style = MaterialTheme.typography.titleSmall,
            color = Primary,
        )
        Text(
            text = buildString {
                append(range.ayat().size)
                append(" ayat \u00b7 ")
                append(schedule.label)
                append(" \u00b7 starts ")
                append(startDate)
                if (reminderEnabled) {
                    append(" \u00b7 reminder at ")
                    append(formatClock(reminderMinute / 60.0))
                }
            },
            style = MaterialTheme.typography.labelSmall,
            color = InkSoft,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

@Composable
private fun ChoiceRow(
    title: String,
    body: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) PrimarySoft else CardAlt)
            .border(
                width = 1.dp,
                color = if (selected) Primary else Color.Transparent,
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(if (selected) Primary else Color.Transparent)
                .border(
                    width = 1.5.dp,
                    color = if (selected) Primary else InkFaint,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(OnPrimary),
                )
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = Ink,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.labelSmall,
                color = InkSoft,
            )
        }
    }
}

@Composable
private fun PickerField(
    label: String,
    value: String,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = InkSoft,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(CardAlt)
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = Ink,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.Filled.ArrowDropDown,
                contentDescription = null,
                tint = InkSoft,
            )
        }
    }
}

@Composable
private fun NumberField(
    label: String,
    value: String,
    onValue: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValue(it.filter(Char::isDigit).take(4)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}
