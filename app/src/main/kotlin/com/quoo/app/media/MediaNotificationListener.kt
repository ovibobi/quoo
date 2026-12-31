package com.quoo.app.media

import android.app.Notification
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.quoo.app.widget.MediaWidgetRenderer

/**
 * Notification listener whose only job is to give Quoo access to the system's active
 * media sessions (the same ones that power the media controls in the notification shade).
 *
 * The system binds this service after the user enables "Quoo" under system
 * **Notification access**. Once bound, [MediaSessionRepository] can call
 * `MediaSessionManager.getActiveSessions()` and receive `OnActiveSessionsChangedListener`
 * callbacks for every player exposing a media session.
 */
class MediaNotificationListener : NotificationListenerService() {
  private val refreshHandler = Handler(Looper.getMainLooper())
  private val refreshDebouncer = NotificationRefreshDebouncer(
    debounceMs = REFRESH_DEBOUNCE_MS,
    scheduler = HandlerRefreshScheduler(refreshHandler),
  ) {
    MediaSessionRepository.refresh(applicationContext)
  }

  override fun onListenerConnected() {
    super.onListenerConnected()
    MediaSessionRepository.onListenerConnected(applicationContext)
    // The listener (re)binding may follow a process restart or the system reconnecting us while the
    // home screen is showing: refresh and full-update bound widgets from the freshly loaded state.
    MediaWidgetRenderer.onNotificationListenerReconnected(applicationContext)
  }

  override fun onListenerDisconnected() {
    super.onListenerDisconnected()
    refreshDebouncer.cancel()
    MediaSessionRepository.onListenerDisconnected(applicationContext)
  }

  override fun onNotificationPosted(sbn: StatusBarNotification?) {
    if (isMediaNotification(sbn?.notification)) refreshDebouncer.onMediaNotification()
  }

  override fun onNotificationRemoved(sbn: StatusBarNotification?) {
    if (isMediaNotification(sbn?.notification)) refreshDebouncer.onMediaNotification()
  }

  override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: RankingMap?, reason: Int) {
    if (isMediaNotification(sbn?.notification)) refreshDebouncer.onMediaNotification()
  }

  override fun onUnbind(intent: Intent?): Boolean {
    refreshDebouncer.cancel()
    return super.onUnbind(intent)
  }

  override fun onDestroy() {
    refreshDebouncer.cancel()
    super.onDestroy()
  }

  private fun isMediaNotification(notification: Notification?): Boolean {
    if (notification == null) return false
    if (notification.category == Notification.CATEGORY_TRANSPORT) return true
    val extras = notification.extras ?: return false
    if (extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return true
    val template = extras.getString(Notification.EXTRA_TEMPLATE)
    return template?.contains("MediaStyle") == true
  }

  private companion object {
    const val REFRESH_DEBOUNCE_MS = 400L
  }
}

private class HandlerRefreshScheduler(private val handler: Handler) :
  NotificationRefreshDebouncer.Scheduler {
  override fun schedule(
    delayMs: Long,
    action: () -> Unit,
  ): NotificationRefreshDebouncer.Cancellable {
    val runnable = Runnable(action)
    handler.postDelayed(runnable, delayMs)
    return NotificationRefreshDebouncer.Cancellable { handler.removeCallbacks(runnable) }
  }
}

/**
 * Collapses a burst of media notification events into a single [refresh] after [debounceMs] of
 * quiet. Only the latest scheduled callback runs; cancelling drops any pending refresh.
 */
internal class NotificationRefreshDebouncer(
  private val debounceMs: Long,
  private val scheduler: Scheduler,
  private val refresh: () -> Unit,
) {
  internal interface Scheduler {
    fun schedule(delayMs: Long, action: () -> Unit): Cancellable
  }

  internal fun interface Cancellable {
    fun cancel()
  }

  private var pending: Cancellable? = null

  fun onMediaNotification() {
    pending?.cancel()
    var scheduled: Cancellable? = null
    scheduled = scheduler.schedule(debounceMs) {
      if (pending === scheduled) {
        pending = null
        refresh()
      }
    }
    pending = scheduled
  }

  fun cancel() {
    pending?.cancel()
    pending = null
  }
}
