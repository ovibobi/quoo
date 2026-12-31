package com.quoo.app.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/**
 * One-time in-app guidance for keeping the widget alive on HyperOS: checks whether battery
 * optimizations are ignored for this app and remembers whether the banner has been dismissed.
 *
 * Only the explicit Dismiss action marks the banner dismissed for good; opening battery settings
 * leaves it eligible to reappear if Quoo is still not exempt when the user returns.
 */
object BatteryOptimizationGuidance {
  const val PREFS_NAME = "widget_refresh_guidance"
  const val KEY_BANNER_DISMISSED = "battery_banner_dismissed"

  /** Pure visibility decision: only show while battery optimizations are not ignored and not dismissed. */
  fun shouldShowBanner(ignoringBatteryOptimizations: Boolean, dismissed: Boolean): Boolean =
    !ignoringBatteryOptimizations && !dismissed

  fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
    return powerManager.isIgnoringBatteryOptimizations(context.packageName)
  }

  fun isBannerDismissed(context: Context): Boolean =
    prefs(context).getBoolean(KEY_BANNER_DISMISSED, false)

  fun markBannerDismissed(context: Context) {
    prefs(context).edit().putBoolean(KEY_BANNER_DISMISSED, true).apply()
  }

  fun shouldShowBanner(context: Context): Boolean =
    shouldShowBanner(isIgnoringBatteryOptimizations(context), isBannerDismissed(context))

  /**
   * Opens the system battery-optimization list, falling back to this app's details and then general
   * settings. Does not need the restricted REQUEST_IGNORE_BATTERY_OPTIMIZATIONS permission.
   */
  fun openBatterySettings(context: Context) {
    val batterySettings = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (runCatching { context.startActivity(batterySettings) }.isSuccess) return
    val details = Intent(
      Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
      Uri.parse("package:" + context.packageName),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (runCatching { context.startActivity(details) }.isSuccess) return
    runCatching {
      context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
  }

  private fun prefs(context: Context) =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
