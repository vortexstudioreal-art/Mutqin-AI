package com.mutqin

import android.app.Application
import com.mutqin.data.halaqa.HalaqaUploads
import com.mutqin.diagnostics.CrashLog

/**
 * Process entry point.
 *
 * Only one job today: make a crash survive the process that caused it. The app
 * has no crash service, so this is how a failure on someone else's phone turns
 * into a stack trace in More → About instead of "it crashed after a while".
 */
class MutqinApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        // A recording made offline outlives the process. WorkManager persisted
        // the request, but a queue written by a build before this worker existed
        // (or one whose request was cancelled) gets a fresh wake-up here.
        HalaqaUploads.scheduleIfPending(this)
    }
}
