package com.quoo.app.media

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationRefreshDebouncerTest {
  private class FakeScheduler : NotificationRefreshDebouncer.Scheduler {
    private class Entry(
      val dueAtMs: Long,
      val action: () -> Unit,
    ) {
      var cancelled = false
    }

    private val entries = mutableListOf<Entry>()
    private var nowMs = 0L

    override fun schedule(
      delayMs: Long,
      action: () -> Unit,
    ): NotificationRefreshDebouncer.Cancellable {
      val entry = Entry(nowMs + delayMs, action)
      entries += entry
      return NotificationRefreshDebouncer.Cancellable { entry.cancelled = true }
    }

    fun advanceBy(deltaMs: Long) {
      nowMs += deltaMs
      val due = entries.filter { !it.cancelled && it.dueAtMs <= nowMs }.sortedBy { it.dueAtMs }
      due.forEach {
        entries.remove(it)
        it.action()
      }
    }
  }

  @Test
  fun rapidNotificationEventsCollapseIntoOneRefreshAfterDebounce() {
    val scheduler = FakeScheduler()
    var refreshes = 0
    val debouncer = NotificationRefreshDebouncer(400L, scheduler) { refreshes++ }

    debouncer.onMediaNotification()
    scheduler.advanceBy(100L)
    debouncer.onMediaNotification()
    scheduler.advanceBy(100L)
    debouncer.onMediaNotification()
    scheduler.advanceBy(399L)
    assertEquals(0, refreshes)

    scheduler.advanceBy(1L)
    assertEquals(1, refreshes)
  }

  @Test
  fun notificationAfterQuietPeriodSchedulesAnotherRefresh() {
    val scheduler = FakeScheduler()
    var refreshes = 0
    val debouncer = NotificationRefreshDebouncer(400L, scheduler) { refreshes++ }

    debouncer.onMediaNotification()
    scheduler.advanceBy(400L)
    assertEquals(1, refreshes)

    debouncer.onMediaNotification()
    scheduler.advanceBy(400L)
    assertEquals(2, refreshes)
  }

  @Test
  fun cancelDropsPendingRefresh() {
    val scheduler = FakeScheduler()
    var refreshes = 0
    val debouncer = NotificationRefreshDebouncer(400L, scheduler) { refreshes++ }

    debouncer.onMediaNotification()
    scheduler.advanceBy(200L)
    debouncer.cancel()
    scheduler.advanceBy(1_000L)
    assertEquals(0, refreshes)

    debouncer.onMediaNotification()
    scheduler.advanceBy(400L)
    assertEquals(1, refreshes)
  }
}
