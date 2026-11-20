package com.mutqin.data.halaqa

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * Sends queued Halaqa recordings when a connection is available.
 *
 * The queue in [HalaqaAudioQueue] already survives a restart, but only a running
 * process can flush it. WorkManager gives the upload a wake-up that the system
 * owns: a learner can record a page in a basement, close the app, and the
 * recording still leaves the phone when the phone next has a network. The
 * constraint is the point — the worker is not started while offline, so a
 * failure here means the server refused, not that there was no signal.
 */
class HalaqaUploadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        if (!context.isOnline()) return Result.retry()

        return try {
            HalaqaAudioQueue.flushNow(context)
            if (HalaqaAudioQueue.count(context) > 0) Result.retry() else Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.retry()
        }
    }
}

/** The single background upload slot for Halaqa recordings. */
object HalaqaUploads {

    private const val WORK = "halaqa-audio-upload"

    /**
     * Ask for a send. Safe to call on every enqueue and on every app start:
     * [ExistingWorkPolicy.KEEP] leaves an already-waiting worker alone, and a
     * finished one is replaced by a fresh request.
     */
    fun schedule(context: Context) {
        val request = OneTimeWorkRequestBuilder<HalaqaUploadWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                30,
                TimeUnit.SECONDS,
            )
            .build()

        runCatching {
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(WORK, ExistingWorkPolicy.KEEP, request)
        }
    }

    /** Resume a queue that outlived the process that recorded it. */
    fun scheduleIfPending(context: Context) {
        if (HalaqaAudioQueue.count(context) > 0) schedule(context)
    }

    /** Sign-out drops the queue; the worker has nothing left to do. */
    fun cancel(context: Context) {
        runCatching {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK)
        }
    }
}
