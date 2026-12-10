package com.techenby.alarms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

/** Fires when an alarm is due and starts the service that rings it. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AlarmScheduler.ACTION_FIRE) return
        val id = intent.getStringExtra(AlarmScheduler.EXTRA_ID) ?: return
        if (AlarmStore.get(context, id) == null) return

        ContextCompat.startForegroundService(
            context,
            AlarmRingService.intent(context, AlarmRingService.ACTION_RING, id)
        )
    }
}

/** Alarms are forgotten on reboot, so schedule the ones still to come again. */
class AlarmBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        val now = System.currentTimeMillis()
        for (spec in AlarmStore.all(context)) {
            if (spec.firesAtMillis > now) {
                AlarmScheduler.schedule(context, spec)
            } else {
                AlarmStore.remove(context, spec.id)
            }
        }
    }
}
