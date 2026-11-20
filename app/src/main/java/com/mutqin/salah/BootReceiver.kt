package com.mutqin.salah

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.mutqin.goal.QuranGoalReminders

/**
 * Re-arm the prayer reminders after a reboot.
 *
 * Android drops every pending alarm on shutdown, so without this receiver a
 * learner who restarts their phone stops being reminded — silently, and only
 * after the next reboot, which is the worst kind of bug to be told about.
 *
 * The timetable does not need to be recomputed: it is seven days of arithmetic
 * already on disk, and reading it works with no signal, no location and no
 * network at boot time.
 *
 * `MY_PACKAGE_REPLACED` is handled too, because updating the app also clears
 * its alarms.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            -> Unit
            else -> return
        }
        // Broadcast receivers get a few seconds; this is a handful of
        // AlarmManager calls and a preferences read, so it stays inline rather
        // than starting a service for it.
        runCatching { SalahReminders.refresh(context) }
            .onFailure { Log.w(TAG, "could not restore Salah reminders", it) }
        runCatching { QuranGoalReminders.refresh(context) }
            .onFailure { Log.w(TAG, "could not restore Quran goal reminders", it) }
    }

    private companion object {
        const val TAG = "MutqinSalah"
    }
}
