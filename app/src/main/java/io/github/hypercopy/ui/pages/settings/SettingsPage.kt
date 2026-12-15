package io.github.hypercopy.ui.pages.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.MiuiDevice
import io.github.hypercopy.R
import io.github.hypercopy.data.FileStamp
import io.github.hypercopy.data.rules.RuleImportPlan
import io.github.hypercopy.data.rules.RuleImportResult
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.RuleTransfer
import io.github.hypercopy.data.settings.FullBackup
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.data.systemlink.AndroidUser
import io.github.hypercopy.ui.components.GroupHeader
import io.github.hypercopy.ui.components.HyperSearchBar
import io.github.hypercopy.ui.components.PackagePickerDialog
import io.github.hypercopy.ui.components.SettingsActionWithArrow
import io.github.hypercopy.ui.components.SettingsStatus
import io.github.hypercopy.ui.components.SmsCodeTextDialog
import io.github.hypercopy.ui.components.SwitchRow
import io.github.hypercopy.ui.components.clipboardMonitorModeOptions
import io.github.hypercopy.ui.framework.AppTimeText
import io.github.hypercopy.ui.framework.ClipboardMonitorMode
import io.github.hypercopy.data.settings.JumpNotificationMode
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.toast
import io.github.hypercopy.ui.framework.toastLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.File
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

@Composable
internal fun SettingsPage(
    values: SettingsValues,
    callbacks: SettingsCallbacks,
    /** 导入备份后让上层把各开关的 remember 状态重新读一遍，不需要重建 Activity。 */
    onSettingsImported: () -> Unit = {},
    modifier: Modifier = Modifier,
    topContentPadding: Dp = PagePadding,
    bottomContentPadding: Dp = 16.dp,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val coroutineScope = rememberCoroutineScope()
    val settingsRepository = remember { SettingsRepository(context.applicationContext) }
    val versionLabel = remember(context) {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            "${info.versionName} (${info.longVersionCode})"
        }.getOrDefault("")
    }
    val logLevelOptions = logLevelOptions()
    val jumpNotificationModeOptions = jumpNotificationModeOptions()
    val clonedAppUserOptions = clonedAppUserOptions(values.clonedAppUsers)
    val fillDelayOptions = smsFillDelayOptions()
    val notifyMinutesOptions = smsNotifyMinutesOptions()
    val monitorModeOptions = clipboardMonitorModeOptions()
    val miuiIslandSupported = remember { MiuiDevice.supportsFocusNotification() }
    var showKeywordsDialog by remember { mutableStateOf(false) }
    var showPatternDialog by remember { mutableStateOf(false) }
    var showBlockedPicker by remember { mutableStateOf(false) }

    // 备份、导出、导入这一整套流程都在 SettingsBackupFlow 里：页面只负责把 launcher 的回调接到它上面，
    // 读文件、判类型、写盘、提示都由它做（原来是 150 行 IO 逻辑夹在组合函数中间）
    val backup = remember(settingsRepository) {
        SettingsBackupFlow(
            context = context,
            scope = coroutineScope,
            repository = settingsRepository,
            onSettingsImported = onSettingsImported,
        )
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(FullBackup.MIME_TYPE),
    ) { uri ->
        if (uri != null) backup.exportBackup(uri)
    }
    val ruleExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(FullBackup.MIME_TYPE),
    ) { uri ->
        if (uri != null) backup.exportRules(uri)
    }
    val logExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri != null) backup.exportLog(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) backup.import(uri)
    }

    var query by remember { mutableStateOf("") }
    val trimmedQuery = query.trim()

    // 按条目匹配，而不是只认分组的固定几个词：每一行用到的标题和说明都算关键词，
    // 这样搜「导入」「延时」「冻结」这种只出现在说明里的词也能把整段拉出来。
    fun sectionVisible(vararg keywords: Int): Boolean =
        trimmedQuery.isEmpty() || keywords.any { context.getString(it).contains(trimmedQuery, ignoreCase = true) }

    val showNotify = sectionVisible(
        R.string.settings_section_notify,
        R.string.jump_notification_mode,
        R.string.jump_notification_mode_summary,
        R.string.miui_island_bypass_restriction,
        R.string.miui_island_bypass_restriction_summary,
    )
    val showSms = sectionVisible(
        R.string.settings_sms_code,
        R.string.settings_sms_code_summary,
        R.string.settings_sms_code_notify_permission,
        R.string.settings_sms_code_clipboard,
        R.string.settings_sms_code_island,
        R.string.settings_sms_code_auto_fill,
        R.string.settings_sms_code_fill_delay,
        R.string.settings_sms_code_blocked,
        R.string.settings_sms_code_keywords,
        R.string.settings_sms_code_pattern,
        R.string.settings_sms_code_notify_minutes,
        R.string.settings_sms_code_guard,
        R.string.settings_mail_code,
        R.string.settings_mail_code_granted,
        R.string.settings_mail_code_summary,
    )
    val showJump = sectionVisible(
        R.string.settings_section_behaviour,
        R.string.clipboard_monitor_mode,
        R.string.settings_strip_tracking,
        R.string.settings_usage_ordering,
        R.string.detect_cloned_app,
        R.string.cloned_app_user,
        R.string.app_list,
    )
    val showAppearance = sectionVisible(
        R.string.settings_section_appearance,
        R.string.theme,
        R.string.hide_from_recents,
        R.string.hide_desktop_icon,
    )
    val showMaintenance = sectionVisible(
        R.string.settings_section_maintenance,
        R.string.settings_diagnostics,
        R.string.log_level,
        R.string.auto_check_update,
        R.string.settings_about,
    )
    // 备份以前挂在「维护」的开关上，搜「导入」命不中；现在它自己一份关键词
    val showBackup = sectionVisible(
        R.string.settings_export_center,
        R.string.settings_export_center_summary,
        R.string.settings_backup_import,
        R.string.settings_backup_import_summary,
    )
    val anySectionVisible = showNotify || showSms || showJump || showAppearance || showMaintenance || showBackup

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = PagePadding,
            top = topContentPadding,
            end = PagePadding,
            bottom = bottomContentPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(SpacingMd),
    ) {
        item {
            HyperSearchBar(
                query = query,
                onQueryChange = { query = it },
                label = stringResource(R.string.settings_search_hint),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (!anySectionVisible) {
            item {
                Card {
                    SettingsStatus(text = stringResource(R.string.settings_search_empty))
                }
            }
        }
        if (showNotify) {
            // ---- 通知与提醒 ----
            item { GroupHeader(stringResource(R.string.settings_section_notify)) }
            item {
                NotifySettingsCard(
                    jumpNotificationMode = values.jumpNotificationMode,
                    jumpNotificationModeOptions = jumpNotificationModeOptions,
                    onJumpNotificationModeChange = callbacks.onJumpNotificationModeChange,
                    clipboardMonitorMode = values.clipboardMonitorMode,
                    miuiIslandBypassRestriction = values.miuiIslandBypassRestriction,
                    onMiuiIslandBypassRestrictionChange = callbacks.onMiuiIslandBypassRestrictionChange,
                )
            }
        }
        if (showSms) {
            // ---- 短信验证码 ----
            item {
                SmsSettingsCard(
                    smsCodeEnabled = values.smsCodeEnabled,
                    smsCodeNotifyGranted = values.smsCodeNotifyGranted,
                    smsCodeClipboard = values.smsCodeClipboard,
                    smsCodeIsland = values.smsCodeIsland,
                    miuiIslandSupported = miuiIslandSupported,
                    smsCodeAutoFill = values.smsCodeAutoFill,
                    smsCodeFillDelay = values.smsCodeFillDelay,
                    fillDelayOptions = fillDelayOptions,
                    smsCodeBlockedApps = values.smsCodeBlockedApps,
                    smsCodeKeywords = values.smsCodeKeywords,
                    smsCodeNotifyMinutes = values.smsCodeNotifyMinutes,
                    notifyMinutesOptions = notifyMinutesOptions,
                    onSmsCodeEnabledChange = callbacks.onSmsCodeEnabledChange,
                    onRequestSmsCodeNotifyPermission = callbacks.onRequestSmsCodeNotifyPermission,
                    onSmsCodeClipboardChange = callbacks.onSmsCodeClipboardChange,
                    onSmsCodeIslandChange = callbacks.onSmsCodeIslandChange,
                    onSmsCodeAutoFillChange = callbacks.onSmsCodeAutoFillChange,
                    onSmsCodeFillDelayChange = callbacks.onSmsCodeFillDelayChange,
                    onSmsCodeNotifyMinutesChange = callbacks.onSmsCodeNotifyMinutesChange,
                    onOpenBlockedPicker = { showBlockedPicker = true },
                    onOpenKeywordsDialog = { showKeywordsDialog = true },
                    onOpenPatternDialog = { showPatternDialog = true },
                    onOpenSmsCodeGuard = callbacks.onOpenSmsCodeGuard,
                )
            }
            // ---- 邮箱验证码：独立卡片，短信关着也在 ----
            item {
                MailCodeSettingsCard(
                    mailCodeEnabled = values.mailCodeEnabled,
                    onMailCodeEnabledChange = callbacks.onMailCodeEnabledChange,
                    onOpenMailCode = callbacks.onOpenMailCode,
                )
            }
        }
        if (showJump) {
            // ---- 跳转行为 ----
            item { GroupHeader(stringResource(R.string.settings_section_behaviour)) }
            item {
                JumpSettingsCard(
                    clipboardMonitorMode = values.clipboardMonitorMode,
                    monitorModeOptions = monitorModeOptions,
                    onClipboardMonitorModeChange = callbacks.onClipboardMonitorModeChange,
                    stripTrackingParams = values.stripTrackingParams,
                    onStripTrackingParamsChange = callbacks.onStripTrackingParamsChange,
                    usageOrdering = values.usageOrdering,
                    onUsageOrderingChange = callbacks.onUsageOrderingChange,
                    detectClonedApp = values.detectClonedApp,
                    onDetectClonedAppChange = callbacks.onDetectClonedAppChange,
                    clonedAppUserId = values.clonedAppUserId,
                    clonedAppUserOptions = clonedAppUserOptions,
                    onClonedAppUserIdChange = callbacks.onClonedAppUserIdChange,
                    onOpenAppList = callbacks.onOpenAppList,
                )
            }
        }
        if (showAppearance) {
            // ---- 界面与外观 ----
            item { GroupHeader(stringResource(R.string.settings_section_appearance)) }
            item {
                AppearanceSettingsCard(
                    onOpenTheme = callbacks.onOpenTheme,
                    hideFromRecents = values.hideFromRecents,
                    onHideFromRecentsChange = callbacks.onHideFromRecentsChange,
                    desktopIconHidden = values.desktopIconHidden,
                    onDesktopIconHiddenChange = callbacks.onDesktopIconHiddenChange,
                )
            }
        }
        if (showMaintenance) {
            // ---- 维护与诊断 ----
            item { GroupHeader(stringResource(R.string.settings_section_maintenance)) }
            item {
                MaintenanceSettingsCard(
                    onOpenDiagnostics = callbacks.onOpenDiagnostics,
                    logLevel = values.logLevel,
                    logLevelOptions = logLevelOptions,
                    onLogLevelChange = callbacks.onLogLevelChange,
                    autoCheckUpdate = values.autoCheckUpdate,
                    onAutoCheckUpdateChange = callbacks.onAutoCheckUpdateChange,
                    versionLabel = versionLabel,
                    onOpenAbout = { uriHandler.openUri(ABOUT_PROJECT_URL) },
                )
            }
        }
        if (showBackup) {
            // ---- 备份 ----
            item {
                Card {
                    // 三个页面各自一个导出按钮太散，这里合成一个入口
                    SettingsActionWithArrow(
                        icon = MiuixIcons.File,
                        title = stringResource(R.string.settings_export_center),
                        summary = stringResource(R.string.settings_export_center_summary),
                        onClick = { backup.showExportCenter = true },
                    )
                    SettingsActionWithArrow(
                        icon = MiuixIcons.Refresh,
                        title = stringResource(R.string.settings_backup_import),
                        summary = stringResource(R.string.settings_backup_import_summary),
                        onClick = { importLauncher.launch(arrayOf(FullBackup.MIME_TYPE)) },
                    )
                }
            }
        }
    }

    SmsCodeTextDialog(
        show = showKeywordsDialog,
        title = stringResource(R.string.settings_sms_code_keywords),
        summary = stringResource(R.string.settings_sms_code_keywords_summary),
        initial = values.smsCodeKeywords,
        placeholder = stringResource(R.string.sms_code_keywords_hint),
        singleLine = false,
        onDismissRequest = { showKeywordsDialog = false },
        onSave = {
            callbacks.onSmsCodeKeywordsChange(it)
            showKeywordsDialog = false
        },
    )
    SmsCodeTextDialog(
        show = showPatternDialog,
        title = stringResource(R.string.settings_sms_code_pattern),
        summary = stringResource(R.string.settings_sms_code_pattern_summary),
        initial = values.smsCodePattern,
        placeholder = stringResource(R.string.sms_code_pattern_hint),
        singleLine = true,
        onDismissRequest = { showPatternDialog = false },
        onSave = {
            callbacks.onSmsCodePatternChange(it)
            showPatternDialog = false
        },
    )
    PackagePickerDialog(
        show = showBlockedPicker,
        title = stringResource(R.string.sms_code_blocked_pick_title),
        onDismissRequest = { showBlockedPicker = false },
        onPick = { packageName ->
            // 同一个应用再点一次就是取消排除，省一个删除入口
            callbacks.onSmsCodeBlockedAppsChange(
                if (values.smsCodeBlockedApps.contains(packageName)) {
                    values.smsCodeBlockedApps - packageName
                } else {
                    values.smsCodeBlockedApps + packageName
                },
            )
            showBlockedPicker = false
        },
    )
    val importing = backup.pendingImport
    WindowDialog(
        title = stringResource(R.string.settings_backup_import_confirm_title),
        summary = if (importing == null) {
            ""
        } else {
            stringResource(
                R.string.settings_backup_import_confirm_summary,
                importing.second.rulesInBackup,
                importing.second.localRules,
                importing.second.rulesRemoved,
                importing.second.groupsInBackup,
                importing.second.prefsCount,
            ) + BackupStampLine(importing.second.exportedAt)
        },
        show = backup.showImportConfirm,
        onDismissRequest = {
            backup.showImportConfirm = false
            backup.pendingImport = null
        },
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(SpacingSm),
            modifier = Modifier.fillMaxWidth(),
        ) {
            TextButton(
                text = stringResource(R.string.action_cancel),
                onClick = {
                    backup.showImportConfirm = false
                    backup.pendingImport = null
                },
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = stringResource(R.string.settings_backup_import_confirm_action),
                onClick = {
                    val text = importing?.first
                    backup.showImportConfirm = false
                    backup.pendingImport = null
                    if (text != null) backup.runImport(text)
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }

    // 规则包是增量合并，和整机备份的全量覆盖不是一回事，确认框分开放
    val rulePack = backup.pendingRulePack
    if (rulePack != null) {
        WindowDialog(
            title = stringResource(R.string.rule_import_confirm_title),
            summary = stringResource(
                R.string.rule_import_confirm_summary,
                rulePack.second.updated,
                rulePack.second.added,
                rulePack.second.unchanged,
            ),
            show = true,
            onDismissRequest = { backup.pendingRulePack = null },
        ) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SpacingSm)) {
                Text(
                    text = stringResource(R.string.rule_import_confirm_note),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(SpacingSm), modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = { backup.pendingRulePack = null },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.rule_import_confirm_action),
                        onClick = {
                            val plan = rulePack.first
                            val skipped = plan.skipped.size
                            backup.pendingRulePack = null
                            coroutineScope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    runCatching {
                                        RuleRepository(context.applicationContext).importRules(plan.rules)
                                    }.getOrNull()
                                }
                                if (result == null) {
                                    context.toast(R.string.settings_backup_failed)
                                } else {
                                    context.toastLong(
                                        if (skipped == 0) {
                                            context.getString(
                                                R.string.rule_toast_import_summary,
                                                result.added,
                                                result.updated,
                                                result.unchanged,
                                            )
                                        } else {
                                            context.getString(
                                                R.string.rule_toast_import_summary_skipped,
                                                result.added,
                                                result.updated,
                                                result.unchanged,
                                                skipped,
                                            )
                                        },
                                    )
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }

    // 一个入口三份产物：整机备份、只含规则规则包、当天日志
    WindowDialog(
        title = stringResource(R.string.settings_export_center),
        summary = stringResource(R.string.export_center_summary),
        show = backup.showExportCenter,
        onDismissRequest = { backup.showExportCenter = false },
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SpacingMd)) {
            // 授权码默认不带出去：导出的文件常常被丢进聊天记录，用户显式勾了才是完整备份
            SwitchRow(
                title = stringResource(R.string.export_center_include_secrets),
                summary = stringResource(R.string.export_center_include_secrets_summary),
                checked = backup.exportSecrets,
                onCheckedChange = { backup.exportSecrets = !backup.exportSecrets },
            )
            TextButton(
                text = stringResource(R.string.export_center_backup),
                onClick = {
                    backup.showExportCenter = false
                    exportLauncher.launch(FullBackup.defaultFileName())
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
            TextButton(
                text = stringResource(R.string.export_center_rules),
                onClick = {
                    backup.showExportCenter = false
                    ruleExportLauncher.launch(RuleTransfer.defaultFileName())
                },
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                text = stringResource(R.string.export_center_logs),
                onClick = {
                    backup.showExportCenter = false
                    // 日志级别是「关闭」时导出的是一个空文件——以前就这么把用户打发了，
                    // 他以为日志拿到了，其实一行没有。先替他切到调试并说清楚要复现一次。
                    val settingsRepository = SettingsRepository(context.applicationContext)
                    if (settingsRepository.readLogLevel() < Config.LOG_LEVEL_DEBUG) {
                        settingsRepository.persistLogLevel(Config.LOG_LEVEL_DEBUG)
                        context.toast(R.string.diagnostics_log_level_raised)
                    } else {
                        logExportLauncher.launch(backup.logFileName())
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                text = stringResource(R.string.action_cancel),
                onClick = { backup.showExportCenter = false },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** 备份是哪天导的：以前导出写了 `exportedAt` 却没人读，预检里看不到这份文件的新旧。 */
@Composable
private fun BackupStampLine(exportedAt: Long): String =
    if (exportedAt <= 0L) {
        ""
    } else {
        "\n" + stringResource(R.string.settings_backup_exported_at, AppTimeText.dateTime(exportedAt))
    }
/**
 * 设置页要显示的三十来个开关值。
 *
 * 以前这些是 `SettingsPage` 的 26 个参数，每加一个设置项就要在「主屏 → 设置页」两处
 * 各改一行签名；收成一个不可变快照之后，加项只动这里和 `AppSettingsState`。
 */
internal data class SettingsValues(
    val logLevel: Int,
    val autoCheckUpdate: Boolean,
    val hideFromRecents: Boolean,
    val desktopIconHidden: Boolean,
    val detectClonedApp: Boolean,
    val clonedAppUserId: Int,
    val clonedAppUsers: List<AndroidUser>,
    val miuiIslandBypassRestriction: Boolean,
    val clipboardMonitorMode: ClipboardMonitorMode,
    val jumpNotificationMode: JumpNotificationMode,
    val stripTrackingParams: Boolean,
    val usageOrdering: Boolean,
    val smsCodeEnabled: Boolean,
    val smsCodeAutoFill: Boolean,
    val smsCodeClipboard: Boolean,
    val smsCodeIsland: Boolean,
    val smsCodeFillDelay: Int,
    val smsCodeKeywords: String,
    val smsCodePattern: String,
    val smsCodeBlockedApps: Set<String>,
    val smsCodeNotifyMinutes: Int,
    val smsCodeNotifyGranted: Boolean,
    val mailCodeEnabled: Boolean,
)

/**
 * 设置页回调的集合，与 [SettingsValues] 一一对应。
 *
 * 分成两个类而不是一个大包：改值的人只关心值，接回调的人只关心回调，
 * 也方便以后把某一组（比如短信验证码那一摞）整块搬到子页面去。
 */
internal data class SettingsCallbacks(
    val onClipboardMonitorModeChange: (ClipboardMonitorMode) -> Unit,
    val onLogLevelChange: (Int) -> Unit,
    val onAutoCheckUpdateChange: (Boolean) -> Unit,
    val onHideFromRecentsChange: (Boolean) -> Unit,
    val onDesktopIconHiddenChange: (Boolean) -> Unit,
    val onDetectClonedAppChange: (Boolean) -> Unit,
    val onClonedAppUserIdChange: (Int) -> Unit,
    val onMiuiIslandBypassRestrictionChange: (Boolean) -> Unit,
    val onJumpNotificationModeChange: (JumpNotificationMode) -> Unit,
    val onStripTrackingParamsChange: (Boolean) -> Unit,
    val onUsageOrderingChange: (Boolean) -> Unit,
    val onSmsCodeEnabledChange: (Boolean) -> Unit,
    val onSmsCodeAutoFillChange: (Boolean) -> Unit,
    val onSmsCodeClipboardChange: (Boolean) -> Unit,
    val onSmsCodeIslandChange: (Boolean) -> Unit,
    val onSmsCodeFillDelayChange: (Int) -> Unit,
    val onSmsCodeKeywordsChange: (String) -> Unit,
    val onSmsCodePatternChange: (String) -> Unit,
    val onSmsCodeBlockedAppsChange: (Set<String>) -> Unit,
    val onSmsCodeNotifyMinutesChange: (Int) -> Unit,
    val onRequestSmsCodeNotifyPermission: () -> Unit,
    val onMailCodeEnabledChange: (Boolean) -> Unit,
    val onOpenMailCode: () -> Unit,
    val onOpenSmsCodeGuard: () -> Unit,
    val onOpenDiagnostics: () -> Unit,
    val onOpenTheme: () -> Unit,
    val onOpenAppList: () -> Unit,
)
