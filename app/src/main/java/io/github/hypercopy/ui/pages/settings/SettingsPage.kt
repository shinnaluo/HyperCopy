package io.github.hypercopy.ui.pages.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import io.github.hypercopy.Config
import io.github.hypercopy.MiuiDevice
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.RuleTransfer
import io.github.hypercopy.data.settings.FullBackup
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.data.systemlink.AndroidUser
import io.github.hypercopy.ui.components.GroupHeader
import io.github.hypercopy.ui.components.HyperSearchBar
import io.github.hypercopy.ui.components.SettingsStatus
import io.github.hypercopy.ui.components.SmsCodeTextDialog
import io.github.hypercopy.ui.components.SwitchRow
import io.github.hypercopy.ui.framework.AppTimeText
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.pageContentPadding
import io.github.hypercopy.ui.framework.toast
import io.github.hypercopy.ui.framework.toastLong
import io.github.hypercopy.data.settings.JumpNotificationMode
import io.github.hypercopy.ui.pages.rules.RuleImportGroupsLine
import io.github.hypercopy.ui.pages.rules.applyRulePlan
import io.github.hypercopy.ui.pages.rules.ruleImportSummary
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
    val coroutineScope = rememberCoroutineScope()
    val logLevelOptions = logLevelOptions()
    val miuiIslandSupported = remember { MiuiDevice.supportsFocusNotification() }
    val jumpNotificationModeOptions = jumpNotificationModeOptions(miuiIslandSupported)
    val clonedAppUserOptions = clonedAppUserOptions(values.clonedAppUsers)
    val fillDelayOptions = smsFillDelayOptions()
    val charDelayOptions = smsCharDelayOptions()
    val notifyMinutesOptions = smsNotifyMinutesOptions()
    var showKeywordsDialog by remember { mutableStateOf(false) }
    var showPatternDialog by remember { mutableStateOf(false) }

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
    // 设置项攒到六段以后整页要滑三屏，所以分成「一段一屏」：顶上那个和规则页同款的选择器
    // 说现在在哪一段，点开一张小卡片换段。搜索时不看分段——搜的是全页，命中哪段就列哪段。
    // 六段里四段是装完就不动的（通知 / 外观 / 维护 / 备份），已合成第一段「通用设置」。
    var blockIndex by rememberSaveable { mutableIntStateOf(0) }
    var blockPanelOpen by remember { mutableStateOf(false) }
    val searching = query.isNotBlank()

    // 每段自己带关键词（见 SettingsPageSections.kt）：搜「导入」「延时」这种只出现在说明里的词，
    // 也能把整段拉出来；分段有增删时，关键词和内容在同一个文件里，不容易漏。
    // 关键词表一共六十来条 string，每敲一个字都重新 getString 一遍没必要：按 id 记下来复用。
    // 语言在应用内切换时会重建 Activity，这份缓存跟着 remember 一起没了，不会留下旧语言的串。
    val lookup: (Int) -> String = remember(context) {
        val cache = HashMap<Int, String>(64)
        val resolve: (Int) -> String = { id -> cache.getOrPut(id) { context.getString(id) } }
        resolve
    }
    val allBlocks = SettingsBlock.entries
    val visibleBlocks = allBlocks.filter { settingsSectionMatches(it.keywords, query, lookup) }
    val currentBlock = allBlocks.getOrElse(blockIndex) { allBlocks.first() }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = pageContentPadding(top = topContentPadding, bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(SpacingMd),
    ) {
        item {
            HyperSearchBar(
                query = query,
                onQueryChange = {
                    query = it
                    // 一开始打字就把展开的卡片收起来：它压在搜索结果上面，白占半屏
                    blockPanelOpen = false
                },
                label = stringResource(R.string.settings_search_hint),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (!searching) {
            item {
                SettingsBlockBar(
                    currentLabel = stringResource(currentBlock.titleRes),
                    expanded = blockPanelOpen,
                    onToggle = { blockPanelOpen = !blockPanelOpen },
                )
            }
            if (blockPanelOpen) {
                item {
                    SettingsBlockPanel(
                        selectedTitleRes = currentBlock.titleRes,
                        onSelect = { index ->
                            blockIndex = index
                            blockPanelOpen = false
                        },
                    )
                }
            }
        }
        if (visibleBlocks.isEmpty()) {
            item {
                Card {
                    SettingsStatus(text = stringResource(R.string.settings_search_empty))
                }
            }
        }
        val blocksToRender = if (searching) visibleBlocks else listOf(currentBlock)
        blocksToRender.forEach { block ->
            // 搜索时结果可能横跨好几段，每段前面补一行段名，否则用户不知道这条设置属于哪一屏
            if (searching) {
                item { GroupHeader(stringResource(block.titleRes)) }
            }
            settingsBlockContent(
                block = block,
                values = values,
                callbacks = callbacks,
                jumpNotificationModeOptions = jumpNotificationModeOptions,
                miuiIslandSupported = miuiIslandSupported,
                fillDelayOptions = fillDelayOptions,
                charDelayOptions = charDelayOptions,
                notifyMinutesOptions = notifyMinutesOptions,
                clonedAppUserOptions = clonedAppUserOptions,
                logLevelOptions = logLevelOptions,
                onOpenKeywordsDialog = { showKeywordsDialog = true },
                onOpenPatternDialog = { showPatternDialog = true },
                onOpenExportCenter = { backup.showExportCenter = true },
                onImport = { importLauncher.launch(arrayOf(FullBackup.MIME_TYPE)) },
                query = query,
                lookup = lookup,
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
            ) + importExtraLine(preview) + importExtrasLine(preview) + importMailLine(preview) +
                importRedactedLine(preview) + BackupStampLine(preview.exportedAt)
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
                RuleImportGroupsLine(rulePack.second.groupsAdded)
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
                                    runCatching { applyRulePlan(context.applicationContext, plan) }.getOrNull()
                                }
                                if (result == null) {
                                    context.toast(R.string.settings_backup_failed)
                                } else {
                                    context.toastLong(ruleImportSummary(context, result, skipped))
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
 * 备份里被脱敏跳过的凭据：导出时关掉「包含授权码」才会有。
 *
 * 这份文件照样能完整恢复其它一切，唯独这几项是空着的——不说一句，用户会以为
 * 邮箱验证码也跟着搬过来了，直到下一次收信才发现没配置。
 */
@Composable
private fun importRedactedLine(preview: FullBackup.Preview): String =
    if (preview.redactedInBackup > 0) {
        "\n" + stringResource(
            R.string.settings_backup_import_confirm_redacted,
            preview.redactedInBackup,
        )
    } else {
        ""
    }

/** 渲染一个功能块的内容：分段模式只渲染当前段，搜索模式把命中的段依次渲染。 */
private fun LazyListScope.settingsBlockContent(
    block: SettingsBlock,
    values: SettingsValues,
    callbacks: SettingsCallbacks,
    jumpNotificationModeOptions: List<JumpNotificationModeOption>,
    miuiIslandSupported: Boolean,
    fillDelayOptions: List<FillDelayOption>,
    charDelayOptions: List<FillDelayOption>,
    notifyMinutesOptions: List<NotifyMinutesOption>,
    clonedAppUserOptions: List<ClonedAppUserOption>,
    logLevelOptions: List<LogLevelOption>,
    onOpenKeywordsDialog: () -> Unit,
    onOpenPatternDialog: () -> Unit,
    onOpenExportCenter: () -> Unit,
    onImport: () -> Unit,
    query: String,
    lookup: (Int) -> String,
) {
    when (block) {
        SettingsBlock.General -> settingsGeneralSection(
            values = values,
            callbacks = callbacks,
            jumpNotificationModeOptions = jumpNotificationModeOptions,
            logLevelOptions = logLevelOptions,
            onOpenExportCenter = onOpenExportCenter,
            onImport = onImport,
            query = query,
            lookup = lookup,
        )

        SettingsBlock.Sms -> settingsSmsSection(
            values = values,
            callbacks = callbacks,
            miuiIslandSupported = miuiIslandSupported,
            fillDelayOptions = fillDelayOptions,
            charDelayOptions = charDelayOptions,
            notifyMinutesOptions = notifyMinutesOptions,
            onOpenBlockedApps = callbacks.onOpenBlockedApps,
            onOpenKeywordsDialog = onOpenKeywordsDialog,
            onOpenPatternDialog = onOpenPatternDialog,
            // 这一屏是两张卡（短信 / 邮箱），搜索得按卡过滤：否则搜「邮箱」会把
            // 上面三十多行短信设置一起铺下来，命中的那张卡留在屏幕外
            query = query,
            lookup = lookup,
        )
        SettingsBlock.Jump -> settingsJumpSection(values, callbacks, clonedAppUserOptions)
    }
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
    val jumpNotificationMode: JumpNotificationMode,
    val stripTrackingParams: Boolean,
    val usageOrdering: Boolean,
    val linkInterceptEnabled: Boolean,
    val smsCodeEnabled: Boolean,
    val smsCodeAutoFill: Boolean,
    val smsCodeClipboard: Boolean,
    val smsCodeIsland: Boolean,
    val smsCodeFillDelay: Int,
    val smsCodeCharDelay: Int,
    val smsCodeAutoSubmit: Boolean,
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
    val onLinkInterceptEnabledChange: (Boolean) -> Unit,
    val onOpenLinkInterceptApps: () -> Unit,
    val onOpenLinkInterceptExclusions: () -> Unit,
    val onSmsCodeEnabledChange: (Boolean) -> Unit,
    val onSmsCodeAutoFillChange: (Boolean) -> Unit,
    val onSmsCodeClipboardChange: (Boolean) -> Unit,
    val onSmsCodeIslandChange: (Boolean) -> Unit,
    val onSmsDeleteAfterCodeChange: (Boolean) -> Unit,
    val onSmsSuppressNotificationChange: (Boolean) -> Unit,
    val onNoticeRecordChange: (Boolean) -> Unit,
    val onSmsCodeFillDelayChange: (Int) -> Unit,
    val onSmsCodeCharDelayChange: (Int) -> Unit,
    val onSmsCodeAutoSubmitChange: (Boolean) -> Unit,
    val onSmsCodeKeywordsChange: (String) -> Unit,
    val onSmsCodePatternChange: (String) -> Unit,
    val onOpenBlockedApps: () -> Unit,
    val onSmsCodeNotifyMinutesChange: (Int) -> Unit,
    val onRequestSmsCodeNotifyPermission: () -> Unit,
    val onMailCodeEnabledChange: (Boolean) -> Unit,
    val onOpenMailCode: () -> Unit,
    val onOpenSmsCodeGuard: () -> Unit,
    val onOpenDiagnostics: () -> Unit,
    val onOpenTheme: () -> Unit,
    val onOpenAppList: () -> Unit,
)
