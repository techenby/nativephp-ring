package com.techenby.alarms

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat

/**
 * Rings an alarm: loops the alarm sound on the alarm stream and vibrates until
 * the user stops it, shows the full-screen ringing screen, and gives up after
 * ten minutes like the Clock app.
 */
class AlarmRingService : Service() {

    companion object {
        const val ACTION_RING = "com.techenby.alarms.RING"
        const val ACTION_STOP = "com.techenby.alarms.STOP"
        const val ACTION_REPEAT = "com.techenby.alarms.REPEAT"
        const val ACTION_SILENCE = "com.techenby.alarms.SILENCE"

        private const val CHANNEL_ID = "techenby_alarms"
        private const val NOTIFICATION_ID = 0x41_4C_52
        private const val TIMEOUT_MILLIS = 10 * 60 * 1000L

        /** The alarm ringing right now, if any. */
        @Volatile
        var ringingId: String? = null
            private set

        fun intent(context: Context, action: String, id: String): Intent =
            Intent(context, AlarmRingService::class.java).apply {
                this.action = action
                putExtra(AlarmScheduler.EXTRA_ID, id)
            }
    }

    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())
    private val timeout = Runnable { ringingId?.let { silence(it) } }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getStringExtra(AlarmScheduler.EXTRA_ID)

        when (intent?.action) {
            ACTION_RING -> id?.let { ring(it) } ?: stopSelf()
            ACTION_STOP -> id?.let { stop(it) }
            ACTION_REPEAT -> id?.let { repeat(it) }
            ACTION_SILENCE -> id?.let { silence(it) }
            else -> if (ringingId == null) stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun ring(id: String) {
        val spec = AlarmStore.get(this, id)
        if (spec == null) {
            if (ringingId == null) stopSelf()
            return
        }

        stopRinging()
        ringingId = id

        val notification = buildNotification(spec)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        acquireWakeLock()
        playSound()
        vibrate()
        handler.postDelayed(timeout, TIMEOUT_MILLIS)

        try {
            startActivity(AlarmActivity.intent(this, id))
        } catch (e: Exception) {
            // Android 10+ blocks this from the background; the full-screen intent shows it instead.
        }
    }

    private fun stop(id: String) {
        val url = AlarmStore.get(this, id)?.url
        AlarmStore.remove(this, id)
        AlarmEvents.stopped(id, url)

        finishRinging(id)
    }

    private fun repeat(id: String) {
        val spec = AlarmStore.get(this, id)
        val seconds = spec?.repeatSeconds

        if (spec == null || seconds == null) {
            stop(id)
            return
        }

        val next = spec.copy(firesAtMillis = System.currentTimeMillis() + seconds * 1000)
        AlarmScheduler.schedule(this, next)
        AlarmEvents.repeated(id, next.firesAtMillis)

        finishRinging(id)
    }

    /** Stops the sound without opening the app, for cancel() and the timeout. */
    private fun silence(id: String) {
        AlarmStore.remove(this, id)
        finishRinging(id)
    }

    private fun finishRinging(id: String) {
        if (ringingId != null && ringingId != id) return

        stopRinging()
        ringingId = null
        AlarmActivity.dismiss()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopRinging() {
        handler.removeCallbacks(timeout)
        player?.run {
            try {
                stop()
            } catch (_: IllegalStateException) {
            }
            release()
        }
        player = null
        vibrator?.cancel()
        vibrator = null
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    private fun playSound() {
        val uri = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: return

        player = try {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@AlarmRingService, uri)
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) {
            Log.e("Alarms", "Could not play the alarm sound: ${e.message}")
            null
        }
    }

    private fun vibrate() {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }

        val effect = VibrationEffect.createWaveform(longArrayOf(0, 800, 800), 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
        this.vibrator = vibrator
    }

    private fun acquireWakeLock() {
        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "techenby:alarm").apply {
            acquire(TIMEOUT_MILLIS + 5_000)
        }
    }

    private fun buildNotification(spec: AlarmSpec): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
            )
        }

        val fullScreen = PendingIntent.getActivity(
            this, spec.id.hashCode(), AlarmActivity.intent(this, spec.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(applicationInfo.icon)
            .setContentTitle(spec.title)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(fullScreen)
            .setFullScreenIntent(fullScreen, true)
            .addAction(0, spec.stopLabel, stopPendingIntent(spec))

        if (spec.repeatLabel != null && spec.repeatSeconds != null) {
            builder.addAction(0, spec.repeatLabel, servicePendingIntent(ACTION_REPEAT, spec.id))
        }

        return builder.build()
    }

    /**
     * Android 12+ won't let a service open the app from a notification button,
     * so an alarm that opens a URL stops through the ringing screen instead.
     */
    private fun stopPendingIntent(spec: AlarmSpec): PendingIntent {
        if (spec.url == null) return servicePendingIntent(ACTION_STOP, spec.id)

        return PendingIntent.getActivity(
            this, (ACTION_STOP + spec.id).hashCode(), AlarmActivity.intent(this, spec.id, ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun servicePendingIntent(action: String, id: String): PendingIntent =
        PendingIntent.getService(
            this, (action + id).hashCode(), intent(this, action, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    override fun onDestroy() {
        stopRinging()
        ringingId = null
        super.onDestroy()
    }
}
