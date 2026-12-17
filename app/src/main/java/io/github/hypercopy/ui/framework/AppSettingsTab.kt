package io.github.hypercopy.ui.framework

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import io.github.hypercopy.R
import io.github.hypercopy.data.settings.JumpNotificationMode
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.data.systemlink.AndroidUser
import io.github.hypercopy.mail.MailCodePoller
import io.github.hypercopy.notify.AppNotificationChannels
import io.github.hypercopy.ui.activities.AppListActivity
import io.github.hypercopy.ui.activities.MailCodeActivity
import io.github.hypercopy.ui.activities.RuleDiagnosticsActivity
import io.github.hypercopy.ui.activities.ThemeSettingsActivity
import io.github.hypercopy.ui.pages.settings.SettingsCallbacks
import io.github.hypercopy.ui.pages.settings.SettingsPage
import io.github.hypercopy.ui.pages.settings.SettingsValues

/**
 * 设置页那一屏的接线：三十多个开关的读写顺序、三个权限弹框、导入后的重读都在这里。
 *
 * 原来这段直接长在 `AppScreen` 的分页分支里，主屏因此背着整张设置表；抽出来之后
 * `AppScreen` 只剩「分页 + 底栏 + 更新弹窗」。
 */
@Composable
internal fun AppSettingsTab(
    settingsState: AppSettingsState,
    settingsRepository: SettingsRepository,
    clonedAppUsers: List<AndroidUser>,
    smsCodeNotifyGranted: Boolean,
    onClipboardMonitorModeChange: (ClipboardMonitorMode) -> Unit,
    onSmsCodeNotifyGrantedChange: (Boolean) -> Unit,
    onSettingsImported: () -> Unit,
    pagePadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {}
    // 短信权限只是兜底通道：不授予也能靠 system_server 那条路工作，所以回调里不做任何回滚；
    // 但还是提示一句，免得用户以为开关已经生效
    val smsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> if (!granted) context.toastLong(R.string.permission_sms_denied) }
    val smsNotifyPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { onSmsCodeNotifyGrantedChange(smsCodeNotifyAllowed(context)) }

    SettingsPage(
            values = SettingsValues(
                logLevel = settingsState.logLevel,
                autoCheckUpdate = settingsState.autoCheckUpdate,
                hideFromRecents = settingsState.hideFromRecents,
                desktopIconHidden = settingsState.desktopIconHidden,
                detectClonedApp = settingsState.detectClonedApp,
                clonedAppUserId = settingsState.clonedAppUserId,
                clonedAppUsers = clonedAppUsers,
                miuiIslandBypassRestriction = settingsState.miuiIslandBypassRestriction,
                clipboardMonitorMode = settingsState.clipboardMonitorMode,
                jumpNotificationMode = settingsState.jumpNotificationMode,
                stripTrackingParams = settingsState.stripTrackingParams,
                usageOrdering = settingsState.usageOrdering,
                smsCodeEnabled = settingsState.smsCodeEnabled,
                smsCodeAutoFill = settingsState.smsCodeAutoFill,
                smsCodeClipboard = settingsState.smsCodeClipboard,
                smsCodeIsland = settingsState.smsCodeIsland,
                smsCodeFillDelay = settingsState.smsCodeFillDelay,
                smsCodeKeywords = settingsState.smsCodeKeywords,
                smsCodePattern = settingsState.smsCodePattern,
                smsCodeBlockedApps = settingsState.smsCodeBlockedApps,
                smsCodeNotifyMinutes = settingsState.smsCodeNotifyMinutes,
                smsCodeNotifyGranted = smsCodeNotifyGranted,
                mailCodeEnabled = settingsState.mailCodeEnabled,
        ),
        callbacks = SettingsCallbacks(
            onClipboardMonitorModeChange = onClipboardMonitorModeChange,
            onLogLevelChange = {
                settingsState.logLevel = it
                settingsRepository.persistLogLevel(it)
            },
            onAutoCheckUpdateChange = {
                settingsState.autoCheckUpdate = it
                settingsRepository.persistAutoCheckUpdate(it)
            },
            onHideFromRecentsChange = {
                settingsState.hideFromRecents = it
                settingsRepository.persistHideFromRecents(it)
                context.findMainActivity()?.updateRecentsVisibility(it)
            },
            onDesktopIconHiddenChange = {
                settingsState.desktopIconHidden = it
                settingsRepository.persistDesktopIconHidden(it)
            },
            onDetectClonedAppChange = {
                settingsState.detectClonedApp = it
                settingsRepository.persistDetectClonedApp(it)
            },
            onClonedAppUserIdChange = {
                settingsState.clonedAppUserId = it
                settingsRepository.persistClonedAppUserId(it)
            },
            onMiuiIslandBypassRestrictionChange = {
                settingsState.miuiIslandBypassRestriction = it
                settingsRepository.persistMiuiIslandBypassRestriction(it)
            },
            onJumpNotificationModeChange = {
                settingsState.jumpNotificationMode = it
                settingsRepository.persistJumpNotificationMode(it.value)
                // 选中就把这条渠道建出来：等第一条通知才建的话，用户这时候去系统设置里
                // 想单独调它，看到的只有上一次用过的旧渠道，像切换没生效
                AppNotificationChannels.ensureForMode(context, it)
                if (it != JumpNotificationMode.None && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onOpenTheme = { context.startActivity(Intent(context, ThemeSettingsActivity::class.java)) },
            onStripTrackingParamsChange = {
                settingsState.stripTrackingParams = it
                settingsRepository.persistStripTrackingParams(it)
            },
            onUsageOrderingChange = {
                settingsState.usageOrdering = it
                settingsRepository.persistUsageOrdering(it)
            },
            onSmsCodeEnabledChange = { enabled ->
                settingsState.smsCodeEnabled = enabled
                settingsRepository.persistSmsCodeEnabled(enabled)
                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                if (enabled) smsPermissionLauncher.launch(Manifest.permission.RECEIVE_SMS)
            },
            onSmsCodeAutoFillChange = {
                settingsState.smsCodeAutoFill = it
                settingsRepository.persistSmsCodeAutoFill(it)
            },
            onSmsCodeClipboardChange = {
                settingsState.smsCodeClipboard = it
                settingsRepository.persistSmsCodeClipboard(it)
            },
            onSmsCodeIslandChange = {
                settingsState.smsCodeIsland = it
                settingsRepository.persistSmsCodeIsland(it)
            },
            onSmsCodeFillDelayChange = {
                settingsState.smsCodeFillDelay = it
                settingsRepository.persistSmsCodeFillDelay(it)
            },
            onSmsCodeKeywordsChange = {
                settingsState.smsCodeKeywords = it
                settingsRepository.persistSmsCodeKeywords(it)
            },
            onSmsCodePatternChange = {
                settingsState.smsCodePattern = it
                settingsRepository.persistSmsCodePattern(it)
            },
            onSmsCodeBlockedAppsChange = {
                settingsState.smsCodeBlockedApps = it
                settingsRepository.persistSmsCodeBlockedApps(it)
            },
            onSmsCodeNotifyMinutesChange = {
                settingsState.smsCodeNotifyMinutes = it
                settingsRepository.persistSmsCodeNotifyMinutes(it)
            },
            onRequestSmsCodeNotifyPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS,
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    smsNotifyPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    // 权限有了但还是不弹，说明是被系统设置里关掉的，只能跳过去手动开
                    openNotificationSettings(context)
                }
            },
            onMailCodeEnabledChange = { enabled ->
                settingsState.mailCodeEnabled = enabled
                settingsRepository.persistMailCodeEnabled(enabled)
                // 关掉就直接撤闹钟，不用绕 schedule：那边虽然也会因为开关关着而撤，
                // 但读起来像「关掉了还排一轮」，改起来容易改错方向
                if (enabled) {
                    MailCodePoller.resetBackoff(context.applicationContext)
                } else {
                    MailCodePoller.cancel(context.applicationContext)
                }
            },
            onOpenMailCode = {
                context.startActivity(Intent(context, MailCodeActivity::class.java))
            },
            onOpenSmsCodeGuard = { openSmsCodeGuard(context) },
            onOpenDiagnostics = {
                context.startActivity(Intent(context, RuleDiagnosticsActivity::class.java))
            },
            onOpenAppList = { context.startActivity(Intent(context, AppListActivity::class.java)) },
        ),
        onSettingsImported = onSettingsImported,
        modifier = modifier,
        topContentPadding = pagePadding.calculateTopPadding() + PageTopInset,
        bottomContentPadding = pagePadding.calculateBottomPadding() + DockInset,
    )
}
