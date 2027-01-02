package com.quoo.app.ui.home

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.quoo.app.R
import com.quoo.app.appearance.AppearancePalette
import com.quoo.app.appearance.WidgetAppearance
import com.quoo.app.appearance.WidgetPalette
import com.quoo.app.appearance.appearanceSummary
import com.quoo.app.media.MediaSessionRepository
import com.quoo.app.media.NowPlayingState
import com.quoo.app.media.formatClockTime
import com.quoo.app.media.livePositionMs
import com.quoo.app.media.progressFraction
import com.quoo.app.system.BatteryOptimizationGuidance
import com.quoo.app.system.KeepAlivePolicy
import com.quoo.app.system.KeepAlivePreferences
import com.quoo.app.system.KeepAliveService
import com.quoo.app.ui.theme.MediaWidgetTheme
import com.quoo.app.ui.widget.MediaWidgetCard
import com.quoo.app.ui.widget.WidgetCardActions
import com.quoo.app.ui.widget.WidgetCardContent
import com.quoo.app.ui.widget.WidgetCardStrings
import com.quoo.app.widget.WidgetPin
import com.quoo.app.widget.WidgetPinOutcome
import kotlinx.coroutines.delay

/**
 * App shell: a live preview of the real styled 4x1 widget using the current app default look and
 * the active media session (or the widget's placeholder state), the Appearance button with the
 * default-look summary, a compact notification-access row and the compact add-widget card.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaWidgetHomeScreen(
  modifier: Modifier = Modifier,
  appearance: WidgetAppearance = WidgetAppearance.DEFAULTS,
  onOpenAppearance: () -> Unit = {},
) {
  val context = LocalContext.current
  var showPinHelp by remember { mutableStateOf(false) }
  var showBatteryBanner by remember {
    mutableStateOf(BatteryOptimizationGuidance.shouldShowBanner(context))
  }
  var keepAliveEnabled by remember { mutableStateOf(KeepAlivePreferences.isEnabled(context)) }
  var notificationsGranted by remember { mutableStateOf(hasNotificationPermission(context)) }
  val notificationPermissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission(),
  ) {
    notificationsGranted = hasNotificationPermission(context)
    // An FGS notification posted while permission was denied is dropped; re-post it now that
    // POST_NOTIFICATIONS is granted.
    if (notificationsGranted && KeepAlivePreferences.isEnabled(context)) {
      KeepAliveService.startIfEnabled(context)
    }
  }
  val lifecycleOwner = context as? LifecycleOwner
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        showBatteryBanner = BatteryOptimizationGuidance.shouldShowBanner(context)
        keepAliveEnabled = KeepAlivePreferences.isEnabled(context)
        val grantedNow = hasNotificationPermission(context)
        if (grantedNow && !notificationsGranted && keepAliveEnabled) {
          KeepAliveService.startIfEnabled(context)
        }
        notificationsGranted = grantedNow
      }
    }
    lifecycleOwner?.lifecycle?.addObserver(observer)
    onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
  }
  LaunchedEffect(keepAliveEnabled, notificationsGranted) {
    if (KeepAlivePolicy.shouldAutoPromptNotifications(
        apiLevel = Build.VERSION.SDK_INT,
        enabled = keepAliveEnabled,
        granted = notificationsGranted,
        alreadyPrompted = KeepAlivePreferences.wasNotificationPromptShown(context),
      )
    ) {
      // Persist before launching so rotations and returning from Appearance don't re-prompt.
      KeepAlivePreferences.markNotificationPromptShown(context)
      notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
  }
  val addedMessage = stringResource(R.string.home_add_widget_added)
  val onAddWidget: () -> Unit = {
    if (!WidgetPin.isSupported(context)) {
      showPinHelp = true
    } else {
      val started = WidgetPin.request(context) { outcome ->
        when (outcome) {
          WidgetPinOutcome.ADDED -> Toast.makeText(context, addedMessage, Toast.LENGTH_SHORT).show()
          WidgetPinOutcome.REFUSED -> showPinHelp = true
          WidgetPinOutcome.LAUNCHED_UI -> Unit
        }
      }
      if (!started) showPinHelp = true
    }
  }
  val mediaState by MediaSessionRepository.state.collectAsState()
  val systemDark = isSystemInDarkTheme()
  val palette = remember(appearance, systemDark) {
    AppearancePalette.resolve(appearance, systemDark)
  }
  val summary = remember(appearance, systemDark) {
    appearanceSummary(appearance, systemDark)
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    topBar = { TopAppBar(title = { Text(stringResource(R.string.app_name)) }) },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .padding(innerPadding)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = stringResource(R.string.home_headline),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = stringResource(R.string.home_summary),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      HomeWidgetStage(palette = palette, state = mediaState)
      HomeAppearanceButton(summary = summary, onClick = onOpenAppearance)
      Text(
        text = stringResource(R.string.home_appearance_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 2.dp),
      )
      NotificationAccessRow(
        enabled = mediaState.listenerEnabled,
        onManageAccess = { openNotificationAccessSettings(context) },
      )
      KeepAliveSettingCard(
        enabled = keepAliveEnabled,
        needsNotificationPermission = keepAliveEnabled && !notificationsGranted,
        onToggle = { checked ->
          keepAliveEnabled = checked
          KeepAliveService.setEnabled(context, checked)
        },
        onAllowNotifications = {
          when (KeepAlivePolicy.notificationPermissionAction(
            apiLevel = Build.VERSION.SDK_INT,
            enabled = true,
            granted = notificationsGranted,
            alreadyPrompted = KeepAlivePreferences.wasNotificationPromptShown(context),
            shouldShowRationale = shouldShowNotificationRationale(context),
          )) {
            KeepAlivePolicy.NotificationPermissionAction.REQUEST -> {
              KeepAlivePreferences.markNotificationPromptShown(context)
              notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            KeepAlivePolicy.NotificationPermissionAction.OPEN_SETTINGS ->
              openNotificationSettings(context)
            KeepAlivePolicy.NotificationPermissionAction.NONE ->
              notificationsGranted = hasNotificationPermission(context)
          }
        },
      )
      if (showBatteryBanner) {
        BatteryOptimizationBanner(
          onOpenSettings = {
            BatteryOptimizationGuidance.openBatterySettings(context)
          },
          onDismiss = {
            BatteryOptimizationGuidance.markBannerDismissed(context)
            showBatteryBanner = false
          },
        )
      }
      AddWidgetCard(
        onAddWidget = onAddWidget,
      )
      Spacer(Modifier.height(4.dp))
    }
  }

  if (showPinHelp) {
    AlertDialog(
      onDismissRequest = { showPinHelp = false },
      title = { Text(stringResource(R.string.home_pin_unavailable_title)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(stringResource(R.string.home_pin_unavailable_body))
          Text(
            text = stringResource(R.string.home_pin_permission_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            showPinHelp = false
            openAppSettings(context)
          },
        ) {
          Text(stringResource(R.string.home_pin_open_settings))
        }
      },
      dismissButton = {
        TextButton(onClick = { showPinHelp = false }) {
          Text(stringResource(R.string.home_pin_close))
        }
      },
    )
  }
}

@Composable
private fun HomeWidgetStage(palette: WidgetPalette, state: NowPlayingState) {
  val caption = stringResource(R.string.home_widget_caption).uppercase()
  val stageBrush = remember {
    Brush.linearGradient(
      listOf(
        Color(0xFF3A3F54),
        Color(0xFF5B416F),
        Color(0xFF27415B),
      ),
    )
  }
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(20.dp))
      .background(stageBrush)
      .padding(start = 10.dp, end = 10.dp, top = 9.dp, bottom = 12.dp)
      .testTag("home_widget_stage"),
  ) {
    Text(
      text = caption,
      style = MaterialTheme.typography.labelSmall,
      fontWeight = FontWeight.Bold,
      letterSpacing = 1.sp,
      color = Color.White.copy(alpha = 0.72f),
      modifier = Modifier
        .align(Alignment.End)
        .padding(end = 2.dp, bottom = 6.dp),
    )
    HomeWidgetCard(palette = palette, state = state)
  }
}

@Composable
private fun HomeWidgetCard(palette: WidgetPalette, state: NowPlayingState) {
  val strings = WidgetCardStrings(
    albumArtDescription = stringResource(R.string.widget_album_art),
    musicNoteDescription = stringResource(R.string.widget_music_note),
    previousDescription = stringResource(R.string.widget_previous),
    playDescription = stringResource(R.string.widget_play),
    pauseDescription = stringResource(R.string.widget_pause),
    nextDescription = stringResource(R.string.widget_next),
  )
  if (state.listenerEnabled && state.hasSession) {
    val unknownTitle = stringResource(R.string.widget_unknown_title)
    val unknownArtist = stringResource(R.string.widget_unknown_artist)
    val anchorElapsedAtMs = remember(
      state.packageName,
      state.title,
      state.isPlaying,
      state.positionMs,
      state.durationMs,
    ) {
      SystemClock.elapsedRealtime()
    }
    var tickElapsedAtMs by remember { mutableLongStateOf(anchorElapsedAtMs) }
    LaunchedEffect(state.isPlaying, anchorElapsedAtMs) {
      tickElapsedAtMs = anchorElapsedAtMs
      while (state.isPlaying) {
        delay(500L)
        tickElapsedAtMs = SystemClock.elapsedRealtime()
      }
    }
    val positionMs = livePositionMs(
      state = state,
      elapsedSinceStateMs = (tickElapsedAtMs - anchorElapsedAtMs).coerceAtLeast(0L),
    )
    val title = state.title?.takeIf { it.isNotBlank() } ?: unknownTitle
    val artist = state.artist?.takeIf { it.isNotBlank() } ?: state.appLabel ?: unknownArtist
    val durationMs = state.durationMs
    val content = WidgetCardContent.NowPlaying(
      title = title,
      artist = artist,
      elapsed = formatClockTime(positionMs),
      total = if (durationMs > 0L) " / " + formatClockTime(durationMs) else "",
      progress = progressFraction(positionMs, durationMs) ?: 0f,
      isPlaying = state.isPlaying,
      artwork = remember(state.artwork) { state.artwork?.asImageBitmap() },
      appBadge = remember(state.appBadge) { state.appBadge?.asImageBitmap() },
      canPrevious = state.canSkipPrevious,
      canTogglePlayPause = state.canTogglePlayPause,
      canNext = state.canSkipNext,
    )
    MediaWidgetCard(
      palette = palette,
      content = content,
      actions = WidgetCardActions(
        onPrevious = { MediaSessionRepository.skipPrevious() },
        onTogglePlayPause = { MediaSessionRepository.togglePlayPause() },
        onNext = { MediaSessionRepository.skipNext() },
      ),
      strings = strings,
      tag = "home_widget_preview",
    )
  } else {
    val titleRes =
      if (!state.listenerEnabled) R.string.widget_need_access_title else R.string.widget_nothing_playing_title
    val bodyRes =
      if (!state.listenerEnabled) R.string.widget_need_access_body else R.string.widget_nothing_playing_body
    MediaWidgetCard(
      palette = palette,
      content = WidgetCardContent.Placeholder(
        title = stringResource(titleRes),
        body = stringResource(bodyRes),
      ),
      strings = strings,
      tag = "home_widget_preview",
    )
  }
}

@Composable
private fun HomeAppearanceButton(summary: String, onClick: () -> Unit) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("home_appearance_card")
      .clickable(role = Role.Button, onClick = onClick),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 13.dp, vertical = 11.dp),
      horizontalArrangement = Arrangement.spacedBy(11.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier = Modifier
          .size(32.dp)
          .clip(RoundedCornerShape(10.dp))
          .background(Color(0xFF7C5CFF)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          painter = painterResource(R.drawable.ic_sliders),
          contentDescription = null,
          tint = Color.White,
          modifier = Modifier.size(17.dp),
        )
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = stringResource(R.string.home_appearance_title),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = stringResource(R.string.home_appearance_default_summary, summary),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Icon(
        painter = painterResource(R.drawable.ic_chevron_right),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun NotificationAccessRow(enabled: Boolean, onManageAccess: () -> Unit) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("home_notification_access"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 12.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier = Modifier
          .size(8.dp)
          .clip(CircleShape)
          .background(if (enabled) Color(0xFF42D17A) else Color(0xFFF4C98C)),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = stringResource(R.string.home_notification_title),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = stringResource(
            if (enabled) R.string.home_notification_active else R.string.home_notification_off,
          ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
      TextButton(onClick = onManageAccess) {
        Text(stringResource(if (enabled) R.string.home_access_manage else R.string.home_access_allow))
      }
    }
  }
}

@Composable
private fun KeepAliveSettingCard(
  enabled: Boolean,
  needsNotificationPermission: Boolean,
  onToggle: (Boolean) -> Unit,
  onAllowNotifications: () -> Unit,
) {
  val title = stringResource(R.string.keep_alive_title)
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("home_keep_alive_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(start = 12.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = stringResource(R.string.keep_alive_description),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (needsNotificationPermission) {
          Text(
            text = stringResource(R.string.keep_alive_permission_needed),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
          )
          TextButton(
            onClick = onAllowNotifications,
            modifier = Modifier.testTag("home_keep_alive_allow_notifications"),
          ) {
            Text(stringResource(R.string.keep_alive_allow_notifications))
          }
        }
      }
      Switch(
        checked = enabled,
        onCheckedChange = onToggle,
        modifier = Modifier
          .testTag("home_keep_alive_switch")
          .semantics { contentDescription = title },
      )
    }
  }
}

@Composable
private fun AddWidgetCard(onAddWidget: () -> Unit) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("home_add_widget_card"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp),
      verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
      Text(
        text = stringResource(R.string.home_add_widget_title),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
      )
      StepText(stringResource(R.string.home_step_1))
      StepText(stringResource(R.string.home_step_2))
      StepText(stringResource(R.string.home_step_3))
      Spacer(Modifier.height(4.dp))
      Button(
        onClick = onAddWidget,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("home_add_widget_button"),
      ) {
        Text(stringResource(R.string.home_add_widget_button))
      }
    }
  }
}

@Composable
private fun BatteryOptimizationBanner(
  onOpenSettings: () -> Unit,
  onDismiss: () -> Unit,
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("home_battery_banner"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
  ) {
    Column(
      modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 7.dp, bottom = 4.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier = Modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(Color(0xFFF4C98C)),
        )
        Text(
          text = stringResource(R.string.home_battery_banner_title),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.weight(1f),
        )
        TextButton(
          onClick = onDismiss,
          modifier = Modifier.testTag("home_battery_banner_dismiss"),
        ) {
          Text(stringResource(R.string.home_battery_banner_dismiss))
        }
      }
      Text(
        text = stringResource(R.string.home_battery_banner_body),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 18.dp, end = 9.dp),
      )
      TextButton(
        onClick = onOpenSettings,
        modifier = Modifier
          .padding(start = 10.dp)
          .testTag("home_battery_banner_open"),
      ) {
        Text(stringResource(R.string.home_battery_banner_open))
      }
    }
  }
}

@Composable
private fun StepText(text: String) {
  Text(
    text = text,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

private fun hasNotificationPermission(context: Context): Boolean =
  KeepAliveService.isNotificationPermissionGranted(context)

private fun shouldShowNotificationRationale(context: Context): Boolean {
  val activity = context.findActivity() ?: return false
  return ActivityCompat.shouldShowRequestPermissionRationale(
    activity,
    Manifest.permission.POST_NOTIFICATIONS,
  )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}

private fun openNotificationSettings(context: Context) {
  val notificationSettings = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  if (runCatching { context.startActivity(notificationSettings) }.isSuccess) return
  val details = Intent(
    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
    Uri.parse("package:" + context.packageName),
  ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  runCatching { context.startActivity(details) }
    .onFailure {
      runCatching {
        context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      }
    }
}

private fun openNotificationAccessSettings(context: Context) {
  val notificationAccess = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  runCatching { context.startActivity(notificationAccess) }
    .onFailure {
      runCatching {
        context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      }
    }
}

private fun openAppSettings(context: Context) {
  // Try Xiaomi/MIUI/HyperOS's permission editor first: it exposes the "Home screen shortcuts"
  // special permission that requestPinAppWidget is gated on. Fall back to standard App info.
  val miuiPermissions = Intent("miui.intent.action.APP_PERM_EDITOR").apply {
    setClassName(
      "com.miui.securitycenter",
      "com.miui.permcenter.permissions.PermissionsEditorActivity",
    )
    putExtra("extra_pkgname", context.packageName)
    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  }
  if (runCatching { context.startActivity(miuiPermissions) }.isSuccess) return
  val details = Intent(
    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
    Uri.parse("package:" + context.packageName),
  ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  runCatching { context.startActivity(details) }
    .onFailure {
      runCatching {
        context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
      }
    }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
fun MediaWidgetHomeScreenPreview() {
  MediaWidgetTheme { MediaWidgetHomeScreen() }
}
