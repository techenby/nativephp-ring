package com.techenby.alarms

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.lang.ref.WeakReference
import java.text.DateFormat
import java.util.Date

/** The full-screen ringing screen, shown over the lock screen. */
class AlarmActivity : Activity() {

    companion object {
        private const val EXTRA_ACTION = "com.techenby.alarms.ACTION"
        private var current: WeakReference<AlarmActivity>? = null

        fun intent(context: Context, id: String, action: String? = null): Intent =
            Intent(context, AlarmActivity::class.java).apply {
                putExtra(AlarmScheduler.EXTRA_ID, id)
                action?.let { putExtra(EXTRA_ACTION, it) }
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_NO_USER_ACTION or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                )
            }

        fun dismiss() {
            current?.get()?.runOnUiThread { current?.get()?.finish() }
        }
    }

    private var alarmId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverLockScreen()
        current = WeakReference(this)
        render(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        render(intent)
    }

    override fun onDestroy() {
        if (current?.get() === this) current = null
        super.onDestroy()
    }

    @Deprecated("Back stops nothing; the alarm keeps ringing until a button is pressed.")
    override fun onBackPressed() {
        // Ignore back, like the Clock app: the user must choose Stop or repeat.
    }

    private fun render(intent: Intent) {
        val id = intent.getStringExtra(AlarmScheduler.EXTRA_ID)
        val spec = id?.let { AlarmStore.get(this, it) }
        if (spec == null || AlarmRingService.ringingId != id) {
            finish()
            return
        }
        alarmId = id

        intent.getStringExtra(EXTRA_ACTION)?.let {
            send(it)
            return
        }

        val accent = spec.tint?.let { runCatching { Color.parseColor(it) }.getOrNull() } ?: Color.parseColor("#FF9500")

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            setPadding(dp(32), dp(48), dp(32), dp(48))
        }

        root.addView(TextView(this).apply {
            text = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 64f)
            gravity = Gravity.CENTER
        })

        root.addView(TextView(this).apply {
            text = spec.title
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(64))
        })

        if (spec.repeatLabel != null && spec.repeatSeconds != null) {
            root.addView(button(spec.repeatLabel, Color.parseColor("#3A3A3C")) {
                send(AlarmRingService.ACTION_REPEAT)
            })
        }

        root.addView(button(spec.stopLabel, accent) {
            send(AlarmRingService.ACTION_STOP)
        })

        setContentView(root)
    }

    private fun send(action: String) {
        val id = alarmId ?: return
        val url = AlarmStore.get(this, id)?.url

        startService(AlarmRingService.intent(this, action, id))

        if (action == AlarmRingService.ACTION_STOP && url != null) {
            startActivity(AlarmScheduler.launchIntent(this, url))
        }

        finish()
    }

    private fun button(label: String, background: Int, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            this.background = GradientDrawable().apply {
                setColor(background)
                cornerRadius = dp(32).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(64)
            ).apply { topMargin = dp(16) }
            setOnClickListener { onClick() }
        }

    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()
}
