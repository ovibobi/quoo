package com.quoo.app.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RefreshThrottleTest {
  @Test
  fun firstRefreshRunsAndRepeatedRefreshInsideIntervalIsSkipped() {
    val throttle = RefreshThrottle(minIntervalMs = 4_000L)
    assertTrue(throttle.tryStart(nowElapsedMs = 10_000L))
    throttle.finish()
    assertFalse(throttle.tryStart(nowElapsedMs = 10_100L))
    assertFalse(throttle.tryStart(nowElapsedMs = 13_999L))
    assertTrue(throttle.tryStart(nowElapsedMs = 14_000L))
  }

  @Test
  fun refreshIsSkippedWhileAnotherIsInFlight() {
    val throttle = RefreshThrottle(minIntervalMs = 0L)
    assertTrue(throttle.tryStart(nowElapsedMs = 1_000L))
    assertFalse(throttle.tryStart(nowElapsedMs = 2_000L))
    assertFalse(throttle.tryStart(nowElapsedMs = 2_000L, force = true))
    throttle.finish()
    assertTrue(throttle.tryStart(nowElapsedMs = 2_000L))
  }

  @Test
  fun forcedRefreshBypassesIntervalAndResetAllowsImmediateRetry() {
    val throttle = RefreshThrottle(minIntervalMs = 4_000L)
    assertTrue(throttle.tryStart(nowElapsedMs = 1_000L))
    throttle.finish()
    assertTrue(throttle.tryStart(nowElapsedMs = 1_500L, force = true))
    throttle.finish()
    assertFalse(throttle.tryStart(nowElapsedMs = 2_000L))
    throttle.reset()
    assertTrue(throttle.tryStart(nowElapsedMs = 2_000L))
  }
}
