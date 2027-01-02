package com.quoo.app.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.quoo.app.media.MediaSessionRepository
import com.quoo.app.system.KeepAliveService

/**
 * Process entry point after a reboot or app update: refresh the active media sessions (throttled)
 * and send a full update to every bound widget so the launcher's cached base RemoteViews are
 * rebuilt with the current state.
 */
class WidgetRefreshReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    when (intent?.action) {
      Intent.ACTION_BOOT_COMPLETED,
      Intent.ACTION_MY_PACKAGE_REPLACED,
      -> {
        val app = context.applicationContext
        MediaSessionRepository.refresh(app)
        MediaWidgetRenderer.resync(app, forceFull = true, refreshRepository = false)
        // BOOT_COMPLETED / MY_PACKAGE_REPLACED are allowed background FGS-start exemptions.
        KeepAliveService.startIfEnabled(app)
      }
    }
  }
}
