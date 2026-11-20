package com.mutqin.salah

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.mutqin.MainActivity
import com.mutqin.R
import com.mutqin.core.salah.OBLIGATORY_PRAYERS
import com.mutqin.core.salah.Prayer
import com.mutqin.core.salah.PrayerDay
import com.mutqin.core.salah.PrayerWeek
import com.mutqin.data.StoreHolder
import java.util.Calendar

/**
 * Salah reminders: five exact alarms a week ahead, five minutes before each
 * prayer, computed on the device.
 *
 * ## Why alarms and not a background service
 *
 * A prayer time is a known instant. There is nothing to poll, nothing to fetch,
 * and no reason to keep a process alive: [AlarmManager] hands the broadcast back
 * at the right moment even in Doze, and the app is asleep the rest of the day.
 * That is also why there is no Firebase here. The timetable is seven days of
 * arithmetic that [com.mutqin.core.salah.computePrayerTimes] already produced
 * when the learner last opened the Salah screen; pushing it through a network
 * would make a working offline feature depend on a connection and on a server
 * holding a Muslim's prayer schedule.
 *
 * ## Why the week, and not just tomorrow
 *
 * The app is opened most days, but "most" is not "every". Scheduling the whole
 * cached window means a learner who does not open the app for three days still
 * gets their reminders; [SalahAlarmReceiver] re-arms on every fire, and
 * [BootReceiver] re-arms after a reboot, which is the one event that silently
 * drops every pending alarm on Android.
 *
 * ## Exactness
 *
 * "Five minutes before" is only useful if it is five minutes. A windowed alarm
 * can drift by an hour under Doze, which turns a Fajr reminder into a sunrise
 * one. [AlarmManager.setExactAndAllowWhileIdle] is used when the platform
 * permits it, and the inexact form is the honest fallback when the learner has
 * denied exact alarms rather than a crash inside a broadcast receiver.
 */
object SalahReminders {

    const val CHANNEL_ID = "salah_reminders"
    const val CHANNEL_NAME = "Salah Reminders"
    const val LEAD_MINUTES = 5

    private const val TAG = "MutqinSalah"

    private const val ACTION_ALARM = "com.mutqin.salah.ALARM_"
    const val EXTRA_PRAYER = "prayer"

    /** Notification ids do not collide with the alarm request codes. */
    private const val NOTIFICATION_BASE = 100

    // --- channel -------------------------------------------------------------

    /**
     * Create the channel once.
     *
     * Safe to call from a receiver: creating a channel that exists is a no-op,
     * and doing it here means a resumed alarm after a reinstall still has
     * somewhere to post.
     */
    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "MEMMU reminds you five minutes before each of the five prayers."
            enableVibration(true)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    // --- permissions ---------------------------------------------------------

    /** Whether notifications may be posted at all (API 33+ asks the user). */
    fun canPost(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

    /**
     * Whether the OS will honour an exact alarm.
     *
     * Android 12 made this a user grant. When it is refused the schedule still
     * works — the reminders simply may arrive a little late, which is why the
     * screen says so rather than pretending.
     */
    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return manager.canScheduleExactAlarms()
    }

    /** Deep link into the system's exact-alarm grant screen, when it exists. */
    fun exactAlarmSettingsIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
            .setData(Uri.parse("package:${context.packageName}"))
    }

    // --- scheduling ----------------------------------------------------------

    /**
     * Arm every prayer in [week] that is still ahead, and disarm the rest.
     *
     * Reminders are skipped entirely when the learner has turned them off or has
     * not granted notifications: an alarm that fires into a refused permission
     * is a wake-up with no payoff, and it is the kind of background work that
     * gets an app battery-restricted.
     */
    fun sync(context: Context, week: PrayerWeek) {
        val store = StoreHolder.get(context)
        if (!store.salahReminders || !canPost(context)) {
            cancelAll(context)
            return
        }
        ensureChannel(context)

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val exact = canScheduleExact(context)
        val now = System.currentTimeMillis()

        week.days.forEachIndexed { dayIndex, day ->
            OBLIGATORY_PRAYERS.forEachIndexed { prayerIndex, prayer ->
                val requestCode = dayIndex * 10 + prayerIndex
                val triggerAt = triggerAtMillis(day, prayer) ?: return@forEachIndexed
                val pending = alarmIntent(context, requestCode, prayer)

                if (triggerAt <= now) {
                    alarmManager.cancel(pending)
                    return@forEachIndexed
                }

                try {
                    if (exact) {
                        alarmManager.setExactAndAllowWhileIdle(
                            AlarmManager.RTC_WAKEUP,
                            triggerAt,
                            pending,
                        )
                    } else {
                        // Inexact but still allowed while idle: the reminder
                        // may land late, never never.
                        alarmManager.setAndAllowWhileIdle(
                            AlarmManager.RTC_WAKEUP,
                            triggerAt,
                            pending,
                        )
                    }
                } catch (e: SecurityException) {
                    // Some OEM builds throw even when canScheduleExactAlarms()
                    // says yes. Losing exactness is acceptable; crashing the
                    // screen the learner is reading is not.
                    Log.w(TAG, "exact alarm refused; falling back", e)
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
                }
            }
        }
    }

    /** Forget every reminder, e.g. when the learner switches them off. */
    fun cancelAll(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        for (dayIndex in 0 until PrayerWeek.DEFAULT_DAYS) {
            OBLIGATORY_PRAYERS.forEachIndexed { prayerIndex, prayer ->
                val requestCode = dayIndex * 10 + prayerIndex
                alarmManager.cancel(alarmIntent(context, requestCode, prayer))
            }
        }
    }

    /**
     * The instant five minutes before [prayer] on [day], in local time.
     *
     * Built with [Calendar] rather than by adding to an epoch value so a week
     * that crosses a DST boundary lands on the wall-clock minute the learner
     * expects. The timetable itself is in local decimal hours, so this is the
     * one place the two representations meet.
     */
    fun triggerAtMillis(day: PrayerDay, prayer: Prayer, leadMinutes: Int = LEAD_MINUTES): Long? {
        val hours = day.times.hours(prayer) ?: return null
        val minutesOfDay = Math.round(hours * 60.0).toInt() - leadMinutes
        return Calendar.getInstance().apply {
            clear()
            set(day.year, day.month - 1, day.day, 0, 0, 0)
            add(Calendar.MINUTE, minutesOfDay)
        }.timeInMillis
    }

    private fun alarmIntent(context: Context, requestCode: Int, prayer: Prayer): PendingIntent {
        val intent = Intent(context, SalahAlarmReceiver::class.java).apply {
            action = ACTION_ALARM + requestCode
            putExtra(EXTRA_PRAYER, prayer.name)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    // --- posting -------------------------------------------------------------

    /**
     * Post the reminder for [prayer].
     *
     * The wording is MEMMU's, because the mascot is the app's voice everywhere
     * else and a system tray that suddenly sounds like a utility would break the
     * one relationship this app is trying to build.
     */
    fun show(context: Context, prayer: Prayer) {
        if (!canPost(context)) {
            Log.i(TAG, "reminder for ${prayer.label} skipped: notifications not permitted")
            return
        }
        ensureChannel(context)

        val open = Intent(context, MainActivity::class.java).apply {
            // The same `mutqin://` scheme the Halaqa invites use. The Salah
            // screen is a destination, so the tap lands there rather than on
            // whatever tab was open when the app was last killed.
            data = Uri.parse("mutqin://salah")
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_BASE + prayer.ordinal,
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_salah)
            .setContentTitle(reminderTitle(prayer))
            .setContentText("Tap to open Salah times.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Tap to open Salah times, and see what is left of the day's sittings.",
                ),
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()

        try {
            NotificationManagerCompat.from(context)
                .notify(NOTIFICATION_BASE + prayer.ordinal, notification)
        } catch (e: SecurityException) {
            // Permission revoked between the check and the post.
            Log.w(TAG, "could not post ${prayer.label} reminder", e)
        }
    }

    /** `MEMMU says: "Asr in 5 mins - Keep your wudu"`. */
    fun reminderTitle(prayer: Prayer): String =
        "MEMMU says: \"${prayer.label} in $LEAD_MINUTES mins - Keep your wudu\""

    // --- state ---------------------------------------------------------------

    /**
     * Charge the reminders for a place if the learner has never chosen.
     *
     * Called from the Salah screen once a timetable exists. Kept here so the
     * screen does not have to know about alarm request codes.
     */
    fun refresh(context: Context) {
        val week = StoreHolder.get(context).prayerWeek ?: return
        sync(context, week)
    }
}
