package com.mutqin.salah

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.mutqin.core.salah.Prayer
import com.mutqin.salah.SalahMoment

/**
 * The alarm itself: show the reminder, then re-arm the rest of the week.
 *
 * An alarm is consumed when it fires, so the schedule has to put itself back.
 * Re-arming from the cached timetable (rather than asking a server) is what
 * keeps the feature offline, and doing it here means a learner who has not
 * opened the app for days still gets every reminder in the cached window.
 */
class SalahAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val name = intent.getStringExtra(SalahReminders.EXTRA_PRAYER)
        val customId = intent.getStringExtra(SalahReminders.EXTRA_CUSTOM_ID)
        val customLabel = intent.getStringExtra(SalahReminders.EXTRA_LABEL)
        if (customId != null && customLabel != null) {
            // The learner's own switch decides this, not whether the app happens
            // to be open: "show it over the app" means over whatever is on
            // screen, which is the whole point of a reminder.
            val overApps = intent.getStringExtra(SalahReminders.EXTRA_OVERLAY) != "0"
            if (overApps) {
                SalahReminders.showCustom(context, customLabel, customId, overApps = true)
            } else if (!SalahMoment.foreground) {
                SalahReminders.showCustom(context, customLabel, customId)
            }
            // Re-arm the next occurrence, and keep the obligatory week armed.
            SalahReminders.refresh(context)
            return
        }

        val prayer = Prayer.entries.firstOrNull { it.name == name }
        if (prayer == null) {
            Log.w(TAG, "alarm with no usable prayer: $name")
            return
        }
        // If the app is on screen the learner is told in place: the minute
        // ticker raises a glass card at the prayer's actual start, and a second
        // notification in the shade would only duplicate it.
        if (!SalahMoment.foreground) {
            SalahReminders.show(context, prayer)
        }
        // The week may still contain days ahead; this also cancels the slots
        // that have now passed.
        SalahReminders.refresh(context)
    }

    private companion object {
        const val TAG = "MutqinSalah"
    }
}
