package io.github.hypercopy.ui.pages.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import io.github.hypercopy.Config
import io.github.hypercopy.MiuiDevice
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.RuleTransfer
import io.github.hypercopy.data.settings.FullBackup
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.data.systemlink.AndroidUser
import io.github.hypercopy.ui.components.HyperSearchBar
import io.github.hypercopy.ui.components.PackagePickerDialog
import io.github.hypercopy.ui.components.SettingsStatus
import io.github.hypercopy.ui.components.SmsCodeTextDialog
import io.github.hypercopy.ui.components.SwitchRow
import io.github.hypercopy.ui.components.clipboardMonitorModeOptions
import io.github.hypercopy.ui.framework.AppTimeText
import io.github.hypercopy.ui.framework.ClipboardMonitorMode
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.pageContentPadding
import io.github.hypercopy.ui.framework.toast
import io.github.hypercopy.ui.framework.toastLong
import io.github.hypercopy.data.settings.JumpNotificationMode
import io.github.hypercopy.ui.pages.rules.RuleImportSkippedBlock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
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
    bottomContentPadding: Dp = PageBottomInset,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val coroutineScope = rememberCoroutineScope()
    val versionLabel = remember(context) {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            "${info.versionName} (${info.longVersionCode})"
        }.getOrDefault("")
    }
    val logLevelOptions = logLevelOptions()
    val miuiIslandSupported = remember { MiuiDevice.supportsFocusNotification() }
    val jumpNotificationModeOptions = jumpNotificationModeOptions(miuiIslandSupported)
    val clonedAppUserOptions = clonedAppUserOptions(values.clonedAppUsers)
    val fillDelayOptions = smsFillDelayOptions()
    val notifyMinutesOptions = smsNotifyMinutesOptions()
    val monitorModeOptions = clipboardMonitorModeOptions()
    var showKeywordsDialog by remember { mutableStateOf(false) }
    var showPatternDialog by remember { mutableStateOf(false) }
    var showBlockedPicker by remember { mutableStateOf(false) }

    // 备份、导出、导入这一整套流程都在 SettingsBackupFlow 里：页面只负责把 launcher 的回调接到它上面，
    // 读文件、判类型、写盘、提示都由它做（原来是 150 行 IO 逻辑夹在组合函数中间）
    val backup = remember {
        SettingsBackupFlow(
            context = context,
            scope = coroutineScope,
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

    // 每段自己带关键词（见 SettingsPageSections.kt）：搜「导入」「延时」这种只出现在说明里的词，
    // 也能把整段拉出来；分段有增删时，关键词和内容在同一个文件里，不容易漏。
    val lookup: (Int) -> String = { context.getString(it) }
    val visibleSections = listOf(
        SettingsNotifyKeywords,
        SettingsSmsKeywords,
        SettingsJumpKeywords,
        SettingsAppearanceKeywords,
        SettingsMaintenanceKeywords,
        SettingsBackupKeywords,
    ).filter { settingsSectionMatches(it, query, lookup) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = pageContentPadding(top = topContentPadding, bottom = bottomContentPadding),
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
        if (visibleSections.isEmpty()) {
            item {
                Card {
                    SettingsStatus(text = stringResource(R.string.settings_search_empty))
                }
            }
        }
        if (SettingsNotifyKeywords in visibleSections) {
            settingsNotifySection(values, callbacks, jumpNotificationModeOptions)
        }
        if (SettingsSmsKeywords in visibleSections) {
            settingsSmsSection(
                values = values,
                callbacks = callbacks,
                miuiIslandSupported = miuiIslandSupported,
                fillDelayOptions = fillDelayOptions,
                notifyMinutesOptions = notifyMinutesOptions,
                onOpenBlockedPicker = { showBlockedPicker = true },
                onOpenKeywordsDialog = { showKeywordsDialog = true },
                onOpenPatternDialog = { showPatternDialog = true },
            )
        }
        if (SettingsJumpKeywords in visibleSections) {
            settingsJumpSection(values, callbacks, monitorModeOptions, clonedAppUserOptions)
        }
        if (SettingsAppearanceKeywords in visibleSections) {
            settingsAppearanceSection(values, callbacks)
        }
        if (SettingsMaintenanceKeywords in visibleSections) {
            settingsMaintenanceSection(
                values = values,
                callbacks = callbacks,
                logLevelOptions = logLevelOptions,
                versionLabel = versionLabel,
                onOpenAbout = { uriHandler.openUri(ABOUT_PROJECT_URL) },
            )
        }
        if (SettingsBackupKeywords in visibleSections) {
            settingsBackupSection(
                onOpenExportCenter = { backup.showExportCenter = true },
                onImport = { importLauncher.launch(arrayOf(FullBackup.MIME_TYPE)) },
            )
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
            val preview = importing.second
            stringResource(
                R.string.settings_backup_import_confirm_summary,
                preview.rulesInBackup,
                preview.localRules,
                preview.rulesRemoved,
                preview.groupsInBackup,
                preview.prefsCount,
            ) + importExtraLine(preview) + importExtrasLine(preview) + importMailLine(preview) + BackupStampLine(preview.exportedAt)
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
                RuleImportSkippedBlock(rulePack.first.skipped)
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
            // 授权码默认带出去：整机备份就是为了换机不用重填；怕文件外传的自己关掉，走脱敏包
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
 * 「删过的云规则」名册和短信包账本这两段也在这份备份里。
 *
 * 只有真的带了东西才提一句：format 3 及更早的备份没有这两段（计数是 -1），
 * 那时候弹窗多说一句「另含 0 条」只会让人以为导入会清掉什么。
 */
@Composable
private fun importExtraLine(preview: FullBackup.Preview): String =
    if (preview.ignoredInBackup > 0 || preview.smsPacksInBackup > 0) {
        "\n" + stringResource(
            R.string.settings_backup_import_confirm_extra,
            preview.ignoredInBackup.coerceAtLeast(0),
            preview.smsPacksInBackup.coerceAtLeast(0),
        )
    } else {
        ""
    }

/**
 * format 5 起补进来的三段：拦截配置、记录、跳转历史。
 *
 * 同样是「备份里真有东西才提一句」：format 4 及更早的备份这三段是缺失的（计数 -1），
 * 那时候说「另含 0 条」等于暗示导入会清空它们。
 */
@Composable
private fun importExtrasLine(preview: FullBackup.Preview): String =
    if (preview.blockInBackup > 0 || preview.eventsInBackup > 0 || preview.historyInBackup > 0) {
        "\n" + stringResource(
            R.string.settings_backup_import_confirm_extras,
            preview.blockInBackup.coerceAtLeast(0),
            preview.eventsInBackup.coerceAtLeast(0),
            preview.historyInBackup.coerceAtLeast(0),
        )
    } else {
        ""
    }
/**
 * format 6 起的第四段：邮箱标题判据的词表。
 *
 * 同样是「备份里真有东西才提一句」：format 5 及更早没有这一段（计数 -1），
 * 说「另含 0 条」会让人以为导入会把本地词表清空。
 */
@Composable
private fun importMailLine(preview: FullBackup.Preview): String =
    if (preview.mailHintsInBackup > 0) {
        "\n" + stringResource(
            R.string.settings_backup_import_confirm_mail,
            preview.mailHintsInBackup,
        )
    } else {
        ""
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
    val smsDeleteAfterCode: Boolean,
    val smsSuppressNotification: Boolean,
    val noticeRecord: Boolean,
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
    val onSmsDeleteAfterCodeChange: (Boolean) -> Unit,
    val onSmsSuppressNotificationChange: (Boolean) -> Unit,
    val onNoticeRecordChange: (Boolean) -> Unit,
    val onSmsCodeFillDelayChange: (Int) -> Unit,
    val onSmsCodeKeywordsChange: (String) -> Unit,
    val onSmsCodePatternChange: (String) -> Unit,
    val onSmsCodeBlockedAppsChange: (Set<String>) -> Unit,
    val onSmsCodeNotifyMinutesChange: (Int) -> Unit,
    val onRequestSmsCodeNotifyPermission: () -> Unit,
    val onMailCodeEnabledChange: (Boolean) -> Unit,
    val onOpenMailCode: () -> Unit,
    val onOpenSmsCodeGuard: () -> Unit,
    val onOpenSmsCodeRules: () -> Unit,
    val onOpenSmsBlock: () -> Unit,
    val onOpenDiagnostics: () -> Unit,
    val onOpenTheme: () -> Unit,
    val onOpenAppList: () -> Unit,
)
