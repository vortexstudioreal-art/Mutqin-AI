package com.mutqin.salah

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The prayer reminder, shown over whatever the learner is doing.
 *
 * A notification in the shade is easy to miss when the phone is face down or the
 * learner is reading something else. Android's answer for a time-critical
 * reminder is a full-screen intent: the alarm posts a high-priority notification
 * carrying this activity as its full-screen intent, and the system raises it over
 * the current app (and over the lock screen) instead of only lighting a dot.
 *
 * It is deliberately a plain platform view, not Compose: this activity is started
 * by a broadcast at a moment when the app process may be cold, and a screen that
 * has to warm a Compose runtime before it can say "Asr in 5 minutes" arrives too
 * late to be useful.
 *
 * If the OS refuses the full-screen escalation (Android 14 lets the learner
 * revoke it), the notification is still posted and still rings; the screen is the
 * louder path, not the only one.
 */
class SalahAlertActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverLockScreen()

        val title = intent.getStringExtra(EXTRA_TITLE)
            ?.takeIf { it.isNotBlank() }
            ?: getString(com.mutqin.R.string.app_name)
        val body = intent.getStringExtra(EXTRA_BODY).orEmpty()

        setContentView(buildContent(title, body))

        // The alert is a nudge, not a modal. If nobody touched the phone it puts
        // itself away rather than holding the screen on until the battery goes.
        window.decorView.postDelayed({ finish() }, AUTO_CLOSE_MILLIS)
    }

    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
    }

    private fun buildContent(title: String, body: String): View {
        val root = FrameLayout(this).apply {
            setBackgroundColor(NAVY)
            // Anywhere on the screen dismisses: a learner reaching for the phone
            // should not have to hunt for a button at the bottom.
            setOnClickListener { finish() }
        }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28), dp(32), dp(28), dp(32))
        }

        column.addView(
            label("MUTQIN", GOLD, 12f, bold = true, letterSpacing = 0.24f),
        )
        column.addView(
            label(title, CREAM, 26f, bold = true).apply {
                setLineSpacing(dp(4).toFloat(), 1f)
                setPadding(0, dp(14), 0, dp(10))
            },
        )
        if (body.isNotBlank()) {
            column.addView(label(body, SAND, 15f))
        }

        column.addView(
            label("Alhamdulillah", NAVY, 16f, bold = true).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(18).toFloat()
                    setColor(GOLD)
                }
                gravity = Gravity.CENTER
                setPadding(dp(26), dp(13), dp(26), dp(13))
                setOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(28) },
        )

        root.addView(
            column,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            ).apply { gravity = Gravity.CENTER },
        )
        return root
    }

    private fun label(
        text: String,
        color: Int,
        sizeSp: Float,
        bold: Boolean = false,
        letterSpacing: Float = 0f,
    ): TextView = TextView(this).apply {
        this.text = text
        setTextColor(color)
        textSize = sizeSp
        gravity = Gravity.CENTER_HORIZONTAL
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        this.letterSpacing = letterSpacing
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_TITLE = "salahAlertTitle"
        const val EXTRA_BODY = "salahAlertBody"

        /** Long enough to read, short enough not to pin the screen. */
        private const val AUTO_CLOSE_MILLIS = 60_000L

        private val NAVY = Color.parseColor("#0E1B17")
        private val CREAM = Color.parseColor("#F6F1E4")
        private val SAND = Color.parseColor("#C9C4B4")
        private val GOLD = Color.parseColor("#C9A227")
    }
}
