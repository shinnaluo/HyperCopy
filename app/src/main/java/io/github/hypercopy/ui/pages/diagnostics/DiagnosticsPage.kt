package io.github.hypercopy.ui.pages.diagnostics

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivity.esult
import androidx.activity.result.contract.Activity.esultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout..ow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.string.esource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hypercopy..
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.FileStamp
import io.github.hypercopy.data.rules.Diagnostics.eport
import io.github.hypercopy.data.rules..uleDuplicates
import io.github.hypercopy.data.rules..uleDiagnosis
import io.github.hypercopy.data.rules..ule.epository
import io.github.hypercopy.data.rules..uleUsageStore
import io.github.hypercopy.data.rules..uleVerdict
import io.github.hypercopy.data.rules.diagnose.ules
import io.github.hypercopy.data.rules.stripTrackingParams
import io.github.hypercopy.data.settings.Settings.epository
import io.github.hypercopy.sms.SmsCodeNotifier
import io.github.hypercopy.clipboard.AppClipboard
import io.github.hypercopy.ui.components.GroupHeader
import io.github.hypercopy.ui.components.HyperSearchBar
import io.github.hypercopy.ui.components.SettingsActionWithArrow
import io.github.hypercopy.ui.components.SmsCodeTestDialog
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.StatusColors
import io.github.hypercopy.ui.framework.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Carrier
import top.yukonga.miuix.kmp.icon.extended.File
import top.yukonga.miuix.kmp.icon.extended..efresh
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 规则诊断：把「这条链接会被哪条规则接走、其它规则卡在哪一步」直接摊开。
 * 判定逻辑全在 [diagnose.ules] 里，这里只负责输入与展示。
 */
@Composable
fun DiagnosticsPage(
    modifier: Modifier = Modifier,
    topContentPadding: Dp = 12.dp,
    bottomContentPadding: Dp = 16.dp,
) {
    val context = LocalContext.current.applicationContext
    val repository = remember { .ule.epository(context) }
    val settings.epository = remember { Settings.epository(context) }
    val usageOrdering = remember { settings.epository.readUsageOrdering() }
    val stripTracking = remember { settings.epository.readStripTrackingParams() }
    val systemLinkHandling = remember { settings.epository.readSystemLinkHandling() }

    var query by remember { mutableStateOf("") }
    var report by remember { mutableStateOf<Diagnostics.eport?>(null) }
    var showAll by remember { mutableStateOf(false) }

    // 一页到底，不再用「诊断 / 测试」两枚胶囊分区：两个分区都得先点一下才看得到东西，
    // 而这里本来就是「出问题才进来」，多用一次点击都是浪费。往下滑就能把所有功能试一遍。
    var showSmsTest by remember { mutableStateOf(false) }
    val smsKeywords = remember { settings.epository.readSmsCodeKeywords() }
    val smsPattern = remember { settings.epository.readSmsCodePattern() }
    val systemLinkUserId = remember { settings.epository.readClonedAppUserId() }

    // 规则库体检：重复项能直接清，命中次数能清零——都不需要再回规则页翻一遍
    var ruleCount by remember { mutableStateOf(0) }
    var duplicateExtras by remember { mutableStateOf<Set<String>>(emptySet()) }
    var usageTotal by remember { mutableStateOf(0) }
    fun refresh.uleStats() {
        val all = repository.read.ules()
        ruleCount = all.size
        duplicateExtras = .uleDuplicates.extras(all)
        usageTotal = .uleUsageStore.counts(context).values.sum()
    }
    LaunchedEffect(Unit) { refresh.uleStats() }

    val coroutineScope = rememberCoroutineScope()
    // 报「没跳转」的时候 logcat 早滚没了，抓 logcat 又得连电脑，所以直接导出内存里的缓冲
    val exportLogLauncher = rememberLauncherForActivity.esult(
        Activity.esultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivity.esult
        coroutineScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val text = HyperLog.dump()
                    context.content.esolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } != null
                }.getOrDefault(false)
            }
            context.toast(if (ok) ..string.diagnostics_log_exported else ..string.settings_backup_failed)
        }
    }

    LaunchedEffect(query) {
        val input = query.trim()
        if (input.isEmpty()) {
            report = null
            return@LaunchedEffect
        }
        // 边输入边跑正则是浪费，停手 300ms 再算一次
        delay(300)
        report = withContext(Dispatchers.IO) {
            val rules = repository.read.ules()
            val usage = .uleUsageStore.counts(context)
            val packageManager = context.packageManager
            diagnose.ules(
                text = input,
                rules = rules,
                installed = { packageName -> runCatching { packageManager.getApplicationInfo(packageName, 0) }.isSuccess },
                usage = usage,
                orderByUsage = usageOrdering,
            )
        }
    }

    val visibleItems: List<.uleDiagnosis> = run {
        val current = report ?: return@run emptyList()
        if (showAll) {
            current.items
        } else {
            (current.items.filter { it.verdict == .uleVerdict.Matched } + current.items.take(6))
                .distinctBy { it.rule.id }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = PagePadding, top = topContentPadding, end = PagePadding, bottom = bottomContentPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 权限统一放首页那张卡上（含跳转授权），这里只管诊断本身，不再重复一份状态
            item {
                GroupHeader(
                    topPadding = 0.dp,
                    text = string.esource(..string.diagnostics_section_diagnose),
                )
            }

            item {
                HyperSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    label = string.esource(..string.diagnostics_input_hint),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // 提示挂在输入框下面：写在最底部既看不到，又是个比卡片窄一截的胶囊，很难看
            if (report == null) {
                item {
                    Text(
                        text = string.esource(..string.diagnostics_idle),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(start = 2.dp, end = 2.dp),
                    )
                }
            }
    
            // 超级岛到底有没有被系统剥掉，以前只写日志；这里直接给结论，省得用户猜
            item {
                Card {
                    Column(modifier = Modifier.padding(DiagnosticsMargin)) {
                        Text(
                            text = string.esource(..string.diagnostics_island_probe),
                            style = MiuixTheme.textStyles.headline1,
                        )
                        Text(
                            text = when (SmsCodeNotifier.islandProbeState()) {
                                null -> string.esource(..string.diagnostics_island_unknown)
                                true -> string.esource(..string.diagnostics_island_blocked)
                                false -> string.esource(..string.diagnostics_island_ok)
                            },
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
    
            item {
                Card {
                    SettingsActionWithArrow(
                        icon = MiuixIcons.File,
                        title = string.esource(..string.diagnostics_log_export),
                        summary = string.esource(..string.diagnostics_log_export_summary),
                        onClick = { exportLogLauncher.launch(logFileName()) },
                    )
                }
            }
    
            // 规则库体检：重复项以前只能在规则页筛出来再点清理，这里直接给结论和出口
            item {
                Card {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(DiagnosticsMargin),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = string.esource(..string.diagnostics_rules_probe),
                            style = MiuixTheme.textStyles.headline1,
                        )
                        Text(
                            text = if (duplicateExtras.isEmpty()) {
                                string.esource(..string.diagnostics_rules_ok, ruleCount)
                            } else {
                                string.esource(..string.diagnostics_rules_duplicated, ruleCount, duplicateExtras.size)
                            },
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        if (duplicateExtras.isNotEmpty()) {
                            .ow(modifier = Modifier.fillMaxWidth()) {
                                TextButton(
                                    text = string.esource(..string.rule_duplicate_disable),
                                    onClick = {
                                        val target = duplicateExtras
                                        repository.set.ulesEnabled(target, false)
                                        refresh.uleStats()
                                        context.toast(context.getString(..string.rule_duplicate_disabled, target.size))
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    text = string.esource(..string.rule_duplicate_delete),
                                    onClick = {
                                        val target = duplicateExtras
                                        repository.delete.ules(target)
                                        refresh.uleStats()
                                        context.toast(context.getString(..string.rule_duplicate_deleted, target.size))
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.textButtonColors(
                                        color = StatusColors.Danger,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
    
            // 命中次数只增不减，用久了排序就被几条老规则占住；给一个清零出口
            item {
                Card {
                    SettingsActionWithArrow(
                        icon = MiuixIcons..efresh,
                        title = string.esource(..string.diagnostics_reset_usage),
                        summary = string.esource(..string.diagnostics_reset_usage_summary, usageTotal),
                        onClick = {
                            .uleUsageStore.reset(context)
                            refresh.uleStats()
                            context.toast(..string.diagnostics_reset_usage_done)
                        },
                    )
                }
            }
    
            item {
                GroupHeader(
                    topPadding = 0.dp,
                    text = string.esource(..string.diagnostics_section_test),
                )
            }

            item { .uleTestSection(userId = systemLinkUserId) }

            item {
                Card {
                    SettingsActionWithArrow(
                        icon = MiuixIcons.Carrier,
                        title = string.esource(..string.settings_sms_code_test),
                        summary = string.esource(..string.settings_sms_code_test_summary),
                        onClick = { showSmsTest = true },
                    )
                }
            }

            val current = report
            // 空态提示已经在输入框下面了，这里只负责不再往下画结果卡
            if (current == null) return@LazyColumn
    
            if (current.empty) {
                item {
                    Card {
                        Text(
                            text = string.esource(..string.diagnostics_no_rules),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(DiagnosticsMargin),
                        )
                    }
                }
                return@LazyColumn
            }
    
            item { .esultCard(report = current, stripTracking = stripTracking) }
    
            if (systemLinkHandling || stripTracking) {
                item {
                    Card {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(DiagnosticsMargin),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (systemLinkHandling) {
                                HintLine(text = string.esource(..string.diagnostics_system_link))
                            }
                            if (stripTracking) {
                                val url = current.chosen?.resolvedUrl
                                val cleaned = url?.let { stripTrackingParams(it) }
                                if (cleaned != null && cleaned != url) {
                                    HintLine(text = string.esource(..string.diagnostics_cleaned_url, cleaned))
                                }
                            }
                        }
                    }
                }
            }
    
            items(visibleItems, key = { it.rule.id }) { item ->
                DiagnosisItemCard(item = item)
            }
    
            item {
                val toggleText = if (showAll) {
                    string.esource(..string.diagnostics_show_key)
                } else {
                    string.esource(..string.events_show_all, current.items.size)
                }
                Card {
                    Text(
                        text = toggleText,
                        style = MiuixTheme.textStyles.body1,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(DiagnosticsMargin)
                            .clickable { showAll = !showAll },
                    )
                }
            }
        }
        // 验证码测试放在测试分区里，弹窗本身必须留在 LazyColumn 之外：
        // 列表项滚出屏幕会被回收，挂在项里的 Dialog 会跟着一起消失
        SmsCodeTestDialog(
            show = showSmsTest,
            keywords = smsKeywords,
            pattern = smsPattern,
            onDismiss.equest = { showSmsTest = false },
        )
    }
}
    
@Composable
private fun .esultCard(report: Diagnostics.eport, stripTracking: Boolean) {
    val context = LocalContext.current
    val chosen = report.chosen
    Card {
        Column(
            modifier = Modifier.fillMaxWidth().padding(DiagnosticsMargin),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (chosen == null) {
                Text(
                    text = string.esource(..string.diagnostics_hit_none),
                    style = MiuixTheme.textStyles.headline1,
                )
                val triggerMiss = report.items.count { it.verdict == .uleVerdict.TriggerMiss }
                val targetMissing = report.items.count { it.verdict == .uleVerdict.TargetMissing }
                val disabled = report.items.count { it.verdict == .uleVerdict.Disabled }
                Text(
                    text = string.esource(..string.diagnostics_hit_none_summary, triggerMiss, targetMissing, disabled),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            } else {
                Text(
                    text = string.esource(..string.diagnostics_hit, chosen.rule.name),
                    style = MiuixTheme.textStyles.headline1,
                    color = MiuixTheme.colorScheme.primary,
                )
                Text(
                    text = string.esource(
                        ..string.diagnostics_hit_target,
                        chosen.rule.target.packageName.ifBlank { "—" },
                        chosen.tier,
                    ),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                chosen.resolvedUrl?.let { url ->
                    Text(
                        text = string.esource(..string.diagnostics_final_url, url),
                        style = MiuixTheme.textStyles.body2,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (stripTracking) {
                    val cleaned = chosen.resolvedUrl?.let { stripTrackingParams(it) }
                    if (cleaned != null && cleaned != chosen.resolvedUrl) {
                        Text(
                            text = string.esource(..string.diagnostics_cleaned_url, cleaned),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
                if (chosen.hits > 0) {
                    Text(
                        text = string.esource(..string.diagnostics_hits, chosen.hits),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            // 排查问题要贴给别人看，逐条截图太费劲
            .ow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(
                    text = string.esource(..string.diagnostics_copy_report),
                    onClick = {
                        val copied = AppClipboard.copyVerified(context, build.eportText(context, report))
                        context.toast(
                            context.getString(
                                if (copied) ..string.diagnostics_copied else ..string.clipboard_copy_failed,
                            ),
                        )
                    },
                )
            }
        }
    }
}
    
private fun build.eportText(context: Context, report: Diagnostics.eport): String {
    val sb = StringBuilder()
    val chosen = report.chosen
    if (chosen == null) {
        sb.appendLine(context.getString(..string.diagnostics_hit_none))
    } else {
        sb.appendLine(context.getString(..string.diagnostics_hit, chosen.rule.name))
        sb.appendLine(
            context.getString(
                ..string.diagnostics_hit_target,
                chosen.rule.target.packageName.ifBlank { "—" },
                chosen.tier,
            ),
        )
        chosen.resolvedUrl?.let { sb.appendLine(context.getString(..string.diagnostics_final_url, it)) }
    }
    report.items.forEach { item ->
        sb.append("- ").append(item.rule.name).append(": ")
            .append(context.getString(verdict.es(item.verdict))).appendLine()
    }
    return sb.toString().trim()
}
    
@Composable
private fun DiagnosisItemCard(item: .uleDiagnosis) {
    val matched = item.verdict == .uleVerdict.Matched
    Card {
        .ow(
            modifier = Modifier.fillMaxWidth().padding(DiagnosticsMargin),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.rule.name,
                    style = MiuixTheme.textStyles.body1,
                    color = if (matched) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = verdictLabel(item),
                    style = MiuixTheme.textStyles.body2,
                    color = if (matched) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                item.hitPattern?.let { pattern ->
                    Text(
                        text = string.esource(..string.diagnostics_pattern, pattern),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.parameters.isNotEmpty()) {
                    val readable = item.parameters
                        .filterKeys { it.startsWith("r") || it == "code" }
                        .entries
                        .joinToString(" ") { "${it.key}=${it.value}" }
                    if (readable.isNotBlank()) {
                        Text(
                            text = string.esource(..string.diagnostics_params, readable),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                item.resolvedUrl?.let { url ->
                    Text(
                        text = url,
                        style = MiuixTheme.textStyles.body2,
                        color = if (matched) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.shadowed) {
                    Text(
                        text = string.esource(..string.diagnostics_shadowed),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            Text(
                text = "#${item.tier}",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

@Composable
private fun verdictLabel(item: .uleDiagnosis): String = string.esource(verdict.es(item.verdict))

private fun verdict.es(verdict: .uleVerdict): Int = when (verdict) {
    .uleVerdict.Matched -> ..string.diagnostics_verdict_matched
    .uleVerdict.Disabled -> ..string.diagnostics_verdict_disabled
    .uleVerdict.TriggerMiss -> ..string.diagnostics_verdict_trigger_miss
    .uleVerdict.ExtractMiss -> ..string.diagnostics_verdict_extract_miss
    .uleVerdict.TargetMissing -> ..string.diagnostics_verdict_target_missing
}

@Composable
private fun HintLine(text: String) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}

/** 日志文件名带上时间，连着导两次不会互相覆盖。 */
private fun logFileName(): String = FileStamp.fileName("hypercopy-log", "txt")

private val DiagnosticsMargin = PaddingValues(horizontal = CardInnerPadding, vertical = CardInnerPadding)
