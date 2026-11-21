package com.mutqin.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mutqin.core.guardian.GuardedArea
import com.mutqin.core.guardian.GuardianPin
import com.mutqin.core.guardian.ParentalControls
import com.mutqin.data.StoreHolder
import com.mutqin.ui.components.AppCard
import com.mutqin.ui.components.AppChip
import com.mutqin.ui.components.PageScaffold
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.OnPrimary
import com.mutqin.ui.theme.Primary

/**
 * Guardian controls.
 *
 * One page, in the order a guardian actually works: make a PIN, choose what it
 * covers, then optionally cap the daily Quran sitting. Nothing is shown as
 * "on" until a PIN exists, because a lock without a PIN would lock the guardian
 * out of their own device.
 *
 * The page says out loud what it does not do: blocking other apps on the phone
 * is Android's job (Digital Wellbeing / app timers), not this app's.
 */
@Composable
fun ParentalControlsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }
    val controls = store.parentalControls

    var unlocked by rememberSaveable { mutableStateOf(false) }

    PageScaffold(
        title = "Parental Controls",
        subtitle = "Guardian Only",
        headerAccessory = { BackButton(onBack) },
    ) {
        when {
            !controls.hasPin -> PinSetupPanel(
                onSave = { pin -> store.saveParentalControls(controls.withPin(pin)) },
            )

            !unlocked -> UnlockPanel(
                onUnlock = { pin ->
                    if (!controls.verify(pin)) return@UnlockPanel false
                    unlocked = true
                    true
                },
            )

            else -> ManagementPanel(
                controls = controls,
                onChange = { store.saveParentalControls(it) },
            )
        }
    }
}

/**
 * Gate for one area.
 *
 * The policy is read from the store each time, so turning a lock on and coming
 * back to the tab asks for the PIN without a restart. The unlock is per visit:
 * leaving the screen re-locks it, which is the behaviour a guardian expects.
 */
@Composable
fun GuardedAreaGate(
    area: GuardedArea,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val store = remember { StoreHolder.state(context) }
    val controls = store.parentalControls
    var unlocked by remember(controls, area) { mutableStateOf(false) }

    if (!controls.isLocked(area) || unlocked) {
        content()
        return
    }

    PageScaffold(
        title = area.label,
        subtitle = "Locked",
        headerAccessory = { BackButton(onBack) },
    ) {
        UnlockPanel(
            headline = "${area.label} is locked by the guardian.",
            detail = "Enter the guardian PIN to open it.",
            onUnlock = { pin ->
                if (!controls.verify(pin)) return@UnlockPanel false
                unlocked = true
                true
            },
        )
    }
}

// --- panels -------------------------------------------------------------------

@Composable
private fun PinSetupPanel(onSave: (String) -> Unit) {
    var pin by rememberSaveable { mutableStateOf("") }
    var repeat by rememberSaveable { mutableStateOf("") }
    val valid = GuardianPin.isValid(pin)
    val matches = valid && pin == repeat

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 18.dp, bottom = LIST_BOTTOM_PADDING),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            AppCard {
                Column {
                    Text(
                        text = "Set a guardian PIN",
                        style = MaterialTheme.typography.titleMedium,
                        color = Ink,
                    )
                    Text(
                        text = "Four digits. It locks the areas you choose below and is " +
                            "asked before anything is changed here again.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSoft,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    PinField(
                        label = "PIN",
                        value = pin,
                        onValue = { pin = it },
                    )
                    PinField(
                        label = "Repeat PIN",
                        value = repeat,
                        onValue = { repeat = it },
                    )
                    if (valid && !matches && repeat.length == GuardianPin.LENGTH) {
                        Text(
                            text = "The two PINs do not match.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Gold,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    Button(
                        onClick = { onSave(pin) },
                        enabled = matches,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Primary,
                            contentColor = OnPrimary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                    ) {
                        Text("Set PIN")
                    }
                }
            }
        }
        item {
            Text(
                text = "This PIN is a speed bump, not a secret: it keeps a child out of " +
                    "the settings. It cannot stop an adult with the phone.",
                style = MaterialTheme.typography.labelSmall,
                color = InkFaint,
            )
        }
    }
}

@Composable
private fun UnlockPanel(
    headline: String = "Enter the guardian PIN.",
    detail: String = "The PIN was set on this device.",
    onUnlock: (String) -> Boolean,
) {
    var pin by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 18.dp, bottom = LIST_BOTTOM_PADDING),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            AppCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = null,
                            tint = Primary,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = headline,
                                style = MaterialTheme.typography.titleMedium,
                                color = Ink,
                            )
                            Text(
                                text = detail,
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkSoft,
                            )
                        }
                    }
                    PinField(
                        label = "PIN",
                        value = pin,
                        onValue = {
                            pin = it
                            error = false
                        },
                    )
                    if (error) {
                        Text(
                            text = "That is not the PIN.",
                            style = MaterialTheme.typography.labelSmall,
                            color = Gold,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    Button(
                        onClick = {
                            if (!onUnlock(pin)) error = true
                        },
                        enabled = GuardianPin.isValid(pin),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Primary,
                            contentColor = OnPrimary,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                    ) {
                        Text("Unlock")
                    }
                }
            }
        }
    }
}

@Composable
private fun ManagementPanel(
    controls: ParentalControls,
    onChange: (ParentalControls) -> Unit,
) {
    var minutes by rememberSaveable { mutableStateOf(controls.dailyQuranMinutes.toString()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 18.dp, bottom = LIST_BOTTOM_PADDING),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            AppCard {
                Column {
                    Text(
                        text = "Locked areas",
                        style = MaterialTheme.typography.titleMedium,
                        color = Ink,
                    )
                    Text(
                        text = "A locked area asks for the PIN each time it is opened.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSoft,
                        modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
                    )
                    GuardedArea.entries.forEach { area ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = area.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = Ink,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = area.detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkSoft,
                                )
                            }
                            Switch(
                                checked = area in controls.locked,
                                onCheckedChange = { checked ->
                                    onChange(controls.withLock(area, checked))
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = OnPrimary,
                                    checkedTrackColor = Primary,
                                ),
                            )
                        }
                    }
                }
            }
        }

        item {
            AppCard {
                Column {
                    Text(
                        text = "Daily Quran sitting",
                        style = MaterialTheme.typography.titleMedium,
                        color = Ink,
                    )
                    Text(
                        text = controls.dailyLimitLabel()?.let { "Currently $it." }
                            ?: "No limit set.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSoft,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    OutlinedTextField(
                        value = minutes,
                        onValueChange = { minutes = it.filter(Char::isDigit).take(3) },
                        label = { Text("Minutes a day (0 = no limit)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                    )
                    // A scrolling row rather than a Row: five chips do not fit
                    // across a small phone, and a clipped preset is a preset
                    // nobody can tap.
                    LazyRow(
                        modifier = Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(5) { index ->
                            val preset = listOf(0, 15, 30, 45, 60)[index]
                            AppChip(
                                label = if (preset == 0) "No limit" else "$preset m",
                                selected = controls.dailyQuranMinutes == preset,
                                onClick = {
                                    minutes = preset.toString()
                                    onChange(controls.withDailyQuranMinutes(preset))
                                },
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            onChange(controls.withDailyQuranMinutes(minutes.toIntOrNull() ?: 0))
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                    ) {
                        Text("Save limit")
                    }
                }
            }
        }

        item {
            AppCard {
                Column {
                    Text(
                        text = "Turning it off",
                        style = MaterialTheme.typography.titleMedium,
                        color = Ink,
                    )
                    Text(
                        text = "Removing the PIN also removes every lock it holds.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSoft,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    TextButton(onClick = { onChange(controls.withoutPin()) }) {
                        Text("Remove PIN and locks", color = Gold)
                    }
                }
            }
        }

        item {
            Text(
                text = "Restricting other apps on the phone is done in Android's own " +
                    "Digital Wellbeing settings. This page only restricts MUTQIN AI " +
                    "itself, and the daily cap is a target shown to the learner, not " +
                    "a lock screen.",
                style = MaterialTheme.typography.labelSmall,
                color = InkFaint,
            )
        }
    }
}

// --- shared -------------------------------------------------------------------

/** A masked four-digit field. */
@Composable
private fun PinField(
    label: String,
    value: String,
    onValue: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { input ->
            onValue(input.filter(Char::isDigit).take(GuardianPin.LENGTH))
        },
        label = { Text(label) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
    )
}
