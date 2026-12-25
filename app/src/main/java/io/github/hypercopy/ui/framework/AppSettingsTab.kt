package io.github.hypercopy.ui.framework

import android.Manifest
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import io.github.hypercopy.R
import io.github.hypercopy.data.settings.JumpNotificationMode
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.data.systemlink.AndroidUser
import io.github.hypercopy.mail.setMailCodeEnabled
import io.github.hypercopy.notify.AppNotificationChannels
import io.github.hypercopy.link.LinkInterceptSync
import io.github.hypercopy.ui.activities.AppListActivity
import io.github.hypercopy.ui.activities.LinkInterceptExclusionsActivity
import io.github.hypercopy.ui.activities.PackageToggleActivity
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
    // 已经授权就不要再走一次申请流程：每个开关各写一段时，有的查有的不查，
    // 拨动开关会白跑一次授权回调（minSdk 33 起 POST_NOTIFICATIONS 也不需要判版本）
    val requestNotificationPermissionIfNeeded = {
        if (notificationPermissionNeeded(context)) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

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
                jumpNotificationMode = settingsState.jumpNotificationMode,
                stripTrackingParams = settingsState.stripTrackingParams,
                usageOrdering = settingsState.usageOrdering,
                linkInterceptEnabled = settingsState.linkInterceptEnabled,
                smsCodeEnabled = settingsState.smsCodeEnabled,
                smsCodeAutoFill = settingsState.smsCodeAutoFill,
                smsCodeClipboard = settingsState.smsCodeClipboard,
                smsCodeIsland = settingsState.smsCodeIsland,
                smsCodeFillDelay = settingsState.smsCodeFillDelay,
                smsCodeCharDelay = settingsState.smsCodeCharDelay,
                smsCodeAutoSubmit = settingsState.smsCodeAutoSubmit,
                smsCodeKeywords = settingsState.smsCodeKeywords,
                smsCodePattern = settingsState.smsCodePattern,
                smsCodeBlockedApps = settingsState.smsCodeBlockedApps,
                smsCodeNotifyMinutes = settingsState.smsCodeNotifyMinutes,
                smsCodeNotifyGranted = smsCodeNotifyGranted,
                smsDeleteAfterCode = settingsState.smsDeleteAfterCode,
                smsSuppressNotification = settingsState.smsSuppressNotification,
                noticeRecord = settingsState.noticeRecord,
                mailCodeEnabled = settingsState.mailCodeEnabled,
        ),
        callbacks = SettingsCallbacks(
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
                if (it != JumpNotificationMode.None) requestNotificationPermissionIfNeeded()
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
                if (enabled) {
                    requestNotificationPermissionIfNeeded()
                    // 只在真没有时才要：已经给过还每次拨开关都申请一遍，等于白跑
                    if (smsPermissionNeeded(context)) smsPermissionLauncher.launch(Manifest.permission.RECEIVE_SMS)
                }
            },
            onSmsCodeAutoFillChange = {
                settingsState.smsCodeAutoFill = it
                settingsRepository.persistSmsCodeAutoFill(it)
            },
            onSmsCodeClipboardChange = {
                settingsState.smsCodeClipboard = it
                settingsRepository.persistSmsCodeClipboard(it)
            },
            onSmsDeleteAfterCodeChange = {
                settingsState.smsDeleteAfterCode = it
                settingsRepository.persistSmsDeleteAfterCode(it)
            },
            onNoticeRecordChange = {
                settingsState.noticeRecord = it
                settingsRepository.persistNoticeRecord(it)
            },
            onSmsSuppressNotificationChange = {
                settingsState.smsSuppressNotification = it
                settingsRepository.persistSmsSuppressNotification(it)
            },
            onSmsCodeIslandChange = {
                settingsState.smsCodeIsland = it
                settingsRepository.persistSmsCodeIsland(it)
            },
            onSmsCodeFillDelayChange = {
                settingsState.smsCodeFillDelay = it
                settingsRepository.persistSmsCodeFillDelay(it)
            },
            onSmsCodeCharDelayChange = {
                settingsState.smsCodeCharDelay = it
                settingsRepository.persistSmsCodeCharDelay(it)
            },
            onSmsCodeAutoSubmitChange = {
                settingsState.smsCodeAutoSubmit = it
                settingsRepository.persistSmsCodeAutoSubmit(it)
            },
            onSmsCodeKeywordsChange = {
                settingsState.smsCodeKeywords = it
                settingsRepository.persistSmsCodeKeywords(it)
            },
            onSmsCodePatternChange = {
                settingsState.smsCodePattern = it
                settingsRepository.persistSmsCodePattern(it)
            },
            onOpenBlockedApps = {
                context.startActivity(PackageToggleActivity.intent(context, PackageToggleActivity.Mode.SmsCodeBlocked))
            },
            onSmsCodeNotifyMinutesChange = {
                settingsState.smsCodeNotifyMinutes = it
                settingsRepository.persistSmsCodeNotifyMinutes(it)
            },
            onRequestSmsCodeNotifyPermission = {
                if (notificationPermissionNeeded(context)) {
                    smsNotifyPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    // 权限有了但还是不弹，说明是被系统设置里关掉的，只能跳过去手动开
                    openNotificationSettings(context)
                }
            },
            onMailCodeEnabledChange = { enabled ->
                settingsState.mailCodeEnabled = enabled
                setMailCodeEnabled(context, enabled)
                if (enabled) {
                    // 邮箱验证码的主要出口是通知和超级岛，没有通知权限等于白开；
                    // 短信那条一直在申请，这条以前漏了
                    requestNotificationPermissionIfNeeded()
                }
            },
            onOpenMailCode = {
                context.startActivity(Intent(context, MailCodeActivity::class.java))
            },
            onOpenSmsCodeGuard = { openSmsCodeGuard(context) },
            onOpenDiagnostics = {
                context.startActivity(Intent(context, RuleDiagnosticsActivity::class.java))
            },
            onLinkInterceptEnabledChange = { enabled ->
                settingsState.linkInterceptEnabled = enabled
                settingsRepository.persistLinkInterceptEnabled(enabled)
                // 开关一变就推给 hook：它是 system_server 里的内存状态，不能等下次冷启动
                LinkInterceptSync.sync(context)
            },
            onOpenLinkInterceptApps = {
                context.startActivity(PackageToggleActivity.intent(context, PackageToggleActivity.Mode.LinkIntercept))
            },
            onOpenLinkInterceptExclusions = {
                context.startActivity(LinkInterceptExclusionsActivity.intent(context))
            },
            onOpenAppList = { context.startActivity(Intent(context, AppListActivity::class.java)) },
        ),
        onSettingsImported = onSettingsImported,
        modifier = modifier,
        topContentPadding = pagePadding.calculateTopPadding() + PageTopInset,
        bottomContentPadding = pagePadding.calculateBottomPadding() + DockInset,
    )
}
