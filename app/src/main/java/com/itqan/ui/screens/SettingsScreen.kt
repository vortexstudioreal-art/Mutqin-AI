package com.itqan.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.itqan.data.StoreHolder
import com.itqan.speech.ItqanModel
import com.itqan.speech.ItqanStatus
import com.itqan.ui.components.PageScaffold
import com.itqan.ui.theme.CorrectGreen
import com.itqan.ui.theme.Gold
import com.itqan.ui.theme.Ink
import com.itqan.ui.theme.InkSoft
import com.itqan.ui.theme.MutedInk
import com.itqan.ui.theme.Primary
import com.itqan.ui.theme.WrongRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

@Composable
fun SpeechEngineScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { StoreHolder.state(context) }
    var progress by remember { mutableStateOf<ItqanModel.Progress>(ItqanModel.Progress.Idle) }
    var installed by remember { mutableStateOf(ItqanModel.isInstalled(context)) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var paused by remember { mutableStateOf(false) }

    // Zero-data install: the learner copies the model over USB and picks it
    // here. 99 MB over a metered connection is a real cost; over a cable it is
    // free, and it is also how a model comes across from an older install.
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        paused = false
        downloadJob = scope.launch {
            val ok = ItqanModel.installFromZip(context, uri) { progress = it }
            installed = ok
            store.refreshEngineInstalled()
            downloadJob = null
        }
    }

    // Live diagnostics. `ItqanStatus` is a plain object, not Compose state,
    // because the recogniser that writes it lives in a ViewModel that may be
    // gone by the time this page is opened. Polling once a second is enough for
    // a diagnostics panel and keeps the speech layer free of the UI toolkit.
    var statusLine by remember { mutableStateOf(ItqanStatus.line) }
    var statusReady by remember { mutableStateOf(ItqanStatus.ready) }
    var statusDecoder by remember { mutableStateOf(ItqanStatus.decoder) }
    var statusHeard by remember { mutableStateOf(ItqanStatus.lastHeard) }
    var statusPeak by remember { mutableIntStateOf(ItqanStatus.lastPeak) }
    var statusSegments by remember { mutableIntStateOf(ItqanStatus.segments) }
    LaunchedEffect(Unit) {
        while (true) {
            statusLine = ItqanStatus.line
            statusReady = ItqanStatus.ready
            statusDecoder = ItqanStatus.decoder
            statusHeard = ItqanStatus.lastHeard
            statusPeak = ItqanStatus.lastPeak
            statusSegments = ItqanStatus.segments
            delay(1000)
        }
    }

    // --- microphone test ---
    //
    // Deliberately a level meter, not speech recognition. The question here is
    // "is audio reaching the app at all", which has to be answerable before the
    // 99 MB model is downloaded — the most likely moment to open this page.
    var testPeak by remember { mutableIntStateOf(0) }
    var testing by remember { mutableStateOf(false) }
    var testError by remember { mutableStateOf<String?>(null) }
    var testToken by remember { mutableIntStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) testToken++ else testError = "Microphone permission was declined."
    }

    LaunchedEffect(testToken) {
        if (testToken == 0) return@LaunchedEffect
        testing = true
        testError = null
        testPeak = 0
        val ok = withContext(Dispatchers.IO) {
            recordPeakForMoment { peak -> testPeak = peak }
        }
        testing = false
        if (!ok) testError = "Could not open the microphone — another app may be using it."
    }

    PageScaffold(
        title = "Speech Engine",
        subtitle = "Itqan AI — offline Arabic",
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
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = LIST_BOTTOM_PADDING),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            text = "STATUS",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSoft,
                        )
                        Text(
                            text = when {
                                !installed -> "Speech engine offline, check model"
                                statusReady -> "Itqan AI ready"
                                else -> "Model installed, not loaded yet"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = if (!installed) WrongRed else CorrectGreen,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        DiagnosticRow("Model on disk", if (installed) "yes" else "no")
                        DiagnosticRow("Model state", statusLine)
                        DiagnosticRow("Decoder", statusDecoder)
                        DiagnosticRow("Segments decoded", statusSegments.toString())
                        DiagnosticRow("Last heard", statusHeard.ifBlank { "—" })
                        DiagnosticRow("Mic peak", if (statusPeak == 0) "—" else "$statusPeak / 32767")
                        if (!installed) {
                            Text(
                                text = "Grading needs the Arabic model. Set it up below — it is a " +
                                    "one-time step and then works with no connection.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = WrongRed,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            text = "TEST MICROPHONE",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSoft,
                        )
                        Text(
                            text = when {
                                testing -> "Listening… say anything."
                                testPeak == 0 -> "Records for two seconds and reports the level."
                                testPeak < 400 -> "Very quiet ($testPeak). Move closer or check the mic."
                                else -> "Heard you — peak $testPeak of 32767."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (testPeak in 1..399 && !testing) Gold else Ink,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        testError?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodyMedium,
                                color = WrongRed,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                        OutlinedButton(
                            enabled = !testing,
                            onClick = {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO,
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) testToken++ else {
                                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            modifier = Modifier.padding(top = 10.dp),
                        ) {
                            Text(if (testing) "Recording…" else "Record 2 seconds")
                        }
                    }
                }
            }

            item {
                Text(
                    text = "RECOGNISER",
                    style = MaterialTheme.typography.labelSmall,
                    color = MutedInk,
                )
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            text = "Itqan AI",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Built into the app. It carries its own Arabic, so it hears " +
                                "Quranic recitation on a phone with no Arabic language pack — " +
                                "unlike Android's recogniser.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedInk,
                            modifier = Modifier.padding(top = 4.dp),
                        )

                        when (val state = progress) {
                            is ItqanModel.Progress.Downloading -> {
                                val pct = state.fraction
                                val copying = state.totalBytes == 0L
                                Text(
                                    text = when {
                                        copying -> "Copying… ${state.bytesRead / (1024 * 1024)} MB"
                                        pct != null -> "Downloading ${(pct * 100).toInt()}% " +
                                            "(${state.bytesRead / (1024 * 1024)} of " +
                                            "${state.totalBytes / (1024 * 1024)} MB)"
                                        else -> "Downloading… ${state.bytesRead / (1024 * 1024)} MB"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(top = 10.dp),
                                )
                                LinearProgressIndicator(
                                    progress = { if (copying) 0f else (pct ?: 0f) },
                                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                )
                            }

                            is ItqanModel.Progress.Unpacking -> {
                                Text(
                                    text = "Unpacking the model…",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(top = 10.dp),
                                )
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                )
                            }

                            is ItqanModel.Progress.Failed -> Text(
                                text = state.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = WrongRed,
                                modifier = Modifier.padding(top = 10.dp),
                            )

                            else -> Unit
                        }

                        Row(
                            Modifier.padding(top = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            val busy = progress is ItqanModel.Progress.Unpacking ||
                                progress is ItqanModel.Progress.Downloading
                            when {
                                installed -> OutlinedButton(
                                    onClick = {
                                        ItqanModel.remove(context)
                                        installed = false
                                        store.refreshEngineInstalled()
                                        progress = ItqanModel.Progress.Idle
                                        paused = false
                                    },
                                ) {
                                    Text("Remove (frees ~${ItqanModel.TOTAL_MB} MB)")
                                }

                                // Cancelling stops the transfer but keeps every
                                // .part file, so Resume asks the server only for
                                // the missing bytes instead of restarting 99 MB.
                                busy -> OutlinedButton(
                                    onClick = {
                                        downloadJob?.cancel()
                                        downloadJob = null
                                        paused = true
                                        progress = ItqanModel.Progress.Idle
                                    },
                                ) {
                                    Text("Pause")
                                }

                                else -> Button(
                                    onClick = {
                                        paused = false
                                        if (progress is ItqanModel.Progress.Failed) {
                                            progress = ItqanModel.Progress.Idle
                                        }
                                        downloadJob = scope.launch {
                                            val ok = ItqanModel.install(context) { progress = it }
                                            installed = ok
                                            store.refreshEngineInstalled()
                                            downloadJob = null
                                        }
                                    },
                                ) {
                                    Text(
                                        if (paused) "Resume download"
                                        else "Download (${ItqanModel.TOTAL_MB} MB)",
                                    )
                                }
                            }
                        }

                        if (!installed && progress !is ItqanModel.Progress.Downloading &&
                            progress !is ItqanModel.Progress.Unpacking
                        ) {
                            OutlinedButton(
                                onClick = {
                                    // A zip some file managers report as
                                    // octet-stream or x-zip-compressed, so all
                                    // three are accepted rather than hiding it.
                                    importLauncher.launch(
                                        arrayOf(
                                            "application/zip",
                                            "application/x-zip-compressed",
                                            "application/octet-stream",
                                        ),
                                    )
                                },
                                modifier = Modifier.padding(top = 8.dp),
                            ) {
                                Text("Import from phone storage")
                            }
                            Text(
                                text = "Already have the model? Copy it over USB, then pick it " +
                                    "here — no mobile data used.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedInk,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }

                        Text(
                            text = if (paused) {
                                "Paused. The bytes already downloaded are kept — Resume " +
                                    "carries on from there."
                            } else {
                                "One-time download, then fully offline."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MutedInk,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }

            item {
                Text(
                    text = "ABOUT",
                    style = MaterialTheme.typography.labelSmall,
                    color = MutedInk,
                )
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            text = "Itqan v1.0",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Quran memorisation trainer with AI Ustadh feedback.\nBuilt with Kotlin + Jetpack Compose.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MutedInk,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        Text(
                            text = "Speech recognition: Whisper Tiny fine-tuned on Quranic " +
                                "recitation by Tarteel AI (Apache-2.0), exported and run by " +
                                "sherpa-onnx (Apache-2.0). The model runs entirely on this " +
                                "phone; no audio leaves the device.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MutedInk,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

/** One labelled line in the diagnostics block. */
@Composable
private fun DiagnosticRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * Record for roughly two seconds and report the loudest sample.
 *
 * Runs on a background thread: `AudioRecord.read` blocks, and doing it on the
 * main thread is an ANR waiting for a quiet room. The buffer is discarded — this
 * is a level check, not a recording, so nothing the learner says is stored.
 */
private fun recordPeakForMoment(onPeak: (Int) -> Unit): Boolean {
    val sampleRate = 16_000
    val minBuffer = AudioRecord.getMinBufferSize(
        sampleRate,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
    )
    if (minBuffer <= 0) return false

    val record = try {
        @Suppress("DEPRECATION")
        AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuffer, 8192),
        )
    } catch (e: Throwable) {
        return false
    }

    if (record.state != AudioRecord.STATE_INITIALIZED) {
        record.release()
        return false
    }

    val buffer = ShortArray(2048)
    var peak = 0
    return try {
        record.startRecording()
        val until = SystemClock.elapsedRealtime() + 2_000
        while (SystemClock.elapsedRealtime() < until) {
            val read = record.read(buffer, 0, buffer.size)
            if (read > 0) {
                for (i in 0 until read) {
                    val value = abs(buffer[i].toInt())
                    if (value > peak) peak = value
                }
                onPeak(peak)
            }
        }
        true
    } catch (e: Throwable) {
        false
    } finally {
        runCatching { record.stop() }
        record.release()
    }
}
