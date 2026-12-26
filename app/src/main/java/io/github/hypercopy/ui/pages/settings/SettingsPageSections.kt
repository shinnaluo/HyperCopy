package io.github.hypercopy.ui.pages.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.R
import io.github.hypercopy.ui.components.GroupHeader
import io.github.hypercopy.ui.components.SettingsActionWithArrow
import io.github.hypercopy.ui.components.SettingsRow
import io.github.hypercopy.ui.framework.IconSizeSm
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.pages.rules.FilterSelectChip
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Check
import top.yukonga.miuix.kmp.icon.extended.File
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 设置页各段的内容，以及各自的搜索关键词。
 *
 * 关键词原来统一堆在页面顶部：加一行设置、忘了在那一堆 `R.string` 里补一个，搜索就永远搜不到它，
 * 而且没有任何报错。现在关键词和分段放在同一个文件里，改一行就在眼皮底下。
 */

/** 搜索匹配：关键词任意命中即可。抽成纯函数是为了能单测（`getString` 由调用方给）。 */
internal fun settingsSectionMatches(
    keywords: IntArray,
    query: String,
    lookup: (Int) -> String,
): Boolean {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return true
    return keywords.any { lookup(it).contains(trimmed, ignoreCase = true) }
}

/**
 * 每段的关键词 = 该段卡片渲染的全部文案（标题 + 说明）。
 *
 * 卡片那几张表（`NotifyCardText` 等）就放在各自的卡片函数上面，口径是「卡片上写了什么，
 * 就搜得到什么」。以前是手写的一份关键词清单，少一个说明看不出来：搜「白名单」一条结果都
 * 没有，因为这个词只活在 `app_list_summary` 里；「厂商拦截」「统计参数」「最近任务」一样。
 */

/** 备份卡两个按钮的标题和说明：搜「导入」「导出」都靠它。 */
private val BackupCardText = intArrayOf(
    R.string.settings_backup_import,
    R.string.settings_backup_import_summary,
    R.string.settings_export_center,
    R.string.settings_export_center_summary,
)

internal val SettingsNotifyKeywords =
    intArrayOf(R.string.settings_section_notify) + NotifyCardText

internal val SettingsSmsKeywords =
    intArrayOf(R.string.settings_section_sms) + SmsCardText + MailCardText

internal val SettingsJumpKeywords =
    intArrayOf(R.string.settings_section_behaviour) + JumpCardText

internal val SettingsAppearanceKeywords =
    intArrayOf(R.string.settings_section_appearance) + AppearanceCardText

internal val SettingsMaintenanceKeywords =
    intArrayOf(R.string.settings_section_maintenance) + MaintenanceCardText

internal val SettingsBackupKeywords = BackupCardText

/**
 * 段名本身。搜索时会单独拿它比一次，见 [settingsSectionNameHit]。
 *
 * 「通用设置」这四个字只出现在段名里：段里四张卡的文案一句都不含，只按卡过滤的话，
 * 用户照分段选择器上写的那样搜「通用设置」，回来是一行段名、底下空白——像坏了。
 */
internal val SettingsGeneralTitleKeywords = intArrayOf(R.string.settings_section_general)

internal val SettingsSmsTitleKeywords = intArrayOf(R.string.settings_section_sms)

/**
 * 搜索词打在段名上，说明用户要找的就是这一整段：这时段里每张卡都算命中。
 *
 * 反过来不能省：段名和卡文案是两套词，卡上「短信验证码」、段名「验证码提取」，
 * 搜后三个字命中段名却命中不了任何一张卡。
 *
 * 只在段名这一层放宽：`Sms` 段里搜「邮箱」时「验证码提取」不命中，两张卡照旧各按各的过滤，
 * 三十多行短信设置不会因为段名通过就被铺出来。
 */
internal fun settingsSectionNameHit(
    titleKeywords: IntArray,
    query: String,
    lookup: (Int) -> String,
): Boolean = query.isNotBlank() && settingsSectionMatches(titleKeywords, query, lookup)

/**
 * 通用设置 = 通知、外观、维护、备份四段合起来。
 *
 * 这四段都是「装完就不用再动」的设置，原来各自占一屏，分段选择器里排了六项，
 * 真正要反复调的「验证码提取 / 复制直达」反倒被挤到中间。合并后选择器只剩三项。
 */
internal val SettingsGeneralKeywords =
    intArrayOf(R.string.settings_section_general) +
        SettingsNotifyKeywords +
        SettingsAppearanceKeywords +
        SettingsMaintenanceKeywords +
        SettingsBackupKeywords

/**
 * 设置页的三个功能块：分段选择器、搜索命中时的段标题、每段的关键词，全都读这一张表。
 *
 * 原来六段一路排在一屏里，加两行就要多滑半屏；分成「一段一屏」之后，顶上那个选择器和规则页的
 * 「分类：网盘类 ▾」同一套交互——点开列出来，选完自动收起。
 *
 * 六项还是太多：通知、外观、维护、备份这四段都是一次性设置，合成了第一项 [General]，
 * 只剩「验证码提取」「复制直达」两个日常会调的分段。
 */
internal enum class SettingsBlock(val titleRes: Int, val keywords: IntArray) {
    General(R.string.settings_section_general, SettingsGeneralKeywords),
    Sms(R.string.settings_section_sms, SettingsSmsKeywords),
    Jump(R.string.settings_section_behaviour, SettingsJumpKeywords),
}

/** 选择器：左边是「分段：验证码与邮件」，点一下在下面展开选项卡片。 */
@Composable
internal fun SettingsBlockBar(
    currentLabel: String,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    // 左右各让出 12dp：搜索框是自带这层留白的，分段条贴着列表边（12dp）就会比它宽出一截，
    // 两个头部控件上下摆在一起看着像没对齐。让出这一层以后两者左右边缘齐平。
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SpacingMd),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterSelectChip(
            label = stringResource(R.string.settings_block_chip_label),
            value = currentLabel,
            expanded = expanded,
            onClick = onToggle,
            modifier = Modifier.weight(1f),
            spread = true,
        )
    }
}

/** 展开后的分段列表：一行一段，当前段末尾带勾。 */
@Composable
internal fun SettingsBlockPanel(
    selectedTitleRes: Int,
    onSelect: (Int) -> Unit,
) {
    val blocks = SettingsBlock.entries
    Card(modifier = Modifier.fillMaxWidth()) {
        blocks.forEachIndexed { index, block ->
            SettingsRow(
                title = stringResource(block.titleRes),
                summary = "",
                onClick = { onSelect(index) },
                trailing = if (block.titleRes == selectedTitleRes) {
                    {
                        Icon(
                            imageVector = MiuixIcons.Basic.Check,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.primary,
                            modifier = Modifier.size(IconSizeSm),
                        )
                    }
                } else {
                    null
                },
            )
        }
    }
}

/**
 * 通用设置：通知、外观、维护、备份四段按这个顺序排在一屏里。
 *
 * 合成一段后每段原来由分段选择器代劳的「现在看的是哪一块」没了，所以每段头上补一行段名，
 * 否则四张卡片连着排下来，用户不知道「隐藏最近任务」和「导入备份」已经不在一类里。
 *
 * 搜索时每段还要按自己的关键词再过一遍：合成一段之前搜「导入」只出备份那一段，合成之后
 * 只按合集过滤，只要合集里有一句命中就把四段全铺出来——搜一个词回来一整屏，等于没搜。
 *
 * 例外是段名自己：搜「通用设置」时四张卡的文案都不含这四个字，逐张过滤会剩一行段名、
 * 底下什么都没有，所以段名命中就整段都出（见 [settingsSectionNameHit]）。
 */
internal fun LazyListScope.settingsGeneralSection(
    values: SettingsValues,
    callbacks: SettingsCallbacks,
    jumpNotificationModeOptions: List<JumpNotificationModeOption>,
    logLevelOptions: List<LogLevelOption>,
    onOpenExportCenter: () -> Unit,
    onImport: () -> Unit,
    query: String,
    lookup: (Int) -> String,
) {
    val searching = query.isNotBlank()
    val wholeSection = settingsSectionNameHit(SettingsGeneralTitleKeywords, query, lookup)
    fun shows(keywords: IntArray): Boolean =
        !searching || wholeSection || settingsSectionMatches(keywords, query, lookup)
    if (shows(SettingsNotifyKeywords)) {
        item { GroupHeader(stringResource(R.string.settings_section_notify)) }
        settingsNotifySection(values, callbacks, jumpNotificationModeOptions)
    }
    if (shows(SettingsAppearanceKeywords)) {
        item { GroupHeader(stringResource(R.string.settings_section_appearance)) }
        settingsAppearanceSection(values, callbacks)
    }
    if (shows(SettingsMaintenanceKeywords)) {
        item { GroupHeader(stringResource(R.string.settings_section_maintenance)) }
        settingsMaintenanceSection(values, callbacks, logLevelOptions)
    }
    if (shows(SettingsBackupKeywords)) {
        item { GroupHeader(stringResource(R.string.settings_section_backup)) }
        settingsBackupSection(onOpenExportCenter = onOpenExportCenter, onImport = onImport)
    }
}

internal fun LazyListScope.settingsNotifySection(
    values: SettingsValues,
    callbacks: SettingsCallbacks,
    jumpNotificationModeOptions: List<JumpNotificationModeOption>,
) {
    item {
        NotifySettingsCard(
            jumpNotificationMode = values.jumpNotificationMode,
            jumpNotificationModeOptions = jumpNotificationModeOptions,
            onJumpNotificationModeChange = callbacks.onJumpNotificationModeChange,
            // 只有「会真的走岛」才算数：短信开关关着、或者开着写剪贴板时，
            // 验证码根本不会走岛，这时候不该为了它把开关露出来
            smsIslandActive = values.smsCodeEnabled && values.smsCodeIsland && !values.smsCodeClipboard,
            miuiIslandBypassRestriction = values.miuiIslandBypassRestriction,
            onMiuiIslandBypassRestrictionChange = callbacks.onMiuiIslandBypassRestrictionChange,
        )
    }
}

/**
 * 「验证码与邮件」这一屏是两张卡：短信验证码三十多行、邮箱验证码三行。
 *
 * 搜索必须按卡过滤，不能按段过滤：段关键词是两张卡的合集，搜「邮箱」这一屏会命中，
 * 然后把上面三十多行短信设置原样铺下来，真正想看的那张卡在屏幕外——等于没搜。
 * 通用设置那四段早就是这么各管各的（见 [settingsGeneralSection]），这里对齐。
 */
internal fun LazyListScope.settingsSmsSection(
    values: SettingsValues,
    callbacks: SettingsCallbacks,
    miuiIslandSupported: Boolean,
    fillDelayOptions: List<FillDelayOption>,
    charDelayOptions: List<FillDelayOption>,
    notifyMinutesOptions: List<NotifyMinutesOption>,
    onOpenBlockedApps: () -> Unit,
    onOpenKeywordsDialog: () -> Unit,
    onOpenPatternDialog: () -> Unit,
    query: String,
    lookup: (Int) -> String,
) {
    val searching = query.isNotBlank()
    // 搜段名本身（「验证码提取」）时两张卡都出：段名里的字卡文案未必有，逐张过滤会剩个空壳
    val wholeSection = settingsSectionNameHit(SettingsSmsTitleKeywords, query, lookup)
    if (!searching || wholeSection || settingsSectionMatches(SmsCardText, query, lookup)) {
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
                smsCodeCharDelay = values.smsCodeCharDelay,
                charDelayOptions = charDelayOptions,
                smsCodeAutoSubmit = values.smsCodeAutoSubmit,
                smsCodeBlockedApps = values.smsCodeBlockedApps,
                smsCodeKeywords = values.smsCodeKeywords,
                smsCodeNotifyMinutes = values.smsCodeNotifyMinutes,
                smsDeleteAfterCode = values.smsDeleteAfterCode,
                smsSuppressNotification = values.smsSuppressNotification,
                noticeRecord = values.noticeRecord,
                notifyMinutesOptions = notifyMinutesOptions,
                onSmsCodeEnabledChange = callbacks.onSmsCodeEnabledChange,
                onRequestSmsCodeNotifyPermission = callbacks.onRequestSmsCodeNotifyPermission,
                onSmsCodeClipboardChange = callbacks.onSmsCodeClipboardChange,
                onSmsCodeIslandChange = callbacks.onSmsCodeIslandChange,
                onSmsDeleteAfterCodeChange = callbacks.onSmsDeleteAfterCodeChange,
                onSmsSuppressNotificationChange = callbacks.onSmsSuppressNotificationChange,
                onNoticeRecordChange = callbacks.onNoticeRecordChange,
                onSmsCodeAutoFillChange = callbacks.onSmsCodeAutoFillChange,
                onSmsCodeFillDelayChange = callbacks.onSmsCodeFillDelayChange,
                onSmsCodeCharDelayChange = callbacks.onSmsCodeCharDelayChange,
                onSmsCodeAutoSubmitChange = callbacks.onSmsCodeAutoSubmitChange,
                onSmsCodeNotifyMinutesChange = callbacks.onSmsCodeNotifyMinutesChange,
                onOpenBlockedApps = onOpenBlockedApps,
                onOpenKeywordsDialog = onOpenKeywordsDialog,
                onOpenPatternDialog = onOpenPatternDialog,
                onOpenSmsCodeGuard = callbacks.onOpenSmsCodeGuard,
            )
        }
    }
    // 邮箱验证码：独立卡片，短信关着也在
    if (!searching || settingsSectionMatches(MailCardText, query, lookup)) {
        item {
            MailCodeSettingsCard(
                mailCodeEnabled = values.mailCodeEnabled,
                onMailCodeEnabledChange = callbacks.onMailCodeEnabledChange,
                onOpenMailCode = callbacks.onOpenMailCode,
            )
        }
    }
}

internal fun LazyListScope.settingsJumpSection(
    values: SettingsValues,
    callbacks: SettingsCallbacks,
    clonedAppUserOptions: List<ClonedAppUserOption>,
) {
    item {
        JumpSettingsCard(
            stripTrackingParams = values.stripTrackingParams,
            onStripTrackingParamsChange = callbacks.onStripTrackingParamsChange,
            usageOrdering = values.usageOrdering,
            onUsageOrderingChange = callbacks.onUsageOrderingChange,
            linkInterceptEnabled = values.linkInterceptEnabled,
            onLinkInterceptEnabledChange = callbacks.onLinkInterceptEnabledChange,
            onOpenLinkInterceptApps = callbacks.onOpenLinkInterceptApps,
            onOpenLinkInterceptExclusions = callbacks.onOpenLinkInterceptExclusions,
            detectClonedApp = values.detectClonedApp,
            onDetectClonedAppChange = callbacks.onDetectClonedAppChange,
            clonedAppUserId = values.clonedAppUserId,
            clonedAppUserOptions = clonedAppUserOptions,
            onClonedAppUserIdChange = callbacks.onClonedAppUserIdChange,
            onOpenAppList = callbacks.onOpenAppList,
        )
    }
}

internal fun LazyListScope.settingsAppearanceSection(
    values: SettingsValues,
    callbacks: SettingsCallbacks,
) {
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

internal fun LazyListScope.settingsMaintenanceSection(
    values: SettingsValues,
    callbacks: SettingsCallbacks,
    logLevelOptions: List<LogLevelOption>,
) {
    item {
        MaintenanceSettingsCard(
            onOpenDiagnostics = callbacks.onOpenDiagnostics,
            logLevel = values.logLevel,
            logLevelOptions = logLevelOptions,
            onLogLevelChange = callbacks.onLogLevelChange,
            autoCheckUpdate = values.autoCheckUpdate,
            onAutoCheckUpdateChange = callbacks.onAutoCheckUpdateChange,
        )
    }
}

internal fun LazyListScope.settingsBackupSection(
    onOpenExportCenter: () -> Unit,
    onImport: () -> Unit,
) {
    item {
        Card {
            // 三个页面各自一个导出按钮太散，这里合成一个入口
            SettingsActionWithArrow(
                icon = MiuixIcons.File,
                title = stringResource(R.string.settings_export_center),
                summary = stringResource(R.string.settings_export_center_summary),
                onClick = onOpenExportCenter,
            )
            SettingsActionWithArrow(
                icon = MiuixIcons.Refresh,
                title = stringResource(R.string.settings_backup_import),
                summary = stringResource(R.string.settings_backup_import_summary),
                onClick = onImport,
            )
        }
    }
}
