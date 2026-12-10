package com.techenby.alarms

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.nativephp.mobile.bridge.BridgeError
import com.nativephp.mobile.bridge.BridgeFunction
import com.nativephp.mobile.bridge.BridgeResponse
import com.nativephp.mobile.ui.MainActivity
import com.nativephp.mobile.utils.NativeActionCoordinator
import org.json.JSONObject

object AlarmsFunctions {

    class Status(private val context: Context) : BridgeFunction {
        override fun execute(parameters: Map<String, Any>): Map<String, Any> {
            return BridgeResponse.success(AlarmPermissions.status(context))
        }
    }

    class RequestPermission(private val activity: FragmentActivity) : BridgeFunction {
        override fun execute(parameters: Map<String, Any>): Map<String, Any> {
            Handler(Looper.getMainLooper()).post { AlarmPermissions.request(activity) }

            return BridgeResponse.success(mapOf("requested" to true))
        }
    }

    class Schedule(private val context: Context) : BridgeFunction {
        override fun execute(parameters: Map<String, Any>): Map<String, Any> {
            val id = (parameters["id"] as? String)?.takeIf { it.isNotEmpty() }
                ?: throw BridgeError.InvalidParameters("id is required")
            val firesAt = number(parameters["firesAt"])
                ?: throw BridgeError.InvalidParameters("firesAt is required")

            val spec = AlarmSpec(
                id = id,
                firesAtMillis = firesAt.toLong() * 1000,
                title = parameters["title"] as? String ?: "Alarm",
                stopLabel = parameters["stopLabel"] as? String ?: "Stop",
                repeatLabel = parameters["repeatLabel"] as? String,
                repeatSeconds = number(parameters["repeatSeconds"])?.toLong(),
                url = parameters["url"] as? String,
                tint = parameters["tint"] as? String,
            )

            // Without notifications the alarm would ring with no screen and no
            // Stop button, so refuse and let the app fall back, as iOS does.
            if (!AlarmPermissions.canNotify(context)) {
                return BridgeResponse.success(mapOf("scheduled" to false, "reason" to "denied"))
            }

            val exact = AlarmScheduler.schedule(context, spec)

            return BridgeResponse.success(mapOf("scheduled" to true, "exact" to exact))
        }
    }

    class Cancel(private val context: Context) : BridgeFunction {
        override fun execute(parameters: Map<String, Any>): Map<String, Any> {
            val id = (parameters["id"] as? String)?.takeIf { it.isNotEmpty() }
                ?: throw BridgeError.InvalidParameters("id is required")

            AlarmScheduler.cancel(context, id)

            return BridgeResponse.success(mapOf("cancelled" to true))
        }
    }

    class CancelAll(private val context: Context) : BridgeFunction {
        override fun execute(parameters: Map<String, Any>): Map<String, Any> {
            AlarmStore.all(context).forEach { AlarmScheduler.cancel(context, it.id) }

            return BridgeResponse.success(mapOf("cancelled" to true))
        }
    }

    class Scheduled(private val context: Context) : BridgeFunction {
        override fun execute(parameters: Map<String, Any>): Map<String, Any> {
            val alarms = AlarmStore.all(context).map { spec ->
                buildMap<String, Any> {
                    put("id", spec.id)
                    put("title", spec.title)
                    put("firesAt", spec.firesAtMillis / 1000)
                    put("ringing", AlarmRingService.ringingId == spec.id)
                    spec.url?.let { put("url", it) }
                }
            }

            return BridgeResponse.success(mapOf("alarms" to alarms))
        }
    }

    private fun number(value: Any?): Double? = when (value) {
        is Number -> value.toDouble()
        is String -> value.toDoubleOrNull()
        else -> null
    }
}

/** What the app asked for, kept so alarms survive a reboot and the repeat button can ring again. */
data class AlarmSpec(
    val id: String,
    val firesAtMillis: Long,
    val title: String,
    val stopLabel: String,
    val repeatLabel: String?,
    val repeatSeconds: Long?,
    val url: String?,
    val tint: String?,
) {
    fun toJson(): String = JSONObject().apply {
        put("id", id)
        put("firesAtMillis", firesAtMillis)
        put("title", title)
        put("stopLabel", stopLabel)
        put("repeatLabel", repeatLabel ?: JSONObject.NULL)
        put("repeatSeconds", repeatSeconds ?: JSONObject.NULL)
        put("url", url ?: JSONObject.NULL)
        put("tint", tint ?: JSONObject.NULL)
    }.toString()

    companion object {
        fun fromJson(json: String): AlarmSpec? = try {
            val o = JSONObject(json)
            AlarmSpec(
                id = o.getString("id"),
                firesAtMillis = o.getLong("firesAtMillis"),
                title = o.optString("title", "Alarm"),
                stopLabel = o.optString("stopLabel", "Stop"),
                repeatLabel = if (o.isNull("repeatLabel")) null else o.getString("repeatLabel"),
                repeatSeconds = if (o.isNull("repeatSeconds")) null else o.getLong("repeatSeconds"),
                url = if (o.isNull("url")) null else o.getString("url"),
                tint = if (o.isNull("tint")) null else o.getString("tint"),
            )
        } catch (e: Exception) {
            null
        }
    }
}

object AlarmStore {
    private const val PREFS = "techenby_alarms"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun all(context: Context): List<AlarmSpec> =
        prefs(context).all.values.mapNotNull { (it as? String)?.let(AlarmSpec::fromJson) }

    fun get(context: Context, id: String): AlarmSpec? =
        prefs(context).getString(id, null)?.let(AlarmSpec::fromJson)

    fun save(context: Context, spec: AlarmSpec) {
        prefs(context).edit().putString(spec.id, spec.toJson()).apply()
    }

    fun remove(context: Context, id: String) {
        prefs(context).edit().remove(id).apply()
    }
}

object AlarmScheduler {
    private const val TAG = "Alarms"
    const val EXTRA_ID = "com.techenby.alarms.ID"
    const val ACTION_FIRE = "com.techenby.alarms.FIRE"

    /** Returns whether the alarm will ring on the second (exact) or may be late (inexact). */
    fun schedule(context: Context, spec: AlarmSpec): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val fireIntent = firePendingIntent(context, spec.id)
        val triggerAt = maxOf(spec.firesAtMillis, System.currentTimeMillis() + 1000)

        alarmManager.cancel(fireIntent)
        AlarmStore.save(context, spec.copy(firesAtMillis = triggerAt))

        return if (AlarmPermissions.canScheduleExact(context)) {
            val showIntent = launchPendingIntent(context, spec.id, null)
            alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAt, showIntent), fireIntent)
            true
        } else {
            Log.w(TAG, "Exact alarms are not allowed; ${spec.id} may ring late")
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, fireIntent)
            false
        }
    }

    fun cancel(context: Context, id: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(firePendingIntent(context, id))
        AlarmStore.remove(context, id)

        if (AlarmRingService.ringingId == id) {
            context.startService(AlarmRingService.intent(context, AlarmRingService.ACTION_SILENCE, id))
        }
    }

    fun firePendingIntent(context: Context, id: String): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = ACTION_FIRE
            data = Uri.parse("techenby-alarms://fire/${Uri.encode(id)}")
            putExtra(EXTRA_ID, id)
        }

        return PendingIntent.getBroadcast(
            context, id.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** Opens the app, at [url] when given, the same way a notification tap does. */
    fun launchPendingIntent(context: Context, id: String, url: String?): PendingIntent {
        return PendingIntent.getActivity(
            context, ("open:$id").hashCode(), launchIntent(context, url),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun launchIntent(context: Context, url: String?): Intent {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent()

        return intent.apply {
            if (!url.isNullOrEmpty()) putExtra("notification_url", url)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
    }
}

object AlarmPermissions {
    private const val PREFS = "techenby_alarms_permissions"
    private const val ASKED = "asked"

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return alarmManager.canScheduleExactAlarms()
    }

    fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun canUseFullScreen(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 34) return true
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return manager.canUseFullScreenIntent()
    }

    fun authorization(context: Context): String = when {
        canNotify(context) -> "authorized"
        asked(context) -> "denied"
        else -> "notDetermined"
    }

    fun status(context: Context): Map<String, Any> = mapOf(
        "supported" to true,
        "authorization" to authorization(context),
        "exact" to canScheduleExact(context),
        "fullScreen" to canUseFullScreen(context),
    )

    /**
     * Asks for notifications (so the ringing screen can show), then sends the
     * user to the exact-alarm setting if it's off. Emits PermissionChanged.
     */
    fun request(activity: FragmentActivity) {
        if (!canNotify(activity) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            markAsked(activity)
            var launcher: androidx.activity.result.ActivityResultLauncher<String>? = null
            launcher = activity.activityResultRegistry.register(
                "techenby-alarms-notifications",
                ActivityResultContracts.RequestPermission()
            ) {
                launcher?.unregister()
                requestExact(activity)
            }
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }

        requestExact(activity)
    }

    private fun requestExact(activity: FragmentActivity) {
        if (canScheduleExact(activity) || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            AlarmEvents.permissionChanged(authorization(activity))
            return
        }

        var launcher: androidx.activity.result.ActivityResultLauncher<Intent>? = null
        launcher = activity.activityResultRegistry.register(
            "techenby-alarms-exact",
            ActivityResultContracts.StartActivityForResult()
        ) {
            launcher?.unregister()
            AlarmEvents.permissionChanged(authorization(activity))
        }
        launcher.launch(
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${activity.packageName}"))
        )
    }

    private fun asked(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(ASKED, false)

    private fun markAsked(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(ASKED, true).apply()
    }
}

/** Events reach PHP only while the app is running; a stopped alarm still opens its URL. */
object AlarmEvents {
    fun stopped(id: String, url: String?) {
        send("Techenby\\Alarms\\Events\\AlarmStopped", JSONObject().apply {
            put("id", id)
            if (url != null) put("url", url)
        })
    }

    fun repeated(id: String, firesAtMillis: Long) {
        send("Techenby\\Alarms\\Events\\AlarmRepeated", JSONObject().apply {
            put("id", id)
            put("firesAt", firesAtMillis / 1000)
        })
    }

    fun permissionChanged(authorization: String) {
        send("Techenby\\Alarms\\Events\\PermissionChanged", JSONObject().apply {
            put("authorization", authorization)
        })
    }

    private fun send(event: String, payload: JSONObject) {
        Handler(Looper.getMainLooper()).post {
            val activity = MainActivity.instance ?: return@post
            try {
                NativeActionCoordinator.dispatchEvent(activity, event, payload.toString())
            } catch (e: Exception) {
                Log.w("Alarms", "Could not dispatch $event: ${e.message}")
            }
        }
    }
}
