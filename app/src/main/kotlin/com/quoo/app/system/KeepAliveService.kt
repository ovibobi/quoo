package com.quoo.app.system

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.quoo.app.MainActivity
import com.quoo.app.R

/**
 * Pure start/stop and notification-permission decisions for the optional keep-alive foreground
 * service, kept free of Android types so they can be unit tested on the JVM.
 */
object KeepAlivePolicy {
  /** Default ON so the widget keep-alive fix applies out of the box. */
  const val DEFAULT_ENABLED = true
  /** The automatic notification-permission prompt runs at most once unless the user taps again. */
  const val DEFAULT_NOTIFICATION_PROMPTED = false

  /** The service runs only while the setting is enabled; OFF falls back to best-effort refresh. */
  fun shouldRunService(enabled: Boolean): Boolean = enabled

  /** POST_NOTIFICATIONS is only required (and requestable) on Android 13+. */
  fun isNotificationPermissionGranted(apiLevel: Int, granted: Boolean): Boolean =
    apiLevel < 33 || granted

  /** Auto-prompt at most once while enabled and still missing POST_NOTIFICATIONS. */
  fun shouldAutoPromptNotifications(
    apiLevel: Int,
    enabled: Boolean,
    granted: Boolean,
    alreadyPrompted: Boolean,
  ): Boolean = enabled && !isNotificationPermissionGranted(apiLevel, granted) && !alreadyPrompted

  enum class NotificationPermissionAction { NONE, REQUEST, OPEN_SETTINGS }

  /**
   * Explicit "Allow notifications" action: request while the system still allows the dialog
   * (never asked, or rationale should be shown), otherwise open the app's notification settings
   * after a permanent denial.
   */
  fun notificationPermissionAction(
    apiLevel: Int,
    enabled: Boolean,
    granted: Boolean,
    alreadyPrompted: Boolean,
    shouldShowRationale: Boolean,
  ): NotificationPermissionAction = when {
    !enabled || isNotificationPermissionGranted(apiLevel, granted) ->
      NotificationPermissionAction.NONE
    !alreadyPrompted || shouldShowRationale -> NotificationPermissionAction.REQUEST
    else -> NotificationPermissionAction.OPEN_SETTINGS
  }
}

/**
 * Pure read/write logic for the keep-alive preferences (default ON, prompt-shown flag). The Android
 * layer supplies SharedPreferences reads/writes; unit tests supply an in-memory map.
 */
class KeepAliveSettings(
  private val read: (String) -> Boolean?,
  private val write: (String, Boolean) -> Unit,
) {
  fun isEnabled(): Boolean = read(KEY_ENABLED) ?: KeepAlivePolicy.DEFAULT_ENABLED
  fun setEnabled(enabled: Boolean) = write(KEY_ENABLED, enabled)

  fun wasNotificationPromptShown(): Boolean =
    read(KEY_NOTIFICATION_PROMPTED) ?: KeepAlivePolicy.DEFAULT_NOTIFICATION_PROMPTED
  fun markNotificationPromptShown() = write(KEY_NOTIFICATION_PROMPTED, true)

  companion object {
    const val PREFS_NAME = "widget_keep_alive"
    const val KEY_ENABLED = "keep_alive_enabled"
    const val KEY_NOTIFICATION_PROMPTED = "notification_permission_prompted"
  }
}

/** SharedPreferences persistence for the keep-alive setting (default ON) and prompt flag. */
object KeepAlivePreferences {
  const val PREFS_NAME = KeepAliveSettings.PREFS_NAME
  const val KEY_ENABLED = KeepAliveSettings.KEY_ENABLED

  fun isEnabled(context: Context): Boolean = settings(context).isEnabled()

  fun setEnabled(context: Context, enabled: Boolean) = settings(context).setEnabled(enabled)

  fun wasNotificationPromptShown(context: Context): Boolean =
    settings(context).wasNotificationPromptShown()

  fun markNotificationPromptShown(context: Context) =
    settings(context).markNotificationPromptShown()

  private fun settings(context: Context): KeepAliveSettings {
    val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return KeepAliveSettings(
      read = { key -> if (prefs.contains(key)) prefs.getBoolean(key, false) else null },
      write = { key, value -> prefs.edit().putBoolean(key, value).apply() },
    )
  }
}

/**
 * Minimal foreground service that keeps the Quoo process alive so the media session listener's
 * in-process refresh callbacks and ticker timers keep updating the home-screen widget after the
 * screen turns off / HyperOS would otherwise freeze the process. Uses a silent, low-importance
 * ongoing notification; stopping the setting stops the service and removes the notification.
 */
class KeepAliveService : Service() {
  override fun onBind(intent: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    ensureChannel()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (!KeepAlivePolicy.shouldRunService(KeepAlivePreferences.isEnabled(this))) {
      stopSelf()
      return START_NOT_STICKY
    }
    if (!startForegroundNotification()) return START_NOT_STICKY
    return START_STICKY
  }

  override fun onDestroy() {
    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    super.onDestroy()
  }

  private fun startForegroundNotification(): Boolean {
    val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
    } else {
      0
    }
    return try {
      ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
      true
    } catch (e: RuntimeException) {
      // e.g. SecurityException if the FGS type/permission is unavailable; don't crash the app.
      Log.w(TAG, "Could not start keep-alive foreground notification", e)
      stopSelf()
      false
    }
  }

  private fun ensureChannel() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    if (manager.getNotificationChannel(CHANNEL_ID) != null) return
    val channel = NotificationChannel(
      CHANNEL_ID,
      getString(R.string.keep_alive_channel_name),
      NotificationManager.IMPORTANCE_LOW,
    ).apply {
      description = getString(R.string.keep_alive_channel_description)
      setSound(null, null)
      enableVibration(false)
      setShowBadge(false)
    }
    manager.createNotificationChannel(channel)
  }

  private fun buildNotification() = NotificationCompat.Builder(this, CHANNEL_ID)
    .setSmallIcon(R.drawable.ic_stat_quoo)
    .setLargeIcon(Icon.createWithResource(this, R.mipmap.ic_launcher))
    .setContentTitle(getString(R.string.keep_alive_notification_title))
    .setContentText(getString(R.string.keep_alive_notification_text))
    .setContentIntent(openAppIntent())
    .setOngoing(true)
    .setOnlyAlertOnce(true)
    .setSilent(true)
    .setShowWhen(false)
    .setCategory(NotificationCompat.CATEGORY_SERVICE)
    .setPriority(NotificationCompat.PRIORITY_LOW)
    .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
    .build()

  private fun openAppIntent(): PendingIntent {
    val intent = Intent(this, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    return PendingIntent.getActivity(
      this,
      0,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  companion object {
    private const val TAG = "KeepAliveService"
    const val CHANNEL_ID = "quoo_keep_alive"
    const val NOTIFICATION_ID = 1001

    /** Starts the service if the setting is ON; ignores Android 12+ background-start denials. */
    fun startIfEnabled(context: Context) {
      val app = context.applicationContext
      if (!KeepAlivePolicy.shouldRunService(KeepAlivePreferences.isEnabled(app))) return
      try {
        ContextCompat.startForegroundService(app, Intent(app, KeepAliveService::class.java))
      } catch (e: RuntimeException) {
        // ForegroundServiceStartNotAllowedException on Android 12+ when started from the
        // background; retried next time the app enters the foreground or on boot.
        Log.w(TAG, "Keep-alive foreground service start not allowed", e)
      }
    }

    /** Stops the service and removes its ongoing notification. */
    fun stop(context: Context) {
      val app = context.applicationContext
      runCatching { app.stopService(Intent(app, KeepAliveService::class.java)) }
        .onFailure { Log.w(TAG, "Could not stop keep-alive service", it) }
      (app.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)
        ?.cancel(NOTIFICATION_ID)
    }

    /** Persists the setting and applies it immediately. */
    fun setEnabled(context: Context, enabled: Boolean) {
      KeepAlivePreferences.setEnabled(context, enabled)
      if (enabled) startIfEnabled(context) else stop(context)
    }

    /** True when POST_NOTIFICATIONS is granted (always true before Android 13). */
    fun isNotificationPermissionGranted(context: Context): Boolean {
      val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(
          context,
          android.Manifest.permission.POST_NOTIFICATIONS,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
      return KeepAlivePolicy.isNotificationPermissionGranted(
        apiLevel = Build.VERSION.SDK_INT,
        granted = granted,
      )
    }
  }
}
