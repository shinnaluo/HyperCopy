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
import io.github.hypercopy.ui.framework.JumpNotificationMode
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
fun SettingsPage(
    modifier: Modifier = Modifier,
    logLevel: Int,
    autoCheckUpdate: Boolean,
    hideFromRecents: Boolean,
    desktopIconHidden: Boolean,
    detectClonedApp: Boolean,
    clonedAppUserId: Int,
    clonedAppUsers: List<AndroidUser>,
    miuiIslandBypassRestriction: Boolean,
    clipboardMonitorMode: ClipboardMonitorMode,
    onClipboardMonitorModeChange: (ClipboardMonitorMode) -> Unit,
    jumpNotificationMode: JumpNotificationMode,
    stripTrackingParams: Boolean,
    usageOrdering: Boolean,
    smsCodeEnabled: Boolean,
    smsCodeAutoFill: Boolean,
    smsCodeClipboard: Boolean,
    smsCodeIsland: Boolean,
    smsCodeFillDelay: Int,
    smsCodeKeywords: String,
    smsCodePattern: String,
    smsCodeBlockedApps: Set<String>,
    smsCodeNotifyMinutes: Int,
    smsCodeNotifyGranted: Boolean,
    mailCodeEnabled: Boolean,
    onLogLevelChange: (Int) -> Unit,
    onAutoCheckUpdateChange: (Boolean) -> Unit,
    onHideFromRecentsChange: (Boolean) -> Unit,
    onDesktopIconHiddenChange: (Boolean) -> Unit,
    onDetectClonedAppChange: (Boolean) -> Unit,
    onClonedAppUserIdChange: (Int) -> Unit,
    onMiuiIslandBypassRestrictionChange: (Boolean) -> Unit,
    onJumpNotificationModeChange: (JumpNotificationMode) -> Unit,
    onStripTrackingParamsChange: (Boolean) -> Unit,
    onUsageOrderingChange: (Boolean) -> Unit,
    onSmsCodeEnabledChange: (Boolean) -> Unit,
    onSmsCodeAutoFillChange: (Boolean) -> Unit,
    onSmsCodeClipboardChange: (Boolean) -> Unit,
    onSmsCodeIslandChange: (Boolean) -> Unit,
    onSmsCodeFillDelayChange: (Int) -> Unit,
    onSmsCodeKeywordsChange: (String) -> Unit,
    onSmsCodePatternChange: (String) -> Unit,
    onSmsCodeBlockedAppsChange: (Set<String>) -> Unit,
    onSmsCodeNotifyMinutesChange: (Int) -> Unit,
    onRequestSmsCodeNotifyPermission: () -> Unit,
    onMailCodeEnabledChange: (Boolean) -> Unit,
    onOpenMailCode: () -> Unit,
    onOpenSmsCodeGuard: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenTheme: () -> Unit,
    onOpenAppList: () -> Unit,
    /** 导入备份后让上层把各开关的 remember 状态重新读一遍，不需要重建 Activity。 */
    onSettingsImported: () -> Unit = {},
    topContentPadding: Dp = 12.dp,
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
    val clonedAppUserOptions = clonedAppUserOptions(clonedAppUsers)
    val fillDelayOptions = smsFillDelayOptions()
    val notifyMinutesOptions = smsNotifyMinutesOptions()
    val monitorModeOptions = clipboardMonitorModeOptions()
    val miuiIslandSupported = remember { MiuiDevice.supportsFocusNotification() }
    var showKeywordsDialog by remember { mutableStateOf(false) }
    var showPatternDialog by remember { mutableStateOf(false) }
    var showBlockedPicker by remember { mutableStateOf(false) }
    // 备份导入先过一道预检：文本和账都存在这里，用户点确认才真写
    var showImportConfirm by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<Pair<String, FullBackup.Preview>?>(null) }
    // 同一个入口也可能喂进「只含规则」的规则包：这时走增量合并，账用规则页那套三计数
    var pendingRulePack by remember { mutableStateOf<Pair<RuleImportPlan, RuleImportResult>?>(null) }

    // 导出是否带上授权码：默认否，勾选只影响这一次导出
    var exportSecrets by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(FullBackup.MIME_TYPE),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val text = FullBackup.export(context, includeSecrets = exportSecrets)
                    context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } != null
                }.getOrDefault(false)
            }
            context.toast(if (ok) R.string.settings_backup_export_done else R.string.settings_backup_failed)
        }
    }
    // 导出以前散在三个页面：设置里的整机备份、规则页的「导出规则」、诊断页的「导出日志」。
    // 现在统一从这个弹窗走，三处入口收成一处。
    var showExportCenter by remember { mutableStateOf(false) }
    val ruleExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(FullBackup.MIME_TYPE),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val rules = RuleRepository(context).readRules()
                    val text = RuleTransfer.exportBundle(rules)
                    val ok = context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } != null
                    if (ok) rules.size else -1
                }.getOrDefault(-1)
            }
            context.toast(
                if (result >= 0) {
                    context.getString(R.string.rule_toast_exported_count, result)
                } else {
                    context.getString(R.string.settings_backup_failed)
                },
            )
        }
    }
    val logExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val text = HyperLog.dump()
                    context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } != null
                }.getOrDefault(false)
            }
            context.toast(if (ok) R.string.diagnostics_log_exported else R.string.settings_backup_failed)
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            // 读文件只为了算账，真正的写入等用户看清「写几条、删几条」再执行
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)
                        ?.bufferedReader()
                        ?.use { it.readText() }
                        .orEmpty()
                }.getOrNull()
            }
            if (text.isNullOrBlank()) {
                context.toast(R.string.settings_backup_failed)
                return@launch
            }
            val preview = withContext(Dispatchers.IO) { FullBackup.preview(context, text) }
            // 先认文件再决定走哪条导入路径：整包备份按快照恢复，只含 rules 的规则包按条数增量合并
            val kind = withContext(Dispatchers.IO) { FullBackup.detect(text) }
            when {
                kind == FullBackup.ImportKind.RULES -> {
                    val packed = withContext(Dispatchers.IO) {
                        runCatching {
                            val plan = RuleTransfer.planImport(text, context)
                            plan to RuleTransfer.countImport(plan, RuleRepository(context.applicationContext).readRules())
                        }.getOrNull()
                    }
                    val plan = packed?.first
                    val counts = packed?.second
                    when {
                        plan == null || plan.rules.isEmpty() ->
                            context.toast(R.string.rule_import_empty)

                        // 一条都不用改就不再弹确认，省一次点击
                        counts != null && counts.added == 0 && counts.updated == 0 ->
                            context.toast(context.getString(R.string.rule_import_all_same, counts.unchanged))

                        counts == null -> context.toast(R.string.settings_backup_not_ours)

                        else -> pendingRulePack = plan to counts
                    }
                }

                // 认不出来就直接说明白：以前任何 JSON 都会被当成备份、导进去还报「已恢复 0 项」
                kind == FullBackup.ImportKind.UNKNOWN || preview == null ||
                    preview.verdict == FullBackup.Verdict.NOT_BACKUP ->
                    context.toast(R.string.settings_import_unknown)

                preview.verdict == FullBackup.Verdict.TOO_NEW ->
                    context.toast(R.string.settings_backup_too_new)

                else -> {
                    pendingImport = text to preview
                    showImportConfirm = true
                }
            }
        }
    }

    // 导入是全量覆盖，先把账摆出来：这份备份写几条、本地会少几条
    fun runImport(text: String) {
        coroutineScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { FullBackup.import(context, text) }.getOrNull()
            }
            if (result == null || result.prefsApplied == FullBackup.REJECT_NOT_BACKUP) {
                context.toast(R.string.settings_backup_not_ours)
            } else if (result.prefsApplied == FullBackup.REJECT_TOO_NEW) {
                context.toast(R.string.settings_backup_too_new)
            } else {
                // 开关各自 remember 着，导入完让上层重读；不重建 Activity 是为了留在设置页，
                // 也顺带把桌面图标、日志级别、监听服务这些副作用重放一遍
                onSettingsImported()
                context.toast(
                    if (result.groupsRestored) {
                        context.getString(
                            R.string.settings_backup_import_done,
                            result.prefsApplied.coerceAtLeast(0),
                            result.rulesWritten,
                            result.rulesRemoved,
                        )
                    } else {
                        context.getString(
                            R.string.settings_backup_import_legacy,
                            result.prefsApplied.coerceAtLeast(0),
                            result.rulesWritten,
                            result.rulesRemoved,
                        )
                    },
                )
            }
        }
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
                    jumpNotificationMode = jumpNotificationMode,
                    jumpNotificationModeOptions = jumpNotificationModeOptions,
                    onJumpNotificationModeChange = onJumpNotificationModeChange,
                    clipboardMonitorMode = clipboardMonitorMode,
                    miuiIslandBypassRestriction = miuiIslandBypassRestriction,
                    onMiuiIslandBypassRestrictionChange = onMiuiIslandBypassRestrictionChange,
                )
            }
        }
        if (showSms) {
            // ---- 短信验证码 ----
            item {
                SmsSettingsCard(
                    smsCodeEnabled = smsCodeEnabled,
                    smsCodeNotifyGranted = smsCodeNotifyGranted,
                    smsCodeClipboard = smsCodeClipboard,
                    smsCodeIsland = smsCodeIsland,
                    miuiIslandSupported = miuiIslandSupported,
                    smsCodeAutoFill = smsCodeAutoFill,
                    smsCodeFillDelay = smsCodeFillDelay,
                    fillDelayOptions = fillDelayOptions,
                    smsCodeBlockedApps = smsCodeBlockedApps,
                    smsCodeKeywords = smsCodeKeywords,
                    smsCodeNotifyMinutes = smsCodeNotifyMinutes,
                    notifyMinutesOptions = notifyMinutesOptions,
                    onSmsCodeEnabledChange = onSmsCodeEnabledChange,
                    onRequestSmsCodeNotifyPermission = onRequestSmsCodeNotifyPermission,
                    onSmsCodeClipboardChange = onSmsCodeClipboardChange,
                    onSmsCodeIslandChange = onSmsCodeIslandChange,
                    onSmsCodeAutoFillChange = onSmsCodeAutoFillChange,
                    onSmsCodeFillDelayChange = onSmsCodeFillDelayChange,
                    onSmsCodeNotifyMinutesChange = onSmsCodeNotifyMinutesChange,
                    onOpenBlockedPicker = { showBlockedPicker = true },
                    onOpenKeywordsDialog = { showKeywordsDialog = true },
                    onOpenPatternDialog = { showPatternDialog = true },
                    onOpenSmsCodeGuard = onOpenSmsCodeGuard,
                )
            }
            // ---- 邮箱验证码：独立卡片，短信关着也在 ----
            item {
                MailCodeSettingsCard(
                    mailCodeEnabled = mailCodeEnabled,
                    onMailCodeEnabledChange = onMailCodeEnabledChange,
                    onOpenMailCode = onOpenMailCode,
                )
            }
        }
        if (showJump) {
            // ---- 跳转行为 ----
            item { GroupHeader(stringResource(R.string.settings_section_behaviour)) }
            item {
                JumpSettingsCard(
                    clipboardMonitorMode = clipboardMonitorMode,
                    monitorModeOptions = monitorModeOptions,
                    onClipboardMonitorModeChange = onClipboardMonitorModeChange,
                    stripTrackingParams = stripTrackingParams,
                    onStripTrackingParamsChange = onStripTrackingParamsChange,
                    usageOrdering = usageOrdering,
                    onUsageOrderingChange = onUsageOrderingChange,
                    detectClonedApp = detectClonedApp,
                    onDetectClonedAppChange = onDetectClonedAppChange,
                    clonedAppUserId = clonedAppUserId,
                    clonedAppUserOptions = clonedAppUserOptions,
                    onClonedAppUserIdChange = onClonedAppUserIdChange,
                    onOpenAppList = onOpenAppList,
                )
            }
        }
        if (showAppearance) {
            // ---- 界面与外观 ----
            item { GroupHeader(stringResource(R.string.settings_section_appearance)) }
            item {
                AppearanceSettingsCard(
                    onOpenTheme = onOpenTheme,
                    hideFromRecents = hideFromRecents,
                    onHideFromRecentsChange = onHideFromRecentsChange,
                    desktopIconHidden = desktopIconHidden,
                    onDesktopIconHiddenChange = onDesktopIconHiddenChange,
                )
            }
        }
        if (showMaintenance) {
            // ---- 维护与诊断 ----
            item { GroupHeader(stringResource(R.string.settings_section_maintenance)) }
            item {
                MaintenanceSettingsCard(
                    onOpenDiagnostics = onOpenDiagnostics,
                    logLevel = logLevel,
                    logLevelOptions = logLevelOptions,
                    onLogLevelChange = onLogLevelChange,
                    autoCheckUpdate = autoCheckUpdate,
                    onAutoCheckUpdateChange = onAutoCheckUpdateChange,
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
                        onClick = { showExportCenter = true },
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
        initial = smsCodeKeywords,
        placeholder = stringResource(R.string.sms_code_keywords_hint),
        singleLine = false,
        onDismissRequest = { showKeywordsDialog = false },
        onSave = {
            onSmsCodeKeywordsChange(it)
            showKeywordsDialog = false
        },
    )
    SmsCodeTextDialog(
        show = showPatternDialog,
        title = stringResource(R.string.settings_sms_code_pattern),
        summary = stringResource(R.string.settings_sms_code_pattern_summary),
        initial = smsCodePattern,
        placeholder = stringResource(R.string.sms_code_pattern_hint),
        singleLine = true,
        onDismissRequest = { showPatternDialog = false },
        onSave = {
            onSmsCodePatternChange(it)
            showPatternDialog = false
        },
    )
    PackagePickerDialog(
        show = showBlockedPicker,
        title = stringResource(R.string.sms_code_blocked_pick_title),
        onDismissRequest = { showBlockedPicker = false },
        onPick = { packageName ->
            // 同一个应用再点一次就是取消排除，省一个删除入口
            onSmsCodeBlockedAppsChange(
                if (smsCodeBlockedApps.contains(packageName)) {
                    smsCodeBlockedApps - packageName
                } else {
                    smsCodeBlockedApps + packageName
                },
            )
            showBlockedPicker = false
        },
    )
    val importing = pendingImport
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
        show = showImportConfirm,
        onDismissRequest = {
            showImportConfirm = false
            pendingImport = null
        },
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(SpacingSm),
            modifier = Modifier.fillMaxWidth(),
        ) {
            TextButton(
                text = stringResource(R.string.action_cancel),
                onClick = {
                    showImportConfirm = false
                    pendingImport = null
                },
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = stringResource(R.string.settings_backup_import_confirm_action),
                onClick = {
                    val text = importing?.first
                    showImportConfirm = false
                    pendingImport = null
                    if (text != null) runImport(text)
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }

    // 规则包是增量合并，和整机备份的全量覆盖不是一回事，确认框分开放
    val rulePack = pendingRulePack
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
            onDismissRequest = { pendingRulePack = null },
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
                        onClick = { pendingRulePack = null },
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.rule_import_confirm_action),
                        onClick = {
                            val plan = rulePack.first
                            val skipped = plan.skipped.size
                            pendingRulePack = null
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
        show = showExportCenter,
        onDismissRequest = { showExportCenter = false },
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SpacingMd)) {
            // 授权码默认不带出去：导出的文件常常被丢进聊天记录，用户显式勾了才是完整备份
            SwitchRow(
                title = stringResource(R.string.export_center_include_secrets),
                summary = stringResource(R.string.export_center_include_secrets_summary),
                checked = exportSecrets,
                onCheckedChange = { exportSecrets = !exportSecrets },
            )
            TextButton(
                text = stringResource(R.string.export_center_backup),
                onClick = {
                    showExportCenter = false
                    exportLauncher.launch(FullBackup.defaultFileName())
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
            TextButton(
                text = stringResource(R.string.export_center_rules),
                onClick = {
                    showExportCenter = false
                    ruleExportLauncher.launch(RuleTransfer.defaultFileName())
                },
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                text = stringResource(R.string.export_center_logs),
                onClick = {
                    showExportCenter = false
                    // 日志级别是「关闭」时导出的是一个空文件——以前就这么把用户打发了，
                    // 他以为日志拿到了，其实一行没有。先替他切到调试并说清楚要复现一次。
                    val settingsRepository = SettingsRepository(context.applicationContext)
                    if (settingsRepository.readLogLevel() < Config.LOG_LEVEL_DEBUG) {
                        settingsRepository.persistLogLevel(Config.LOG_LEVEL_DEBUG)
                        context.toast(R.string.diagnostics_log_level_raised)
                    } else {
                        logExportLauncher.launch(FileStamp.fileName("hypercopy-log", "txt"))
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                text = stringResource(R.string.action_cancel),
                onClick = { showExportCenter = false },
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