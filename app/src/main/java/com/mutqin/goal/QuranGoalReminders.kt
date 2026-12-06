package com.mutqin.goal

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.mutqin.MainActivity
import com.mutqin.R
import com.mutqin.core.goal.QuranGoal
import com.mutqin.core.goal.nextDueDate
import com.mutqin.data.StoreHolder
import com.mutqin.salah.SalahReminders
import java.time.LocalDate
import java.util.Calendar

/**
 * Local alarms for the learner's Quran goals.
 *
 * ## Why alarms again
 *
 * A goal reminder is one known minute on a known day. There is nothing to poll
 * and no server to ask, and a Quran goal that only reminds you when a push
 * service feels like it is worse than no reminder. [AlarmManager] wakes the app
 * for exactly that minute, which is also what keeps the feature working on a
 * plane.
 *
 * ## One alarm per goal, re-armed when it fires
 *
 * A recurring goal does not need a month of pending alarms: when today's fires,
 * [GoalAlarmReceiver] re-syncs and schedules the next due date. A one-off goal
 * schedules its target date and disappears when it is completed.
 */
object QuranGoalReminders {

    const val CHANNEL_ID = "quran_goals"
    const val CHANNEL_NAME = "Quran Goals"

    private const val TAG = "MutqinGoals"
    private const val ACTION_ALARM = "com.mutqin.goal.ALARM_"
    const val EXTRA_GOAL = "goal"

    /** Well clear of the Salah notification ids. */
    private const val NOTIFICATION_BASE = 500

    /** How many goal alarms can be pending at once. */
    private const val MAX_ALARMS = 100

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "MEMMU reminds you when a Quran goal is due."
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    /**
     * Replace every pending goal alarm with one per active goal.
     *
     * Cancelling first means a deleted goal, a completed goal, or a changed
     * reminder time cannot leave an orphan alarm behind — the failure mode that
     * makes a learner distrust the switch.
     */
    fun sync(context: Context, goals: List<QuranGoal>) {
        cancelAll(context)
        if (goals.isEmpty()) return
        if (!SalahReminders.canPost(context)) return
        ensureChannel(context)

        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val exact = SalahReminders.canScheduleExact(context)
        val now = System.currentTimeMillis()
        val today = LocalDate.now().toString()

        val active = goals
            .filter { it.reminderEnabled && it.completedAt == null }
            .sortedBy { it.id }
            .take(MAX_ALARMS)

        active.forEachIndexed { index, goal ->
            val triggerAt = nextTrigger(goal, today) ?: return@forEachIndexed
            if (triggerAt <= now) return@forEachIndexed
            val pending = alarmIntent(context, index, goal.id)
            try {
                if (exact) {
                    manager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        triggerAt,
                        pending,
                    )
                } else {
                    manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "exact goal alarm refused; falling back", e)
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            }
        }
    }

    /** Forget every goal alarm, e.g. when all reminders are switched off. */
    fun cancelAll(context: Context) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        for (index in 0 until MAX_ALARMS) {
            manager.cancel(alarmIntent(context, index, null))
        }
    }

    /** Re-arm from the persisted goals, after a reboot or a package update. */
    fun refresh(context: Context) {
        sync(context, StoreHolder.get(context).goals)
    }

    /**
     * The next instant [goal] should remind, starting from [from].
     *
     * If the due day is today but its minute has already passed, the search
     * moves to the next due day. A weekly goal therefore waits a week rather
     * than firing immediately for a time that is gone.
     */
    private fun nextTrigger(goal: QuranGoal, from: String): Long? {
        var day = nextDueDate(goal, from) ?: return null
        var cursor = from
        repeat(8) {
            val trigger = triggerAtMillis(day, goal.reminderMinute) ?: return null
            if (trigger > System.currentTimeMillis()) return trigger
            cursor = LocalDate.parse(day).plusDays(1).toString()
            day = nextDueDate(goal, cursor) ?: return null
        }
        return null
    }

    private fun triggerAtMillis(dayKey: String, minuteOfDay: Int): Long? {
        val date = runCatching { LocalDate.parse(dayKey) }.getOrNull() ?: return null
        return Calendar.getInstance().apply {
            clear()
            set(date.year, date.monthValue - 1, date.dayOfMonth, 0, 0, 0)
            add(Calendar.MINUTE, minuteOfDay.coerceIn(0, 23 * 60 + 59))
        }.timeInMillis
    }

    private fun alarmIntent(context: Context, requestCode: Int, goalId: String?): PendingIntent {
        val intent = Intent(context, GoalAlarmReceiver::class.java).apply {
            action = ACTION_ALARM + requestCode
            if (goalId != null) putExtra(EXTRA_GOAL, goalId)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** Post the reminder for one goal, if it still exists and is unfinished. */
    fun show(context: Context, goalId: String) {
        if (!SalahReminders.canPost(context)) {
            Log.i(TAG, "goal reminder skipped: notifications not permitted")
            return
        }
        val goal = StoreHolder.get(context).goals.firstOrNull { it.id == goalId } ?: return
        if (goal.completedAt != null) return
        ensureChannel(context)

        val open = Intent(context, MainActivity::class.java).apply {
            data = Uri.parse("mutqin://quran")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_BASE + (goalId.hashCode() and 0x7FFF),
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val title = "${goal.type.label}: ${goal.range.label()}"
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_memmu)
            .setContentTitle(title)
            .setContentText("MEMMU says: a few minutes for your Quran goal.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "$title — open Mutqin and keep the promise you made to yourself.",
                ),
            )
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()

        try {
            NotificationManagerCompat.from(context)
                .notify(NOTIFICATION_BASE + (goalId.hashCode() and 0x7FFF), notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "could not post goal reminder", e)
        }
    }
}
