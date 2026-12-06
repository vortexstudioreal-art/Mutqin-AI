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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mutqin.data.halaqa.HalaqaSession
import com.mutqin.ui.components.AppCard
import com.mutqin.ui.components.PageScaffold
import com.mutqin.ui.theme.CorrectGreen
import com.mutqin.ui.theme.Cream
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.OnPrimary
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.PrimarySoft
import kotlinx.coroutines.launch

/**
 * The account, for the whole app.
 *
 * Halaqa used to own this: its header had a sign-out link and its signed-out
 * state had a sign-up form, which made the account look like a Halaqa feature.
 * It is not. One account is the identity the learner carries between circles,
 * recordings and — later — the rest of the app, so it lives here and Halaqa
 * points at it.
 *
 * Providers are deliberately not wired yet. The rows are visible so the shape
 * is settled, but a button that cannot sign anyone in is worse than a label
 * saying it is not ready.
 */
@Composable
fun AccountScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val session = remember(context) { HalaqaSession.get(context) }
    val scope = rememberCoroutineScope()

    var creating by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageIsError by remember { mutableStateOf(false) }

    fun report(text: String, error: Boolean) {
        message = text
        messageIsError = error
    }

    PageScaffold(
        title = "Profile & Account",
        subtitle = "Mutqin",
        headerAccessory = {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Primary,
                )
            }
        },
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 20.dp, bottom = LIST_BOTTOM_PADDING),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The progress a learner opens Profile for. It lives on this page
            // now: profile and account were the same person shown twice.
            item {
                val store = remember { com.mutqin.data.StoreHolder.state(context) }
                val surahs = remember { com.mutqin.core.quran.bundledSurahs }
                val plan = remember(store.planRevision) { store.planFor(surahs) }
                val today = remember { store.today() }
                val streak = remember(plan, today) {
                    com.mutqin.core.hifz.currentStreak(plan.sessions, today)
                }
                val total = remember(plan) {
                    com.mutqin.core.hifz.totalAyahsMemorised(plan.sessions)
                }
                val covered = remember(plan) {
                    com.mutqin.core.hifz.memorisedAyahsBySurah(plan.sessions)
                }
                AppCard(container = PrimarySoft) {
                    Row(Modifier.fillMaxWidth()) {
                        listOf(
                            "$streak" to "DAY STREAK",
                            "$total" to "AYAT MEMORISED",
                            "${covered.size}" to "SURAHS STARTED",
                        ).forEachIndexed { index, (value, label) ->
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = value,
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = Primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkSoft,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                        }
                    }
                }
            }

            val user = session.user

            if (user != null) {
                item {
                    AppCard(container = PrimarySoft) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .background(Primary),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = initials(user.displayName),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = OnPrimary,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = user.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Ink,
                                )
                                Text(
                                    text = user.email,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkSoft,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                        }
                    }
                }

                item {
                    var name by remember(user.id, user.displayName) {
                        mutableStateOf(user.displayName)
                    }
                    AppCard {
                        Column {
                            Text(
                                text = "Your name in Halaqa",
                                style = MaterialTheme.typography.titleMedium,
                                color = Ink,
                            )
                            Text(
                                text = "This is what a teacher and the circle see. " +
                                    "Your email stays private.",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkSoft,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                            OutlinedTextField(
                                value = name,
                                onValueChange = { name = it.take(60) },
                                singleLine = true,
                                label = { Text("Display name") },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp),
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                TextButton(
                                    enabled = !busy && name.trim() != user.displayName,
                                    onClick = {
                                        busy = true
                                        scope.launch {
                                            session.updateDisplayName(name)
                                                .onSuccess { report("Name saved.", false) }
                                                .onFailure {
                                                    report(it.message ?: "Could not save.", true)
                                                }
                                            busy = false
                                        }
                                    },
                                ) {
                                    Text(if (busy) "Saving…" else "Save", color = Primary)
                                }
                            }
                        }
                    }
                }

                item {
                    AppCard {
                        Column {
                            Text(
                                text = "What the account carries",
                                style = MaterialTheme.typography.titleMedium,
                                color = Ink,
                            )
                            listOf(
                                "Halaqa circles, sittings and results.",
                                "Your place on the weekly board.",
                                "Verse recordings, once they are turned on.",
                            ).forEach { line ->
                                Text(
                                    text = "•  $line",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = InkSoft,
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                            Text(
                                text = "Quran reading, memorisation and Salah work " +
                                    "with no account at all.",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkFaint,
                                modifier = Modifier.padding(top = 10.dp),
                            )
                        }
                    }
                }

                if (message != null) {
                    item {
                        Text(
                            text = message.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (messageIsError) Gold else CorrectGreen,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }

                item {
                    OutlinedButton(
                        onClick = {
                            busy = true
                            scope.launch {
                                // Unsent credits and recordings belong to this
                                // account; drop them before the next person
                                // signs in on this phone. The read cache goes
                                // too: a circle list is a person's data.
                                com.mutqin.data.halaqa.HalaqaSync.clear(context)
                                com.mutqin.data.halaqa.HalaqaAudioQueue.clear(context)
                                com.mutqin.data.halaqa.HalaqaCache.clear(context)
                                session.signOut()
                                busy = false
                                report("Signed out. Halaqa needs a sign-in again.", false)
                            }
                        },
                        enabled = !busy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                    ) {
                        Text("Sign out", color = Primary)
                    }
                }

                return@LazyColumn
            }

            item {
                AppCard(container = PrimarySoft) {
                    Column {
                        Text(
                            text = "One account, the whole app",
                            style = MaterialTheme.typography.headlineSmall,
                            color = Primary,
                        )
                        Text(
                            text = "Halaqa needs it. The Quran, memorisation and prayers " +
                                "do not — you can close this page and learn.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSoft,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ModeChip(
                        label = "Sign in",
                        selected = !creating,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            creating = false
                            message = null
                        },
                    )
                    ModeChip(
                        label = "Create account",
                        selected = creating,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            creating = true
                            message = null
                        },
                    )
                }
            }

            item {
                AppCard {
                    Column {
                        if (creating) {
                            OutlinedTextField(
                                value = displayName,
                                onValueChange = { displayName = it.take(60) },
                                singleLine = true,
                                label = { Text("Your name") },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(10.dp))
                        }
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it.trim() },
                            singleLine = true,
                            label = { Text("Email") },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Next,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            singleLine = true,
                            label = { Text("Password") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        if (message != null) {
                            Text(
                                text = message.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (messageIsError) Gold else CorrectGreen,
                                modifier = Modifier.padding(top = 10.dp),
                            )
                        }

                        Button(
                            onClick = {
                                busy = true
                                message = null
                                scope.launch {
                                    val result = if (creating) {
                                        session.signUp(email, password, displayName)
                                    } else {
                                        session.signIn(email, password)
                                    }
                                    result
                                        .onSuccess { signedIn ->
                                            report(
                                                if (signedIn == null) {
                                                    "Account created. Check your email to " +
                                                        "confirm it, then sign in here."
                                                } else {
                                                    "Signed in."
                                                },
                                                false,
                                            )
                                        }
                                        .onFailure {
                                            report(it.message ?: "That did not work.", true)
                                        }
                                    busy = false
                                }
                            },
                            enabled = !busy &&
                                email.contains("@") &&
                                password.length >= 6 &&
                                (!creating || displayName.isNotBlank()),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Primary,
                                contentColor = OnPrimary,
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp)
                                .height(46.dp),
                        ) {
                            Text(
                                when {
                                    busy -> "Working…"
                                    creating -> "Create account"
                                    else -> "Sign in"
                                },
                            )
                        }

                        if (!session.configured) {
                            Text(
                                text = "This build has no Halaqa project keys, so sign-in " +
                                    "cannot work here.",
                                style = MaterialTheme.typography.labelSmall,
                                color = Gold,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    text = "OR",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkFaint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item {
                AppCard {
                    Column {
                        ProviderRow("Google", "Coming soon")
                        Spacer(Modifier.height(8.dp))
                        ProviderRow("Apple", "Coming soon")
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Primary else Cream)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        TextButton(onClick = onClick) {
            Text(
                text = label,
                color = if (selected) OnPrimary else InkSoft,
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

/** A provider that is not wired yet, said plainly rather than hidden. */
@Composable
private fun ProviderRow(name: String, note: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            color = InkFaint,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = note,
            style = MaterialTheme.typography.labelSmall,
            color = InkFaint,
        )
    }
}

/** Same rule the Halaqa avatars use, so the initial does not change per screen. */
private fun initials(name: String): String {
    val parts = name.trim().split(' ').filter { it.isNotBlank() }
    return when {
        parts.isEmpty() -> "?"
        parts.size == 1 -> parts[0].take(1).uppercase()
        else -> (parts[0].take(1) + parts[1].take(1)).uppercase()
    }
}
