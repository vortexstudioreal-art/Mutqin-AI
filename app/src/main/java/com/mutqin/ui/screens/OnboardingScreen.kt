package com.mutqin.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Email
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mutqin.core.learn.DEFAULT_DAILY_MINUTES
import com.mutqin.core.learn.LearningGoal
import com.mutqin.core.learn.LearningProfile
import com.mutqin.core.learn.LearningStyle
import com.mutqin.core.learn.StudyGuide
import com.mutqin.data.halaqa.HalaqaSession
import com.mutqin.ui.components.MemmuMascot
import com.mutqin.ui.components.MemmuMood
import com.mutqin.ui.theme.CorrectGreen
import com.mutqin.ui.theme.Cream
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.GoldBright
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.OnPrimary
import com.mutqin.ui.theme.OutlineWarm
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.PrimaryMid
import com.mutqin.ui.theme.PrimarySoft
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * Five screens, once.
 *
 * The order follows how a new habit is formed rather than how a settings form is
 * filled:
 *
 * 1. MEMMU walks in and speaks — two beats on one screen, so the mascot keeps
 *    talking instead of the learner being pushed to a new page mid-sentence.
 * 2. The learner's name, alone, with MEMMU moved aside.
 * 3. An account, offered separately so it never looks like the price of a name.
 * 4. The guide: an Ustadh or an Ustadha, shown as a face rather than a letter.
 * 5. "Welcome, ready to start?" — celebration, then the app.
 *
 * The daily target is deliberately **not** asked. A number of ayat picked on day
 * one is a guess, and the app already calibrates to the learner's real pace from
 * completed lessons; asking made the first screen feel like a contract. Every
 * step has a default and can be left alone; Back is available from step two.
 */
@Composable
fun OnboardingScreen(onFinish: (String, LearningProfile) -> Unit) {
    var step by remember { mutableIntStateOf(0) }
    var name by remember { mutableStateOf("") }
    var guide by remember { mutableStateOf(StudyGuide.USTADH) }

    val seeker = name.trim().ifBlank { "Seeker" }
    val focus = LocalFocusManager.current

    fun next() {
        focus.clearFocus()
        if (step < 4) step++ else onFinish(seeker, profileFor(guide))
    }

    fun back() {
        focus.clearFocus()
        if (step > 0) step--
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Cream),
    ) {
        AnimatedContent(
            targetState = step,
            transitionSpec = {
                (fadeIn(tween(360)) + slideInVertically(tween(360)) { it / 12 }) togetherWith
                    fadeOut(tween(180))
            },
            label = "onboardingStep",
            modifier = Modifier.fillMaxSize(),
        ) { current ->
            when (current) {
                0 -> IntroStep(onNext = ::next)

                1 -> NameStep(
                    name = name,
                    onName = { name = it.take(24) },
                    onNext = ::next,
                )

                2 -> SignInStep(onNext = ::next)

                3 -> PlanStep(
                    guide = guide,
                    onGuide = { guide = it },
                    onNext = ::next,
                )

                else -> WelcomeStep(
                    name = seeker,
                    onFinish = { onFinish(seeker, profileFor(guide)) },
                )
            }
        }

        // A quiet step count, not a progress bar: the journey is five short
        // screens, and a bar would make it feel like a form.
        if (step in 1..3) {
            Text(
                text = "${step + 1} / 5",
                style = MaterialTheme.typography.labelSmall,
                color = InkFaint,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 18.dp, end = 22.dp),
            )
        }

        if (step in 1..3) {
            TextButton(
                onClick = ::back,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 8.dp, start = 10.dp),
            ) {
                Text("Back", color = InkSoft)
            }
        }
    }
}

private fun profileFor(guide: StudyGuide): LearningProfile = LearningProfile(
    goal = LearningGoal.SHORT_SURAHS,
    dailyMinutes = DEFAULT_DAILY_MINUTES,
    style = LearningStyle.DEEP_FOCUS,
    guide = guide,
)

// --- 1. the greeting ----------------------------------------------------------

/** Which line MEMMU is saying. Both are on the same screen on purpose. */
private enum class IntroBeat { SALAM, CHAIN }

/**
 * MEMMU walks to the centre and greets the learner.
 *
 * Pressing the button does not advance to another page — it lets the same
 * mascot say the next line. A hard cut between two full screens made the
 * greeting feel like a slide deck; keeping MEMMU in place makes it a
 * conversation, which is the whole point of the first thirty seconds.
 */
@Composable
private fun IntroStep(onNext: () -> Unit) {
    var beat by remember { mutableStateOf(IntroBeat.SALAM) }
    var arrived by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        delay(80)
        arrived = true
    }

    // The walk: one spring from off-screen to centre, with a small bob so the
    // motion reads as steps rather than a slide.
    val travel by animateFloatAsState(
        targetValue = if (arrived) 0f else 1f,
        animationSpec = spring(
            dampingRatio = 0.62f,
            stiffness = Spring.StiffnessLow,
        ),
        label = "memmuWalk",
    )
    val bob by animateFloatAsState(
        targetValue = if (arrived) 0f else 1f,
        animationSpec = tween(durationMillis = 620),
        label = "memmuBob",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        MemmuMascot(
            mood = if (beat == IntroBeat.SALAM) MemmuMood.HAPPY else MemmuMood.THINKING,
            size = 172.dp,
            contentDescription = if (beat == IntroBeat.SALAM) {
                "MEMMU walking in to say salam"
            } else {
                "MEMMU explaining the chain"
            },
            modifier = Modifier.graphicsLayer {
                translationX = -size.width * 0.62f * travel
                translationY = 22.dp.toPx() * travel + 4.dp.toPx() * bob
                rotationZ = -6f * travel
                alpha = 1f - travel * 0.85f
            },
        )

        AnimatedContent(
            targetState = beat,
            transitionSpec = {
                (fadeIn(tween(420)) + slideInVertically(tween(420)) { it / 8 }) togetherWith
                    fadeOut(tween(160))
            },
            label = "introLine",
        ) { line ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                when (line) {
                    IntroBeat.SALAM -> {
                        Text(
                            text = "Salam!",
                            style = MaterialTheme.typography.displayMedium,
                            color = Ink,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 18.dp),
                        )
                        Text(
                            text = "I'm MEMMU. I'll keep your place, one ayah at a time.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = InkSoft,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }

                    IntroBeat.CHAIN -> {
                        Text(
                            text = "A chain starts\nwith one ayah.",
                            style = MaterialTheme.typography.headlineLarge,
                            color = Ink,
                            textAlign = TextAlign.Center,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 22.dp),
                        )
                        Text(
                            text = "Every hafiz you admire began with a single line. " +
                                "Today is yours.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = InkSoft,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                }
            }
        }

        PrimaryAction(
            text = if (beat == IntroBeat.SALAM) "Salam, MEMMU" else "Continue",
            onClick = {
                if (beat == IntroBeat.SALAM) beat = IntroBeat.CHAIN else onNext()
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 38.dp),
        )
    }
}

// --- 3. the name --------------------------------------------------------------

/** MEMMU moved aside and one field, alone. */
@Composable
private fun NameStep(
    name: String,
    onName: (String) -> Unit,
    onNext: () -> Unit,
) {
    val focus = LocalFocusManager.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            MemmuMascot(
                mood = if (name.isBlank()) MemmuMood.HAPPY else MemmuMood.CELEBRATING,
                size = 92.dp,
                contentDescription = null,
            )
            Text(
                text = "What should\nwe call you?",
                style = MaterialTheme.typography.headlineMedium,
                color = Ink,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 6.dp, bottom = 10.dp),
            )
        }
        OutlinedTextField(
            value = name,
            onValueChange = onName,
            label = { Text("Your name") },
            placeholder = { Text("Seeker") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onNext() }),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 34.dp),
        )
        Text(
            text = "This stays on this device. An account is optional and comes later.",
            style = MaterialTheme.typography.labelSmall,
            color = InkFaint,
            modifier = Modifier.padding(top = 8.dp),
        )
        PrimaryAction(
            text = if (name.isBlank()) "Continue" else "Continue, ${name.trim()}",
            onClick = {
                focus.clearFocus()
                onNext()
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 34.dp),
        )
    }
}

// --- 4. the account -----------------------------------------------------------

/** Sign-in as its own beat: Google, email, or no account at all. */
@Composable
private fun SignInStep(onNext: () -> Unit) {
    val context = LocalContext.current
    val session = remember(context) { HalaqaSession.get(context) }
    val scope = rememberCoroutineScope()

    var showEmail by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageIsError by remember { mutableStateOf(false) }

    val signedIn = session.user

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 44.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "Keep your circles\nwith you.",
            style = MaterialTheme.typography.headlineMedium,
            color = Ink,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "An account carries your Halaqa circles and grades between devices. " +
                "Quran, memorisation and Salah work without one.",
            style = MaterialTheme.typography.bodyMedium,
            color = InkSoft,
            modifier = Modifier.padding(top = 10.dp),
        )

        Spacer(Modifier.height(28.dp))

        if (signedIn != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(PrimarySoft)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = CorrectGreen,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "Signed in as ${signedIn.displayName}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Ink,
                    modifier = Modifier.padding(start = 10.dp),
                )
            }
        } else {
            ProviderButton(
                label = "Continue with Google",
                leading = {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Cream),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "G",
                            style = MaterialTheme.typography.titleSmall,
                            color = Primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                },
                onClick = {
                    messageIsError = false
                    message = "Google sign-in needs provider keys that are not in this " +
                        "build. Use email below, or continue without an account."
                },
            )
            Spacer(Modifier.height(10.dp))
            ProviderButton(
                label = "Sign in with Email",
                leading = {
                    Icon(
                        Icons.Filled.Email,
                        contentDescription = null,
                        tint = Primary,
                        modifier = Modifier.size(22.dp),
                    )
                },
                onClick = { showEmail = !showEmail },
            )

            AnimatedVisibility(visible = showEmail) {
                Column(modifier = Modifier.padding(top = 14.dp)) {
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it.take(120) },
                        label = { Text("Email") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it.take(72) },
                        label = { Text("Password") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                    )
                    Text(
                        text = if (creating) {
                            "Create an account with this email and password."
                        } else {
                            "Your Halaqa account, not your Quran progress."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = InkFaint,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Button(
                            onClick = {
                                if (!session.configured) {
                                    messageIsError = true
                                    message = "Accounts are not configured in this build."
                                    return@Button
                                }
                                if (email.isBlank() || password.length < 6) {
                                    messageIsError = true
                                    message = "An email and a password of six characters or more."
                                    return@Button
                                }
                                busy = true
                                message = null
                                scope.launch {
                                    if (creating) {
                                        session.signUp(
                                            email = email,
                                            password = password,
                                            displayName = email.substringBefore("@"),
                                        ).onSuccess { user ->
                                            messageIsError = false
                                            message = if (user == null) {
                                                "Check your email to confirm, then sign in."
                                            } else {
                                                "Account created. Welcome."
                                            }
                                        }.onFailure {
                                            messageIsError = true
                                            message = it.message ?: "Could not create the account."
                                        }
                                    } else {
                                        session.signIn(email, password)
                                            .onSuccess { user ->
                                                messageIsError = false
                                                message = "Signed in as ${user.displayName}"
                                            }
                                            .onFailure {
                                                messageIsError = true
                                                message = it.message ?: "Could not sign in."
                                            }
                                    }
                                    busy = false
                                }
                            },
                            enabled = !busy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Primary,
                                contentColor = OnPrimary,
                            ),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text(if (busy) "Working…" else if (creating) "Create account" else "Sign in")
                        }
                        TextButton(onClick = { creating = !creating }) {
                            Text(
                                text = if (creating) "I already have one" else "Create one",
                                color = Primary,
                            )
                        }
                    }
                }
            }

            if (message != null) {
                Text(
                    text = message.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (messageIsError) Gold else InkSoft,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }

        PrimaryAction(
            text = if (signedIn != null) "Continue" else "Continue without an account",
            onClick = onNext,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 30.dp),
        )
    }
}

@Composable
private fun ProviderButton(
    label: String,
    leading: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp),
    ) {
        leading()
        Spacer(Modifier.width(10.dp))
        Text(label, color = Ink, fontWeight = FontWeight.Medium)
    }
}

// --- 4. the guide -------------------------------------------------------------

/**
 * The voice that corrects the learner.
 *
 * The old cards showed a letter in a circle — "U" twice, which told the learner
 * nothing about the choice they were making. A face does: an Ustadh with a beard
 * and a kufi, an Ustadha in hijab. The pick is stored in [LearningProfile] and
 * every screen that says "the Ustadh is listening" reads it from there.
 */
@Composable
private fun PlanStep(
    guide: StudyGuide,
    onGuide: (StudyGuide) -> Unit,
    onNext: () -> Unit,
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(120)
        shown = true
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 40.dp),
    ) {
        Text(
            text = "Who corrects you?",
            style = MaterialTheme.typography.headlineMedium,
            color = Ink,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "Pick the voice that guides your corrections. You can change " +
                "it later in Quran Settings.",
            style = MaterialTheme.typography.bodyMedium,
            color = InkSoft,
            modifier = Modifier.padding(top = 8.dp),
        )

        AnimatedVisibility(
            visible = shown,
            enter = fadeIn(tween(500)) + slideInVertically(tween(500)) { it / 4 },
        ) {
            Column {
                Text(
                    text = "GUIDE",
                    style = MaterialTheme.typography.labelSmall,
                    color = Gold,
                    modifier = Modifier.padding(top = 26.dp, bottom = 8.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StudyGuide.entries.forEach { option ->
                        ReciterCard(
                            option = option,
                            selected = guide == option,
                            onClick = { onGuide(option) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                Text(
                    text = guide.detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSoft,
                    modifier = Modifier.padding(top = 16.dp),
                )
                Text(
                    text = "Your daily goal is set from the pace you actually keep, " +
                        "so there is nothing to guess here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkFaint,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }

        PrimaryAction(
            text = "Continue",
            onClick = onNext,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 30.dp),
        )
    }
}

@Composable
private fun ReciterCard(
    option: StudyGuide,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "reciterPress",
    )

    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) PrimarySoft else MaterialTheme.colorScheme.surface)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GuidePortrait(option = option, size = 64.dp, selected = selected)
        Text(
            text = option.label,
            style = MaterialTheme.typography.titleSmall,
            color = if (selected) Primary else Ink,
            modifier = Modifier.padding(top = 10.dp),
        )
        Text(
            text = if (option == StudyGuide.USTADH) "Male voice" else "Female voice",
            style = MaterialTheme.typography.labelSmall,
            color = InkFaint,
        )
        if (selected) {
            Icon(
                Icons.Filled.Check,
                contentDescription = "Selected",
                tint = Primary,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .size(16.dp),
            )
        }
    }
}

/**
 * A face, not an initial.
 *
 * Two cards both reading "U" made the choice invisible. These are drawn rather
 * than shipped as images so they stay crisp at any density and cost no download:
 * an Ustadh with a kufi and a beard, an Ustadha in hijab. Deliberately plain —
 * they identify a voice, they are not portraits of a real person.
 */
@Composable
private fun GuidePortrait(
    option: StudyGuide,
    size: Dp,
    selected: Boolean,
) {
    val skin = Color(0xFFEFD9BB)
    val cloth = if (selected) Primary else PrimaryMid
    val ground = if (selected) PrimarySoft else MaterialTheme.colorScheme.surface

    Canvas(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(ground),
    ) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f

        // Shoulders, shared by both figures.
        drawOval(
            color = cloth,
            topLeft = Offset(w * 0.14f, h * 0.74f),
            size = Size(w * 0.72f, h * 0.56f),
        )

        if (option == StudyGuide.USTADH) {
            // Head, then a kufi sitting on it, then a beard over the jaw.
            val headR = w * 0.235f
            val headY = h * 0.46f
            drawCircle(color = skin, radius = headR, center = Offset(cx, headY))
            drawArc(
                color = cloth,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = Offset(cx - headR * 1.06f, headY - headR * 1.16f),
                size = Size(headR * 2.12f, headR * 2.12f),
            )
            drawArc(
                color = cloth,
                startAngle = 0f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = Offset(cx - headR * 0.94f, headY - headR * 0.28f),
                size = Size(headR * 1.88f, headR * 1.9f),
            )
            drawCircle(Color(0xFF2A3A44), radius = w * 0.018f, center = Offset(cx - w * 0.075f, headY - h * 0.015f))
            drawCircle(Color(0xFF2A3A44), radius = w * 0.018f, center = Offset(cx + w * 0.075f, headY - h * 0.015f))
        } else {
            // Hijab: a rounded drape behind, then the face inset in it.
            drawOval(
                color = cloth,
                topLeft = Offset(w * 0.24f, h * 0.14f),
                size = Size(w * 0.52f, h * 0.62f),
            )
            drawOval(
                color = skin,
                topLeft = Offset(w * 0.325f, h * 0.255f),
                size = Size(w * 0.35f, h * 0.42f),
            )
            drawCircle(Color(0xFF2A3A44), radius = w * 0.017f, center = Offset(cx - w * 0.068f, h * 0.435f))
            drawCircle(Color(0xFF2A3A44), radius = w * 0.017f, center = Offset(cx + w * 0.068f, h * 0.435f))
        }
    }
}

// --- 6. welcome ---------------------------------------------------------------

/** The last beat: name, confetti, and one button into the app. */
@Composable
private fun WelcomeStep(name: String, onFinish: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Confetti(Modifier.fillMaxSize())
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            MemmuMascot(
                mood = MemmuMood.CELEBRATING,
                size = 156.dp,
                contentDescription = "MEMMU celebrating",
            )
            Text(
                text = "Welcome $name,\nready to start?",
                style = MaterialTheme.typography.headlineLarge,
                color = Ink,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 22.dp),
            )
            Text(
                text = "Your first ayah is waiting.",
                style = MaterialTheme.typography.bodyLarge,
                color = InkSoft,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 10.dp),
            )
            PrimaryAction(
                text = "Begin",
                onClick = onFinish,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 38.dp),
            )
        }
    }
}

// --- the shared action --------------------------------------------------------

/** A primary button that visibly gives under the finger. */
@Composable
private fun PrimaryAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.95f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "actionPress",
    )

    Button(
        onClick = onClick,
        interactionSource = interaction,
        colors = ButtonDefaults.buttonColors(
            containerColor = Primary,
            contentColor = OnPrimary,
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = modifier
            .height(54.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        Text(text, fontWeight = FontWeight.SemiBold)
    }
}

// --- confetti -----------------------------------------------------------------

private class Confetto(
    val x: Float,
    val y0: Float,
    val speed: Float,
    val width: Float,
    val height: Float,
    val spin: Float,
    val color: Color,
)

/** Slow, sparse confetti: celebration, not a casino. */
@Composable
private fun Confetti(modifier: Modifier = Modifier) {
    val colors = listOf(Gold, GoldBright, Primary, PrimaryMid, CorrectGreen)
    val pieces = remember(colors) {
        val random = Random(11)
        List(46) { index ->
            Confetto(
                x = random.nextFloat(),
                y0 = random.nextFloat(),
                speed = 0.30f + random.nextFloat() * 0.55f,
                width = 4f + random.nextFloat() * 4f,
                height = 7f + random.nextFloat() * 7f,
                spin = random.nextFloat() * 360f,
                color = colors[index % colors.size],
            )
        }
    }
    val transition = rememberInfiniteTransition(label = "confetti")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6_000, easing = LinearEasing),
        ),
        label = "confettiFall",
    )

    Canvas(modifier) {
        pieces.forEach { piece ->
            val y = ((piece.y0 + progress * piece.speed) % 1.15f) * size.height
            val x = piece.x * size.width
            rotate(piece.spin + progress * 220f, pivot = Offset(x, y)) {
                drawRect(
                    color = piece.color.copy(alpha = 0.75f),
                    topLeft = Offset(x, y),
                    size = Size(piece.width.dp.toPx(), piece.height.dp.toPx()),
                )
            }
        }
    }
}
