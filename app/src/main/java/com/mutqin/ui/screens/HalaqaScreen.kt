package com.mutqin.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.dp
import com.mutqin.core.ajr.AJR_PER_AYAH
import com.mutqin.core.ajr.weekEnd
import com.mutqin.core.ajr.weekStart
import com.mutqin.core.hifz.localDateKey
import com.mutqin.core.quran.bundledSurahs
import com.mutqin.core.quran.surahById
import com.mutqin.data.StoreHolder
import com.mutqin.data.halaqa.HalaqaApi
import com.mutqin.data.halaqa.HalaqaAudio
import com.mutqin.data.halaqa.HalaqaAudioQueue
import com.mutqin.data.halaqa.HalaqaCache
import com.mutqin.data.halaqa.HalaqaCircle
import com.mutqin.data.halaqa.HalaqaDeepLink
import com.mutqin.data.halaqa.HalaqaDetail
import com.mutqin.data.halaqa.HalaqaInvite
import com.mutqin.data.halaqa.HalaqaNote
import com.mutqin.data.halaqa.HalaqaResult
import com.mutqin.data.halaqa.HalaqaSession
import com.mutqin.data.halaqa.HalaqaSitting
import com.mutqin.data.halaqa.HalaqaSummary
import com.mutqin.data.halaqa.HalaqaSync
import com.mutqin.data.halaqa.HalaqaWeekRow
import com.mutqin.data.halaqa.rememberOnlineState
import com.mutqin.ui.components.AppCard
import com.mutqin.ui.components.AppChip
import com.mutqin.ui.components.PageScaffold
import com.mutqin.ui.components.PillShape
import com.mutqin.ui.components.ProgressBar
import com.mutqin.ui.theme.CorrectGreen
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.Ink
import com.mutqin.ui.theme.InkFaint
import com.mutqin.ui.theme.InkSoft
import com.mutqin.ui.theme.OnPrimary
import com.mutqin.ui.theme.Primary
import com.mutqin.ui.theme.PrimarySoft
import com.mutqin.ui.theme.WrongRed
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SURAH_NAMES = bundledSurahs.associateBy { it.id }

/**
 * **Halaqa**: circles, sittings and the creator's view.
 *
 * The tab is deliberately two screens in one: a signed-out learner gets a real
 * account form, and a signed-in one gets their circles. Hiding the form behind a
 * "sign in" button would add a navigation step to the only way in, and showing a
 * fake circle list (as the previous preview did) teaches the learner that the
 * tab is not real.
 *
 * ## What leaves the phone
 *
 * Only the ayah-level result: surah, ayah, score, passed. Audio and transcripts
 * stay on the device. The backend schema has nowhere to put them, and the
 * queue in [HalaqaSync] stores the same three fields, so this is a property of
 * the design rather than a promise in a dialog.
 */
@Composable
fun HalaqaScreen(onAccount: () -> Unit) {
    val context = LocalContext.current
    val session = remember { HalaqaSession.get(context) }
    val api = remember(session) { HalaqaApi(session) }
    val scope = rememberCoroutineScope()

    var circles by remember { mutableStateOf<List<HalaqaSummary>?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var openCircle by remember { mutableStateOf<HalaqaSummary?>(null) }
    var showCreate by remember { mutableStateOf(false) }
    var showJoin by remember { mutableStateOf(false) }
    var joinInitial by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf<String?>(null) }
    var pendingSync by remember { mutableIntStateOf(0) }
    var syncTick by remember { mutableIntStateOf(0) }

    val signedIn = session.user != null
    val online = rememberOnlineState()

    suspend fun loadCircles() {
        if (!signedIn) {
            circles = null
            return
        }
        refreshing = true
        loadError = null
        try {
            circles = api.listCircles()
            // Keep the last successful answer. Halaqa is read on trains and in
            // basements, and a cold open with no signal used to show an error
            // with no way into a circle the learner had already joined.
            circles?.let { HalaqaCache.saveCircles(context, it) }
            pendingSync = HalaqaSync.pendingCount(context)
        } catch (e: Exception) {
            val cached = HalaqaCache.circles(context)
            if (cached != null) {
                circles = cached
                loadError = null
            } else {
                loadError = e.message ?: "Could not load your circles."
            }
        } finally {
            refreshing = false
        }
    }

    LaunchedEffect(session.user?.id) {
        if (signedIn) {
            loadCircles()
        } else {
            circles = null
            openCircle = null
        }
    }

    // A connection came back, or the screen opened with one. Push what was
    // written offline and reload the open circle once the queue has drained:
    // "Online" is a claim about the queue, not just about the radio.
    LaunchedEffect(signedIn, online) {
        if (!signedIn || !online) return@LaunchedEffect
        HalaqaSync.flushNow(context)
        HalaqaAudioQueue.flushNow(context)
        pendingSync = HalaqaSync.pendingCount(context)
        syncTick++
        // Re-read after the queue drains: a recording made offline is only
        // visible in the circle once it has been sent, and the learner who just
        // came back online is looking at this screen.
        loadCircles()
    }

    // A `mutqin://halaqa/join` link stays parked until there is a session, so a
    // new learner can onboard, sign up and still redeem the invitation. The code
    // is only consumed once the join dialog can actually open.
    val deepCode = HalaqaDeepLink.pendingCode
    LaunchedEffect(signedIn, deepCode) {
        if (signedIn && deepCode != null) {
            joinInitial = deepCode
            showJoin = true
            HalaqaDeepLink.consume()
        }
    }

    PageScaffold(
        title = "Halaqa",
        subtitle = when {
            !signedIn -> "Learn together"
            openCircle != null -> "Circle"
            else -> circles?.let { "${it.size} circle${if (it.size == 1) "" else "s"}" }
                ?: "Learn together"
        },
        headerAccessory = {
            when {
                openCircle != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    HalaqaConnectionPill(online)
                    IconButton(onClick = { openCircle = null }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to circles",
                            tint = Primary,
                        )
                    }
                }

                signedIn -> Row(verticalAlignment = Alignment.CenterVertically) {
                    HalaqaConnectionPill(online)
                    TextButton(onClick = onAccount) {
                        Text("Account", color = Primary)
                    }
                }
            }
        },
    ) {
        when {
            !session.configured -> NotConfiguredPanel()
            !signedIn -> HalaqaSignInPanel(
                pendingCode = deepCode,
                onOpenAccount = onAccount,
            )

            circles == null -> LoadingPanel(
                error = loadError,
                onRetry = { scope.launch { loadCircles() } },
            )

            openCircle != null -> CircleDetailView(
                summary = openCircle!!,
                api = api,
                session = session,
                online = online,
                syncTick = syncTick,
                onBack = {
                    openCircle = null
                    scope.launch { loadCircles() }
                },
                onLeft = {
                    openCircle = null
                    notice = "You left the circle."
                    scope.launch { loadCircles() }
                },
                onNotice = { notice = it },
            )

            else -> CircleListView(
                circles = circles.orEmpty(),
                refreshing = refreshing,
                error = loadError,
                notice = notice,
                online = online,
                pendingSync = pendingSync,
                onRefresh = { scope.launch { loadCircles() } },
                onSync = {
                    scope.launch {
                        HalaqaSync.flushNow(context)
                        HalaqaAudioQueue.flushNow(context)
                        pendingSync = HalaqaSync.pendingCount(context)
                        notice = if (pendingSync == 0) {
                            "Results synced."
                        } else {
                            "$pendingSync result${if (pendingSync == 1) "" else "s"} still waiting."
                        }
                    }
                },
                onOpen = { openCircle = it },
                onCreate = { showCreate = true },
                onJoin = {
                    joinInitial = ""
                    showJoin = true
                },
                onDismissNotice = { notice = null },
            )
        }
    }

    if (showCreate) {
        CreateCircleDialog(
            api = api,
            onDismiss = { showCreate = false },
            onCreated = { circle ->
                showCreate = false
                scope.launch {
                    notice = "Created ${circle.name}."
                    openCircle = HalaqaSummary(
                        id = circle.id,
                        name = circle.name,
                        role = "member",
                        memberCount = 1,
                        nextSitting = null,
                        isCreator = true,
                    )
                    loadCircles()
                }
            },
        )
    }

    if (showJoin) {
        JoinCircleDialog(
            api = api,
            initialCode = joinInitial,
            onDismiss = { showJoin = false },
            onJoined = { id, code ->
                showJoin = false
                notice = "Joined with code $code."
                openCircle = HalaqaSummary(
                    id = id,
                    name = "Circle",
                    role = "member",
                    memberCount = 0,
                    nextSitting = null,
                )
                scope.launch { loadCircles() }
            },
        )
    }
}

// --- signed out ---------------------------------------------------------------

@Composable
private fun NotConfiguredPanel() {
    Column(Modifier.fillMaxSize()) {
        AppCard(container = PrimarySoft) {
            Column {
                Text(
                    text = "Halaqa needs its project keys",
                    style = MaterialTheme.typography.titleMedium,
                    color = Primary,
                )
                Text(
                    text = "This build has no MUTQIN_SUPABASE_URL or anon key. Add both " +
                        "to local.properties and rebuild; the circles cannot work without " +
                        "a project to hold them.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSoft,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

/**
 * Halaqa without an account.
 *
 * The sign-in form used to live here, which made the account look like a Halaqa
 * feature and left the rest of the app with no way to reach it. Auth is one page
 * now, in Account; this panel says so and points there, without pretending the
 * circle can work without it.
 */
@Composable
private fun HalaqaSignInPanel(pendingCode: String?, onOpenAccount: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        AppCard(container = PrimarySoft) {
            Column {
                Text(
                    text = "Sign in to join a circle",
                    style = MaterialTheme.typography.titleMedium,
                    color = Primary,
                )
                Text(
                    text = "Your account is app-wide, so it lives in Account rather than " +
                        "here. The Quran, memorisation and grading work without it; a circle " +
                        "needs it because the circle's creator has to know who passed what.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSoft,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (pendingCode != null) {
                    Text(
                        text = "Invite $pendingCode is waiting. Sign in and it will be " +
                            "applied automatically.",
                        style = MaterialTheme.typography.labelMedium,
                        color = Gold,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
                Button(
                    onClick = onOpenAccount,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Primary,
                        contentColor = OnPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp)
                        .height(48.dp),
                ) {
                    Text("Open Account")
                }
            }
        }
        Text(
            text = "Your account is the same one Halaqa uses on every device. Nothing " +
                "about your recitation leaves the phone unless you upload it.",
            style = MaterialTheme.typography.labelSmall,
            color = InkFaint,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp),
        )
    }
}

// --- circle list --------------------------------------------------------------

@Composable
private fun CircleListView(
    circles: List<HalaqaSummary>,
    refreshing: Boolean,
    error: String?,
    notice: String?,
    online: Boolean,
    pendingSync: Int,
    onRefresh: () -> Unit,
    onSync: () -> Unit,
    onOpen: (HalaqaSummary) -> Unit,
    onCreate: () -> Unit,
    onJoin: () -> Unit,
    onDismissNotice: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 16.dp, bottom = LIST_BOTTOM_PADDING),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (notice != null) {
            item {
                AppCard(container = PrimarySoft) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = notice,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Primary,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onDismissNotice) {
                            Text("OK", color = Primary)
                        }
                    }
                }
            }
        }

        if (!online) {
            item {
                AppCard(container = PrimarySoft) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Offline",
                                style = MaterialTheme.typography.titleMedium,
                                color = Gold,
                            )
                            Text(
                                text = "You can still read the portion and record your " +
                                    "ayah. Results and recordings are saved on this phone " +
                                    "and send when the connection returns.",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkSoft,
                            )
                        }
                    }
                }
            }
        }

        if (pendingSync > 0) {
            item {
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "$pendingSync result${if (pendingSync == 1) "" else "s"} " +
                                    "waiting to sync",
                                style = MaterialTheme.typography.titleMedium,
                                color = Ink,
                            )
                            Text(
                                text = "Saved on this phone. Nothing is lost while offline.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkSoft,
                            )
                        }
                        TextButton(onClick = onSync, enabled = online) {
                            Text(
                                text = if (online) "Sync now" else "Waiting",
                                color = if (online) Primary else InkFaint,
                            )
                        }
                    }
                }
            }
        }

        if (error != null) {
            item {
                AppCard {
                    Column {
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodyMedium,
                            color = WrongRed,
                        )
                        TextButton(onClick = onRefresh) {
                            Text("Try again", color = Primary)
                        }
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onCreate,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Primary,
                        contentColor = OnPrimary,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Create", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onJoin,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                ) {
                    Icon(
                        Icons.Filled.PersonAdd,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = Primary,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Join", color = Primary, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        if (circles.isEmpty()) {
            item {
                AppCard(container = PrimarySoft) {
                    Column {
                        Text(
                            text = "No circles yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = Primary,
                        )
                        Text(
                            text = "A circle creator shares a short code. " +
                                "You join once; the portion, the sitting and the creator's " +
                                "notes stay in one place.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSoft,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
        } else {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "YOUR CIRCLES",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkFaint,
                        modifier = Modifier.weight(1f),
                    )
                    if (refreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Primary,
                        )
                    } else {
                        IconButton(onClick = onRefresh, modifier = Modifier.size(32.dp)) {
                            Icon(
                                Icons.Filled.Refresh,
                                contentDescription = "Refresh circles",
                                tint = InkSoft,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            items(circles, key = { it.id }) { circle ->
                CircleSummaryCard(circle = circle, onClick = { onOpen(circle) })
            }
        }
    }
}

@Composable
private fun CircleSummaryCard(circle: HalaqaSummary, onClick: () -> Unit) {
    AppCard(onClick = onClick) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(PillShape)
                        .background(Gold.copy(alpha = 0.16f))
                        .border(1.dp, Gold.copy(alpha = 0.55f), PillShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Groups,
                        contentDescription = null,
                        tint = Gold,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = circle.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = Ink,
                        maxLines = 1,
                    )
                    Text(
                        text = buildString {
                            append("${circle.memberCount} ")
                            append(if (circle.memberCount == 1) "person" else "people")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSoft,
                    )
                }
                if (circle.isCreator) CreatorPill()
            }

            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = Gold.copy(alpha = 0.25f))
            Spacer(Modifier.height(10.dp))

            val next = circle.nextSitting
            if (next == null) {
                Text(
                    text = "No sitting scheduled",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkFaint,
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Event,
                        contentDescription = null,
                        tint = Gold,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${next.title} · ${prettyDate(next.dueOn)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Ink,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    text = portionLabel(next),
                    style = MaterialTheme.typography.labelSmall,
                    color = InkFaint,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun CreatorPill() {
    Box(
        modifier = Modifier
            .clip(PillShape)
            .background(Gold.copy(alpha = 0.18f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = "Creator",
            style = MaterialTheme.typography.labelSmall,
            color = Gold,
        )
    }
}

/**
 * The connection, in the header, wherever the learner is in Halaqa.
 *
 * Offline is a normal state here, not an error: the page, the portion and the
 * recorder all work, and the queue is durable. The pill says which one is true
 * so the learner is not left guessing whether "Send" reached the circle.
 */
@Composable
private fun HalaqaConnectionPill(online: Boolean) {
    val tint = if (online) CorrectGreen else Gold
    Row(
        modifier = Modifier
            .clip(PillShape)
            .background(tint.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(tint),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = if (online) "Online" else "Offline",
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

// --- circle detail ------------------------------------------------------------

@Composable
private fun CircleDetailView(
    summary: HalaqaSummary,
    api: HalaqaApi,
    session: HalaqaSession,
    online: Boolean,
    syncTick: Int,
    onBack: () -> Unit,
    onLeft: () -> Unit,
    onNotice: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // One player for the whole circle: two recordings should never be able to
    // play at once, and a row that scrolls away must not dispose the player
    // under a clip that is still audible.
    val clip = rememberClipPlayer()
    var detail by remember(summary.id) { mutableStateOf<HalaqaDetail?>(null) }
    var week by remember(summary.id) { mutableStateOf<List<HalaqaWeekRow>>(emptyList()) }
    var recordings by remember(summary.id) { mutableStateOf<List<HalaqaAudio>>(emptyList()) }
    var error by remember(summary.id) { mutableStateOf<String?>(null) }
    var offline by remember(summary.id) { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var showSitting by remember { mutableStateOf(false) }
    var showNote by remember { mutableStateOf(false) }
    var showInvite by remember { mutableStateOf(false) }
    var showLeave by remember { mutableStateOf(false) }
    var reciting by remember { mutableStateOf<HalaqaSitting?>(null) }
    var marking by remember { mutableStateOf<HalaqaAudio?>(null) }
    var pendingAudio by remember { mutableIntStateOf(0) }

    suspend fun load() {
        error = null
        // Local and network-independent: a cold open while offline still has to
        // show the recordings that are already waiting, not zero.
        pendingAudio = HalaqaAudioQueue.pending(context).count { it.halaqahId == summary.id }
        try {
            val fresh = api.circle(summary.id)
            detail = fresh
            HalaqaCache.saveDetail(context, fresh)
            offline = false
        } catch (e: Exception) {
            // A failed refresh must not blank a circle that is already on
            // screen; only a cold open falls back to the cache.
            if (detail == null) {
                val cached = HalaqaCache.detail(context, summary.id)
                if (cached != null) {
                    detail = cached
                    offline = true
                } else {
                    error = e.message ?: "Could not load this circle."
                }
            }
            return
        }
        // A second call, and deliberately allowed to fail: a project that has
        // not had 0003 applied still opens, just without a leaderboard. Killing
        // the whole circle for a missing scoreboard would be the wrong trade.
        week = runCatching {
            api.weekLeaderboard(summary.id, weekStart(localDateKey()))
        }.getOrDefault(emptyList())
        // Audio lives in 0004. A project that has not applied it opens exactly
        // as before, without the recordings section.
        recordings = runCatching { api.audio(summary.id) }.getOrDefault(emptyList())
    }

    LaunchedEffect(summary.id, reloadKey, syncTick) { load() }

    val circle = detail
    if (circle == null) {
        LoadingPanel(error = error, onRetry = { scope.launch { load() } })
        return
    }

    val isCreator = circle.isCreator
    val notesByAuthor = circle.members.associateBy { it.userId }

    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 16.dp, bottom = LIST_BOTTOM_PADDING),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            AppCard(container = PrimarySoft) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = circle.circle.name,
                                style = MaterialTheme.typography.headlineSmall,
                                color = Primary,
                            )
                            Text(
                                text = "${circle.circle.timezone} · " +
                                    "${circle.members.size} " +
                                    if (circle.members.size == 1) "person" else "people",
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkSoft,
                            )
                        }
                        if (circle.isCreator) CreatorPill()
                    }

                    Spacer(Modifier.height(12.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isCreator) {
                            Button(
                                onClick = { showInvite = true },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Primary,
                                    contentColor = OnPrimary,
                                ),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    Icons.Filled.PersonAdd,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Invite")
                            }
                            OutlinedButton(
                                onClick = { showSitting = true },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    Icons.Filled.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = Primary,
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Sitting", color = Primary)
                            }
                        } else {
                            OutlinedButton(
                                onClick = { showLeave = true },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Leave circle", color = WrongRed)
                            }
                        }
                    }

                    if (isCreator) {
                        TextButton(onClick = { showLeave = true }) {
                            Text("Leave circle", color = WrongRed)
                        }
                    }
                }
            }
        }

        if (!online || offline) {
            item {
                AppCard(container = PrimarySoft) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (offline) {
                                    "Offline — showing your last sync"
                                } else {
                                    "Offline"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = Primary,
                            )
                            Text(
                                text = "You can still read the portion and record your " +
                                    "ayah. Everything sends when you are back online.",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkSoft,
                            )
                        }
                        TextButton(onClick = { scope.launch { load() } }, enabled = online) {
                            Text(
                                text = if (online) "Retry" else "Waiting",
                                color = if (online) Primary else InkFaint,
                            )
                        }
                    }
                }
            }
        }

        if (pendingAudio > 0) {
            item {
                AppCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "$pendingAudio recording${if (pendingAudio == 1) "" else "s"} " +
                                    "waiting to send",
                                style = MaterialTheme.typography.titleMedium,
                                color = Ink,
                            )
                            Text(
                                text = "Saved on this phone. Nothing is lost while offline.",
                                style = MaterialTheme.typography.bodySmall,
                                color = InkSoft,
                            )
                        }
                        TextButton(
                            onClick = {
                                scope.launch {
                                    HalaqaAudioQueue.flushNow(context)
                                    pendingAudio = HalaqaAudioQueue.pending(context)
                                        .count { it.halaqahId == summary.id }
                                    reloadKey++
                                }
                            },
                            enabled = online,
                        ) {
                            Text(
                                text = if (online) "Send now" else "Waiting",
                                color = if (online) Primary else InkFaint,
                            )
                        }
                    }
                }
            }
        }

        item {
            SectionLabel("MEMBERS")
        }

        items(circle.members, key = { it.userId }) { member ->
            val progress = circle.progress.firstOrNull { it.userId == member.userId }
            MemberRow(
                name = member.displayName,
                passed = progress?.ayatPassed ?: 0,
                graded = progress?.ayatDone ?: 0,
                lastUpdated = progress?.lastUpdated,
            )
        }

        item {
            SectionLabel("THIS WEEK")
        }

        item {
            WeekBoardCard(
                rows = week,
                myUserId = session.user?.id,
                weekLabel = "${prettyDate(weekStart(localDateKey()))} – " +
                    prettyDate(weekEnd(localDateKey())),
            )
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("SITTINGS", Modifier.weight(1f))
                if (isCreator) {
                    TextButton(onClick = { showSitting = true }) {
                        Text("Add", color = Primary)
                    }
                }
            }
        }

        if (circle.sittings.isEmpty()) {
            item {
                AppCard {
                    Text(
                        text = if (isCreator) {
                            "No sitting yet. Add the portion and the due date; members will " +
                                "see it here and their credits will attach to it."
                        } else {
                            "The circle creator has not scheduled a sitting yet."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSoft,
                    )
                }
            }
        } else {
            items(circle.sittings, key = { it.id }) { sitting ->
                SittingCard(
                    sitting = sitting,
                    myResults = circle.myResults.filter { it.sittingId == sitting.id },
                    myRecordings = recordings.count {
                        it.sittingId == sitting.id && it.userId == session.user?.id
                    },
                    onRecite = {
                        reciting = sitting
                    },
                )
            }
        }

        if (recordings.isNotEmpty()) {
            item {
                SectionLabel("RECORDINGS")
            }
            items(recordings, key = { it.id }) { audio ->
                AudioRow(
                    audio = audio,
                    memberName = notesByAuthor[audio.userId]?.displayName ?: "Learner",
                    canDelete = isCreator || audio.userId == session.user?.id,
                    canMark = isCreator && audio.userId != session.user?.id,
                    api = api,
                    clip = clip,
                    onMark = { marking = audio },
                    onDeleted = {
                        recordings = recordings.filterNot { it.id == audio.id }
                        onNotice("Recording deleted.")
                    },
                )
            }
        }

        if (isCreator && circle.sittings.isNotEmpty()) {
            item {
                SectionLabel("AYAH RESULTS")
            }

            val membersWithResults = circle.members.map { member ->
                member to circle.allResults.filter { it.userId == member.userId }
            }.filter { it.second.isNotEmpty() }

            if (membersWithResults.isEmpty()) {
                item {
                    AppCard {
                        Text(
                            text = "No ayah results yet. Members' credits appear here as " +
                                "their phones sync, one row per ayah.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSoft,
                        )
                    }
                }
            } else {
                items(membersWithResults, key = { it.first.userId }) { (member, results) ->
                    MemberResultsCard(
                        memberName = member.displayName,
                        results = results,
                        sittings = circle.sittings,
                    )
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("NOTES", Modifier.weight(1f))
                if (isCreator) {
                    TextButton(onClick = { showNote = true }) {
                        Text("Write", color = Primary)
                    }
                }
            }
        }

        if (circle.notes.isEmpty()) {
            item {
                AppCard {
                    Text(
                        text = if (isCreator) {
                            "No notes yet. A circle-wide note reaches everyone; a member " +
                                "note is private to that person."
                        } else {
                            "No notes for you yet."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSoft,
                    )
                }
            }
        } else {
            items(circle.notes, key = { it.id }) { note ->
                NoteCard(
                    note = note,
                    authorName = notesByAuthor[note.authorId]?.displayName ?: "Creator",
                    memberName = note.memberId?.let { notesByAuthor[it]?.displayName },
                )
            }
        }

        if (isCreator && circle.invites.isNotEmpty()) {
            item {
                SectionLabel("ACTIVE INVITES")
            }
            items(circle.invites, key = { it.id }) { invite ->
                InviteRow(
                    invite = invite,
                    onCopy = {
                        copyToClipboard(context, invite.code)
                        onNotice("Code ${invite.code} copied.")
                    },
                    onShare = { shareInvite(context, invite.code) },
                    onRevoke = {
                        if (busy) return@InviteRow
                        busy = true
                        scope.launch {
                            try {
                                api.revokeInvite(invite.id)
                                reloadKey++
                            } catch (e: Exception) {
                                error = e.message
                            } finally {
                                busy = false
                            }
                        }
                    },
                )
            }
        }

        if (error != null) {
            item {
                Text(
                    text = error.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = WrongRed,
                )
            }
        }

        if (busy) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = Primary,
                    )
                }
            }
        }

        item {
            Text(
                text = "Your results sync on their own. A verse recording is only sent " +
                    "when you tap Send, is heard by you and the circle's creator, and " +
                    "is kept until you or the circle's creator deletes it.",
                style = MaterialTheme.typography.labelSmall,
                color = InkFaint,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            )
        }
    }

    if (showSitting) {
        AddSittingDialog(
            api = api,
            halaqahId = circle.circle.id,
            onDismiss = { showSitting = false },
            onSaved = {
                showSitting = false
                onNotice("Sitting added.")
                reloadKey++
            },
        )
    }

    if (showNote) {
        AddNoteDialog(
            api = api,
            halaqahId = circle.circle.id,
            members = circle.members,
            onDismiss = { showNote = false },
            onSaved = {
                showNote = false
                onNotice("Note saved.")
                reloadKey++
            },
        )
    }

    if (showInvite) {
        InviteDialog(
            api = api,
            halaqahId = circle.circle.id,
            onDismiss = { showInvite = false },
            onCreated = { reloadKey++ },
            onNotice = onNotice,
        )
    }

    val recitingNow = reciting
    if (recitingNow != null) {
        // Full screen, over the navigation bar. A learner reciting a page to the
        // halaqa should see the page and nothing else; hosting it in a full-bleed
        // Dialog does that without a second destination (and without the Halaqa
        // header showing underneath it).
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
            ),
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
            ) {
                HalaqaReciteScreen(
                    sitting = recitingNow,
                    onDismiss = { reciting = null },
                    onQueued = {
                        pendingAudio = HalaqaAudioQueue.pending(context).count {
                            it.halaqahId == circle.circle.id
                        }
                        onNotice("Recording saved. It sends when you are online.")
                        reloadKey++
                    },
                )
            }
        }
    }

    val markingNow = marking
    if (markingNow != null) {
        HalaqaMarkingScreen(
            audio = markingNow,
            memberName = notesByAuthor[markingNow.userId]?.displayName ?: "Learner",
            sittingTitle = circle.sittings.firstOrNull { it.id == markingNow.sittingId }
                ?.title ?: "Recording",
            halaqahId = circle.circle.id,
            api = api,
            onBack = { marking = null },
            onNotice = onNotice,
        )
    }
    }

    if (showLeave) {
        AlertDialog(
            onDismissRequest = { showLeave = false },
            title = { Text("Leave ${circle.circle.name}?", color = Ink) },
            text = {
                Text(
                    text = "Your results stay with the circle's sittings. You can rejoin " +
                        "with a new invite code.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSoft,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showLeave = false
                    if (busy) return@TextButton
                    busy = true
                    scope.launch {
                        try {
                            api.leave(circle.circle.id)
                            onLeft()
                        } catch (e: Exception) {
                            error = e.message
                            busy = false
                        }
                    }
                }) {
                    Text("Leave", color = WrongRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLeave = false }) {
                    Text("Stay", color = Primary)
                }
            },
        )
    }
}

/**
 * The circle's week, ranked by ayat that passed a graded attempt.
 *
 * Ranks are dense — two members on 5 ayat are both second, not second and
 * third — because the board is answering "who did the most work this week", not
 * "who won a race". The learner's own row is tinted; the pupils who need it most
 * are the ones scanning for their own name.
 */
@Composable
private fun WeekBoardCard(
    rows: List<HalaqaWeekRow>,
    myUserId: String?,
    weekLabel: String,
) {
    val total = rows.sumOf { it.ayat }
    AppCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = weekLabel,
                style = MaterialTheme.typography.labelSmall,
                color = InkFaint,
            )
            if (total == 0) {
                Text(
                    text = "No ayah has passed a graded attempt this week yet. The first " +
                        "one starts the board.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSoft,
                )
            } else {
                rows.forEachIndexed { index, row ->
                    val rank = rows.take(index).count { it.ayat > row.ayat } + 1
                    WeekBoardRow(rank = rank, row = row, mine = row.userId == myUserId)
                }
                Text(
                    text = "Ayahs that passed a graded attempt, Monday to Sunday. " +
                        "10 Ajr each.",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkFaint,
                )
            }
        }
    }
}

@Composable
private fun WeekBoardRow(rank: Int, row: HalaqaWeekRow, mine: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (mine) PrimarySoft else Color.Transparent)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$rank",
            style = MaterialTheme.typography.titleMedium,
            color = if (rank == 1) Gold else InkFaint,
            modifier = Modifier.width(24.dp),
        )
        Text(
            text = if (mine) "${row.displayName} (you)" else row.displayName,
            style = MaterialTheme.typography.bodyMedium,
            color = Ink,
            fontWeight = if (mine) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f),
        )
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = if (row.ayat == 1) "1 ayah" else "${row.ayat} ayat",
                style = MaterialTheme.typography.bodyMedium,
                color = Primary,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "${row.ayat * AJR_PER_AYAH} Ajr",
                style = MaterialTheme.typography.labelSmall,
                color = InkFaint,
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = InkFaint,
        modifier = modifier.padding(top = 4.dp, start = 4.dp),
    )
}

@Composable
private fun MemberRow(
    name: String,
    passed: Int,
    graded: Int,
    lastUpdated: String?,
) {
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(name)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleMedium,
                        color = Ink,
                        maxLines = 1,
                    )
                }
                Text(
                    text = "$passed passed · $graded graded" +
                        (lastUpdated?.let { " · ${prettyDate(it)}" } ?: ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = InkSoft,
                )
                Spacer(Modifier.height(6.dp))
                ProgressBar(
                    progress = if (graded == 0) 0f else passed.toFloat() / graded,
                    height = 5.dp,
                    progressColor = CorrectGreen,
                )
            }
        }
    }
}

@Composable
private fun SittingCard(
    sitting: HalaqaSitting,
    myResults: List<HalaqaResult>,
    myRecordings: Int,
    onRecite: (() -> Unit)?,
) {
    val passed = myResults.count { it.passed }
    val graded = myResults.size
    AppCard {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Event,
                    contentDescription = null,
                    tint = Gold,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = sitting.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = Ink,
                    )
                    Text(
                        text = "Due ${prettyDate(sitting.dueOn)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkFaint,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = portionLabel(sitting),
                style = MaterialTheme.typography.bodyMedium,
                color = Primary,
            )

            sitting.note?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSoft,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            if (graded > 0) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "You passed $passed of $graded ayat",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (passed == graded) CorrectGreen else InkSoft,
                )
                Spacer(Modifier.height(5.dp))
                ProgressBar(
                    progress = passed.toFloat() / graded,
                    height = 6.dp,
                    progressColor = if (passed == graded) CorrectGreen else Primary,
                )
            } else {
                Text(
                    text = "No results synced for this sitting yet.",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkFaint,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (myRecordings == 0) {
                        "No verse recording sent to the circle creator."
                    } else {
                        "$myRecordings verse recording${if (myRecordings == 1) "" else "s"} sent."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = InkFaint,
                    modifier = Modifier.weight(1f),
                )
                if (onRecite != null) {
                    TextButton(onClick = onRecite) {
                        Icon(
                            Icons.Filled.Mic,
                            contentDescription = null,
                            tint = Primary,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("Recite", color = Primary)
                    }
                }
            }
        }
    }
}

/**
 * One verse recording, playable in place.
 *
 * ## Why playback is not eager
 *
 * The bucket is private, so a URL has to be signed before it can play, and a
 * signed URL expires. Asking for all of them when the circle opens would burn a
 * request per recording for files nobody has pressed play on yet — and on a
 * circle that meets weekly, most of them. The URL is fetched on the first tap
 * and cached for the life of the row; a stale one only fails after an hour, and
 * by then the row has been re-read anyway.
 *
 * ## Who sees what
 *
 * RLS already decides the list. This row only decides whether the delete
 * affordance is offered, and it mirrors the same rule the database enforces:
 * your own recording, or a teacher of the circle.
 */
@Composable
private fun AudioRow(
    audio: HalaqaAudio,
    memberName: String,
    canDelete: Boolean,
    canMark: Boolean,
    api: HalaqaApi,
    clip: ClipPlayer,
    onMark: () -> Unit,
    onDeleted: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var url by remember(audio.id) { mutableStateOf<String?>(null) }
    var signing by remember(audio.id) { mutableStateOf(false) }
    var error by remember(audio.id) { mutableStateOf<String?>(null) }
    var confirmDelete by remember(audio.id) { mutableStateOf(false) }

    val key = "audio-${audio.id}"
    val playing = clip.playing == key

    val play = {
        val ready = url
        if (ready != null) {
            clip.toggle(key, ready)
        } else if (!signing) {
            signing = true
            error = null
            scope.launch {
                try {
                    val signed = api.signedAudioUrl(audio.objectPath)
                    url = signed
                    clip.toggle(key, signed)
                } catch (e: Exception) {
                    error = e.message ?: "Could not open that recording."
                } finally {
                    signing = false
                }
            }
        }
    }

    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = play, enabled = !signing) {
                if (signing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = Primary,
                    )
                } else {
                    Icon(
                        imageVector = if (playing) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                        contentDescription = if (playing) "Stop" else "Listen",
                        tint = Primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = "${surahById(audio.surahId)?.name ?: "Surah"} ${audio.ayah}",
                    style = MaterialTheme.typography.titleMedium,
                    color = Ink,
                )
                Text(
                    text = "$memberName · ${formatClipLength(audio.durationMs)} · " +
                        prettyDay(audio.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = InkFaint,
                )
            }
            if (canMark) {
                TextButton(onClick = onMark) {
                    Text("Mark", color = Primary)
                }
            }
            if (canDelete) {
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "Delete recording",
                        tint = InkFaint,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        error?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = WrongRed,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this recording?", color = Ink) },
            text = {
                Text(
                    text = "It is removed for everyone in the circle, including you. " +
                        "The ayah result stays.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSoft,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    clip.stop()
                    scope.launch {
                        try {
                            api.deleteAudio(audio)
                            onDeleted()
                        } catch (e: Exception) {
                            error = e.message ?: "Could not delete that recording."
                        }
                    }
                }) {
                    Text("Delete", color = WrongRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Keep", color = Primary)
                }
            },
        )
    }
}

/** `83_000` -> `"1:23"`, short enough for a metadata line. */
private fun formatClipLength(ms: Int): String {
    val seconds = (ms / 1_000).coerceAtLeast(0)
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

/** `2026-11-09T18:22:11Z` -> `"9 Nov"`, or blank when the server sent nothing. */
private fun prettyDay(iso: String): String {
    if (iso.isBlank()) return ""
    return runCatching {
        val input = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val output = SimpleDateFormat("d MMM", Locale.US)
        output.format(input.parse(iso.take(10)) ?: Date())
    }.getOrDefault("")
}

/**
 * One member's ayah-level result, grouped by sitting.
 *
 * Deliberately the ayahs, not a percentage: a teacher preparing the next
 * sitting needs to know *which* ayah is weak. The aggregate lives on the member
 * row above; this is the detail behind it.
 *
 * The percentage is the member's best attempt for that ayah (see migration
 * 0002): a retake can raise it and cannot lower it, so this list records what
 * the learner has actually recited, not their most recent slip.
 */
@Composable
private fun MemberResultsCard(
    memberName: String,
    results: List<HalaqaResult>,
    sittings: List<HalaqaSitting>,
) {
    val bySitting = results.groupBy { it.sittingId }
    AppCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = memberName,
                style = MaterialTheme.typography.titleMedium,
                color = Ink,
            )
            bySitting.forEach { (sittingId, rows) ->
                val sitting = sittings.firstOrNull { it.id == sittingId }
                Text(
                    text = sitting?.title ?: "Sitting",
                    style = MaterialTheme.typography.labelMedium,
                    color = Primary,
                    fontWeight = FontWeight.SemiBold,
                )
                val passed = rows.filter { it.passed }.sortedWith(
                    compareBy({ it.surahId }, { it.ayahNumber }),
                )
                val failed = rows.filterNot { it.passed }.sortedWith(
                    compareBy({ it.surahId }, { it.ayahNumber }),
                )
                if (passed.isEmpty()) {
                    Text(
                        text = "No passed ayat yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSoft,
                    )
                } else {
                    Text(
                        text = passed.joinToString(" · ") { result ->
                            "${ayahLabel(result)} ${result.score}%"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSoft,
                    )
                }
                if (failed.isNotEmpty()) {
                    Text(
                        text = "Below 80%: " + failed.joinToString(" · ") { result ->
                            "${ayahLabel(result)} ${result.score}%"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = WrongRed,
                    )
                }
            }
        }
    }
}

@Composable
private fun NoteCard(note: HalaqaNote, authorName: String, memberName: String?) {
    AppCard {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = authorName,
                    style = MaterialTheme.typography.labelMedium,
                    color = Primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = " · ${prettyDate(note.createdAt)}" +
                        if (memberName != null) " · for $memberName" else " · for everyone",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkFaint,
                )
            }
            Text(
                text = note.body,
                style = MaterialTheme.typography.bodyMedium,
                color = Ink,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun InviteRow(
    invite: HalaqaInvite,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onRevoke: () -> Unit,
) {
    AppCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = invite.code,
                    style = MaterialTheme.typography.titleMedium,
                    color = Ink,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = buildString {
                        append("Invite")
                        append(" · ${invite.uses}")
                        append(if (invite.maxUses == null) " used" else "/${invite.maxUses} used")
                        invite.expiresAt?.let { append(" · until ${prettyDate(it)}") }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = InkFaint,
                )
            }
            IconButton(onClick = onCopy) {
                Icon(
                    Icons.Filled.ContentCopy,
                    contentDescription = "Copy code",
                    tint = InkSoft,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(onClick = onShare) {
                Icon(
                    Icons.Filled.Share,
                    contentDescription = "Share invite",
                    tint = Primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            TextButton(onClick = onRevoke) {
                Text("Revoke", color = WrongRed, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

// --- dialogs ------------------------------------------------------------------

@Composable
private fun CreateCircleDialog(
    api: HalaqaApi,
    onDismiss: () -> Unit,
    onCreated: (HalaqaCircle) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Create a circle", color = Ink) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "You will be the circle's creator: you schedule sittings, " +
                        "invite members and grade their recordings.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSoft,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(80) },
                    label = { Text("Circle name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = WrongRed)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && name.trim().length >= 2,
                onClick = {
                    error = null
                    busy = true
                    scope.launch {
                        try {
                            onCreated(api.createCircle(name))
                        } catch (e: Exception) {
                            error = e.message
                        } finally {
                            busy = false
                        }
                    }
                },
            ) {
                Text(if (busy) "Creating…" else "Create", color = Primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text("Cancel", color = InkSoft)
            }
        },
    )
}

@Composable
private fun JoinCircleDialog(
    api: HalaqaApi,
    initialCode: String,
    onDismiss: () -> Unit,
    onJoined: (id: String, code: String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var code by remember(initialCode) { mutableStateOf(initialCode) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Join a circle", color = Ink) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter the circle's invite code. It is 8 characters and " +
                        "looks like ABCD2345.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InkSoft,
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = {
                        code = it.uppercase(Locale.ROOT)
                            .filter { ch -> ch.isLetterOrDigit() }
                            .take(12)
                    },
                    label = { Text("Invite code") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = WrongRed)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && code.length >= 6,
                onClick = {
                    error = null
                    busy = true
                    scope.launch {
                        try {
                            val id = api.join(code)
                            onJoined(id, code)
                        } catch (e: Exception) {
                            error = e.message
                        } finally {
                            busy = false
                        }
                    }
                },
            ) {
                Text(if (busy) "Joining…" else "Join", color = Primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text("Cancel", color = InkSoft)
            }
        },
    )
}

@Composable
private fun InviteDialog(
    api: HalaqaApi,
    halaqahId: String,
    onDismiss: () -> Unit,
    onCreated: () -> Unit,
    onNotice: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Invite to the circle", color = Ink) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (code == null) {
                    Text(
                        text = "Codes expire in 14 days and can be revoked. Anyone with " +
                            "the code joins your circle and sees its sittings and portions.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSoft,
                    )
                } else {
                    Text(
                        text = code!!,
                        style = MaterialTheme.typography.headlineMedium,
                        color = Primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Share the code, or send the link below. The link opens " +
                            "Mutqin straight on the join screen.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSoft,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                copyToClipboard(context, code!!)
                                onNotice("Code ${code!!} copied.")
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                Icons.Filled.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = Primary,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Copy", color = Primary)
                        }
                        Button(
                            onClick = { shareInvite(context, code!!) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Primary,
                                contentColor = OnPrimary,
                            ),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                Icons.Filled.Share,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Share")
                        }
                    }
                }
                error?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = WrongRed)
                }
            }
        },
        confirmButton = {
            if (code == null) {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        error = null
                        busy = true
                        scope.launch {
                            try {
                                code = api.createInvite(halaqahId)
                                onCreated()
                            } catch (e: Exception) {
                                error = e.message
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) {
                    Text(if (busy) "Making…" else "Make code", color = Primary)
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text("Done", color = Primary)
                }
            }
        },
        dismissButton = {
            if (code == null) {
                TextButton(onClick = onDismiss, enabled = !busy) {
                    Text("Cancel", color = InkSoft)
                }
            }
        },
    )
}

@Composable
private fun AddSittingDialog(
    api: HalaqaApi,
    halaqahId: String,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var due by remember { mutableStateOf(HalaqaApi.todayIso()) }
    var startSurah by remember { mutableStateOf("1") }
    var startAyah by remember { mutableStateOf("1") }
    var endSurah by remember { mutableStateOf("1") }
    var endAyah by remember { mutableStateOf("7") }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val startName = SURAH_NAMES[startSurah.toIntOrNull()]?.name
    val endName = SURAH_NAMES[endSurah.toIntOrNull()]?.name

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Add a sitting", color = Ink) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 430.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(120) },
                    label = { Text("Title") },
                    placeholder = { Text("Week 3 · Juz 30") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = due,
                    onValueChange = { due = it.take(10) },
                    label = { Text("Due date (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = "The portion",
                    style = MaterialTheme.typography.labelMedium,
                    color = Ink,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(
                        value = startSurah,
                        onChange = { startSurah = it },
                        label = "Surah",
                        modifier = Modifier.weight(1f),
                    )
                    NumberField(
                        value = startAyah,
                        onChange = { startAyah = it },
                        label = "Ayah",
                        modifier = Modifier.weight(1f),
                    )
                }
                if (startName != null) {
                    Text(
                        text = "Starts in $startName",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkFaint,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(
                        value = endSurah,
                        onChange = { endSurah = it },
                        label = "Surah",
                        modifier = Modifier.weight(1f),
                    )
                    NumberField(
                        value = endAyah,
                        onChange = { endAyah = it },
                        label = "Ayah",
                        modifier = Modifier.weight(1f),
                    )
                }
                if (endName != null) {
                    Text(
                        text = "Ends in $endName",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkFaint,
                    )
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(2000) },
                    label = { Text("Note for members (optional)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = WrongRed)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    error = null
                    val ss = startSurah.toIntOrNull()
                    val sa = startAyah.toIntOrNull()
                    val es = endSurah.toIntOrNull()
                    val ea = endAyah.toIntOrNull()
                    if (ss == null || sa == null || es == null || ea == null) {
                        error = "Enter numbers for the portion."
                        return@TextButton
                    }
                    busy = true
                    scope.launch {
                        try {
                            api.createSitting(
                                halaqahId = halaqahId,
                                title = title,
                                dueOn = due,
                                startSurah = ss,
                                startAyah = sa,
                                endSurah = es,
                                endAyah = ea,
                                note = note,
                            )
                            onSaved()
                        } catch (e: Exception) {
                            error = e.message
                        } finally {
                            busy = false
                        }
                    }
                },
            ) {
                Text(if (busy) "Saving…" else "Save", color = Primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text("Cancel", color = InkSoft)
            }
        },
    )
}

@Composable
private fun AddNoteDialog(
    api: HalaqaApi,
    halaqahId: String,
    members: List<com.mutqin.data.halaqa.HalaqaMember>,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var body by remember { mutableStateOf("") }
    var memberId by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Write a note", color = Ink) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Who is this for?",
                    style = MaterialTheme.typography.labelMedium,
                    color = Ink,
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AppChip(
                        label = "Everyone in the circle",
                        selected = memberId == null,
                        onClick = { memberId = null },
                    )
                    members.forEach { member ->
                        AppChip(
                            label = member.displayName,
                            selected = memberId == member.userId,
                            onClick = { memberId = member.userId },
                        )
                    }
                }
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it.take(2000) },
                    label = { Text("Note") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = WrongRed)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && body.trim().isNotEmpty(),
                onClick = {
                    error = null
                    busy = true
                    scope.launch {
                        try {
                            api.addNote(
                                halaqahId = halaqahId,
                                body = body,
                                memberId = memberId,
                            )
                            onSaved()
                        } catch (e: Exception) {
                            error = e.message
                        } finally {
                            busy = false
                        }
                    }
                },
            ) {
                Text(if (busy) "Saving…" else "Save", color = Primary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text("Cancel", color = InkSoft)
            }
        },
    )
}

@Composable
private fun NumberField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter(Char::isDigit).take(3)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

// --- small pieces -------------------------------------------------------------

@Composable
private fun LoadingPanel(error: String?, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (error == null) {
            CircularProgressIndicator(color = Primary, strokeWidth = 2.dp)
            Text(
                text = "Loading the circle…",
                style = MaterialTheme.typography.bodyMedium,
                color = InkSoft,
                modifier = Modifier.padding(top = 12.dp),
            )
        } else {
            AppCard {
                Column {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = WrongRed,
                    )
                    TextButton(onClick = onRetry) {
                        Text("Try again", color = Primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun Avatar(name: String) {
    val colour = AVATAR_COLOURS[(name.hashCode() and 0x7FFFFFFF) % AVATAR_COLOURS.size]
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(colour),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initials(name),
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

private val AVATAR_COLOURS = listOf(
    Color(0xFF2F6F6B),
    Color(0xFF9A6B2F),
    Color(0xFF5B5B8A),
    Color(0xFF7A4A5E),
    Color(0xFF3F6B45),
)

private fun initials(name: String): String =
    name.trim()
        .split(Regex("\\s+"))
        .filter { it.isNotEmpty() }
        .take(2)
        .mapNotNull { it.firstOrNull()?.uppercaseChar() }
        .joinToString("")
        .ifBlank { "?" }

private fun ayahLabel(result: HalaqaResult): String {
    val name = SURAH_NAMES[result.surahId]?.name ?: "Surah ${result.surahId}"
    return "$name ${result.ayahNumber}"
}

private fun portionLabel(sitting: HalaqaSitting): String {
    val from = SURAH_NAMES[sitting.startSurah]?.name ?: "Surah ${sitting.startSurah}"
    val to = SURAH_NAMES[sitting.endSurah]?.name ?: "Surah ${sitting.endSurah}"
    return if (sitting.startSurah == sitting.endSurah) {
        "$from ${sitting.startAyah}–${sitting.endAyah}"
    } else {
        "$from ${sitting.startAyah} → $to ${sitting.endAyah}"
    }
}

private fun prettyDate(iso: String?): String {
    if (iso.isNullOrBlank()) return "—"
    val day = iso.take(10)
    return runCatching {
        val input = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val output = SimpleDateFormat("d MMM yyyy", Locale.US)
        output.format(input.parse(day) ?: Date())
    }.getOrDefault(day)
}

private fun copyToClipboard(context: Context, code: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Halaqa invite", code))
}

private fun shareInvite(context: Context, code: String) {
    val link = "mutqin://halaqa/join?code=$code"
    val text = "Join my Halaqa on Mutqin: $link"
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "Share Halaqa invite"))
}
