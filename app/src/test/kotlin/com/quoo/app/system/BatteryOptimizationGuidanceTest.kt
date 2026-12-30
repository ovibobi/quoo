package com.quoo.app.system

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryOptimizationGuidanceTest {
  @Test
  fun bannerShownOnlyWhenOptimizationsNotIgnoredAndNotDismissed() {
    assertTrue(
      BatteryOptimizationGuidance.shouldShowBanner(
        ignoringBatteryOptimizations = false,
        dismissed = false,
      ),
    )
    assertFalse(
      BatteryOptimizationGuidance.shouldShowBanner(
        ignoringBatteryOptimizations = true,
        dismissed = false,
      ),
    )
    assertFalse(
      BatteryOptimizationGuidance.shouldShowBanner(
        ignoringBatteryOptimizations = false,
        dismissed = true,
      ),
    )
    assertFalse(
      BatteryOptimizationGuidance.shouldShowBanner(
        ignoringBatteryOptimizations = true,
        dismissed = true,
      ),
    )
  }

  @Test
  fun openingBatterySettingsDoesNotDismissBannerUntilWhitelistedOrExplicitDismiss() {
    // Returning from system settings without whitelisting Quoo: still not ignored, not dismissed.
    assertTrue(
      BatteryOptimizationGuidance.shouldShowBanner(
        ignoringBatteryOptimizations = false,
        dismissed = false,
      ),
    )
    // Whitelisted in settings: hidden automatically.
    assertFalse(
      BatteryOptimizationGuidance.shouldShowBanner(
        ignoringBatteryOptimizations = true,
        dismissed = false,
      ),
    )
    // Explicit Dismiss: stays hidden even if still optimized.
    assertFalse(
      BatteryOptimizationGuidance.shouldShowBanner(
        ignoringBatteryOptimizations = false,
        dismissed = true,
      ),
    )
  }
}
