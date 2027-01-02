package com.quoo.app.system

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeepAliveServiceTest {
  private fun settings(backing: MutableMap<String, Boolean>) =
    KeepAliveSettings(read = { backing[it] }, write = { key, value -> backing[key] = value })

  @Test
  fun settingDefaultsOnAndPromptFlagDefaultsOff() {
    val store = settings(mutableMapOf())
    assertTrue(KeepAlivePolicy.DEFAULT_ENABLED)
    assertTrue(store.isEnabled())
    assertFalse(KeepAlivePolicy.DEFAULT_NOTIFICATION_PROMPTED)
    assertFalse(store.wasNotificationPromptShown())
  }

  @Test
  fun settingAndPromptFlagPersistAcrossInstances() {
    val backing = mutableMapOf<String, Boolean>()
    val first = settings(backing)
    first.setEnabled(false)
    first.markNotificationPromptShown()
    val second = settings(backing)
    assertFalse(second.isEnabled())
    assertTrue(second.wasNotificationPromptShown())

    second.setEnabled(true)
    assertTrue(settings(backing).isEnabled())
  }

  @Test
  fun serviceRunsOnlyWhileEnabled() {
    assertTrue(KeepAlivePolicy.shouldRunService(enabled = true))
    assertFalse(KeepAlivePolicy.shouldRunService(enabled = false))
  }

  @Test
  fun notificationPermissionGrantedBeforeAndroid13OrWhenGranted() {
    assertTrue(KeepAlivePolicy.isNotificationPermissionGranted(apiLevel = 32, granted = false))
    assertTrue(KeepAlivePolicy.isNotificationPermissionGranted(apiLevel = 33, granted = true))
    assertFalse(KeepAlivePolicy.isNotificationPermissionGranted(apiLevel = 33, granted = false))
    assertFalse(KeepAlivePolicy.isNotificationPermissionGranted(apiLevel = 36, granted = false))
  }

  @Test
  fun autoPromptAtMostOnceWhileEnabledAndNotGranted() {
    assertTrue(
      KeepAlivePolicy.shouldAutoPromptNotifications(
        apiLevel = 36, enabled = true, granted = false, alreadyPrompted = false,
      ),
    )
    assertFalse(
      KeepAlivePolicy.shouldAutoPromptNotifications(
        apiLevel = 36, enabled = true, granted = false, alreadyPrompted = true,
      ),
    )
    assertFalse(
      KeepAlivePolicy.shouldAutoPromptNotifications(
        apiLevel = 36, enabled = false, granted = false, alreadyPrompted = false,
      ),
    )
    assertFalse(
      KeepAlivePolicy.shouldAutoPromptNotifications(
        apiLevel = 36, enabled = true, granted = true, alreadyPrompted = false,
      ),
    )
    assertFalse(
      KeepAlivePolicy.shouldAutoPromptNotifications(
        apiLevel = 32, enabled = true, granted = false, alreadyPrompted = false,
      ),
    )
  }

  @Test
  fun explicitPermissionActionRequestsOrFallsBackToSettingsWhenPermanentlyDenied() {
    assertEquals(
      KeepAlivePolicy.NotificationPermissionAction.NONE,
      KeepAlivePolicy.notificationPermissionAction(
        apiLevel = 36, enabled = false, granted = false, alreadyPrompted = true,
        shouldShowRationale = false,
      ),
    )
    assertEquals(
      KeepAlivePolicy.NotificationPermissionAction.NONE,
      KeepAlivePolicy.notificationPermissionAction(
        apiLevel = 36, enabled = true, granted = true, alreadyPrompted = true,
        shouldShowRationale = false,
      ),
    )
    assertEquals(
      KeepAlivePolicy.NotificationPermissionAction.REQUEST,
      KeepAlivePolicy.notificationPermissionAction(
        apiLevel = 36, enabled = true, granted = false, alreadyPrompted = false,
        shouldShowRationale = false,
      ),
    )
    assertEquals(
      KeepAlivePolicy.NotificationPermissionAction.REQUEST,
      KeepAlivePolicy.notificationPermissionAction(
        apiLevel = 36, enabled = true, granted = false, alreadyPrompted = true,
        shouldShowRationale = true,
      ),
    )
    assertEquals(
      KeepAlivePolicy.NotificationPermissionAction.OPEN_SETTINGS,
      KeepAlivePolicy.notificationPermissionAction(
        apiLevel = 36, enabled = true, granted = false, alreadyPrompted = true,
        shouldShowRationale = false,
      ),
    )
  }
}
