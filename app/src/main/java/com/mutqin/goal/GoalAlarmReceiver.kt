package com.mutqin.goal

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * One goal reminder: post it, then re-arm the next due date.
 *
 * An alarm is consumed when it fires, so a daily goal has to put itself back.
 * Re-arming from the goals on disk (rather than from a server) is what keeps
 * the feature working with no signal.
 */
class GoalAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val goalId = intent.getStringExtra(QuranGoalReminders.EXTRA_GOAL)
        if (goalId == null) {
            Log.w(TAG, "goal alarm with no goal id")
            return
        }
        QuranGoalReminders.show(context, goalId)
        QuranGoalReminders.refresh(context)
    }

    private companion object {
        const val TAG = "MutqinGoals"
    }
}
