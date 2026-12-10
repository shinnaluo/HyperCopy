package io.github.hypercopy.ui.pages.diagnostics

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hypercopy.R
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.rules.DiagnosticsReport
import io.github.hypercopy.data.rules.RuleDiagnosis
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.RuleUsageStore
import io.github.hypercopy.data.rules.RuleVerdict
import io.github.hypercopy.data.rules.diagnoseRules
import io.github.hypercopy.data.rules.stripTrackingParams
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.sms.SmsCodeNotifier
import io.github.hypercopy.clipboard.AppClipboard
import io.github.hypercopy.ui.components.HyperSearchBar
import io.github.hypercopy.ui.components.SettingsActionWithArrow
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.File
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 规则诊断：把「这条链接会被哪条规则接走、其它规则卡在哪一步」直接摊开。
 * 判定逻辑全在 [diagnoseRules] 里，这里只负责输入与展示。
 */
@Composable
fun DiagnosticsPage(
    modifier: Modifier = Modifier,
    topContentPadding: Dp = 12.dp,
    bottomContentPadding: Dp = 16.dp,
) {
    val context = LocalContext.current.applicationContext
    val repository = remember { RuleRepository(context) }
    val settingsRepository = remember { SettingsRepository(context) }
    val usageOrdering = remember { settingsRepository.readUsageOrdering() }
    val stripTracking = remember { settingsRepository.readStripTrackingParams() }
    val systemLinkHandling = remember { settingsRepository.readSystemLinkHandling() }

    var query by remember { mutableStateOf("") }
    var report by remember { mutableStateOf<DiagnosticsReport?>(null) }
    var showAll by remember { mutableStateOf(false) }

    val coroutineScope = rememberCoroutineScope()
    // 报「没跳转」的时候 logcat 早滚没了，抓 logcat 又得连电脑，所以直接导出内存里的缓冲
    val exportLogLauncher = rememberLauncherForActivityResult(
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

    LaunchedEffect(query) {
        val input = query.trim()
        if (input.isEmpty()) {
            report = null
            return@LaunchedEffect
        }
        // 边输入边跑正则是浪费，停手 300ms 再算一次
        delay(300)
        report = withContext(Dispatchers.IO) {
            val rules = repository.readRules()
            val usage = RuleUsageStore.counts(context)
            val packageManager = context.packageManager
            diagnoseRules(
                text = input,
                rules = rules,
                installed = { packageName -> runCatching { packageManager.getApplicationInfo(packageName, 0) }.isSuccess },
                usage = usage,
                orderByUsage = usageOrdering,
            )
        }
    }

    val visibleItems: List<RuleDiagnosis> = run {
        val current = report ?: return@run emptyList()
        if (showAll) {
            current.items
        } else {
            (current.items.filter { it.verdict == RuleVerdict.Matched } + current.items.take(6))
                .distinctBy { it.rule.id }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = PagePadding, top = topContentPadding, end = PagePadding, bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            HyperSearchBar(
                query = query,
                onQueryChange = { query = it },
                label = stringResource(R.string.diagnostics_input_hint),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // 超级岛到底有没有被系统剥掉，以前只写日志；这里直接给结论，省得用户猜
        item {
            Card {
                Column(modifier = Modifier.padding(DiagnosticsMargin)) {
                    Text(
                        text = stringResource(R.string.diagnostics_island_probe),
                        style = MiuixTheme.textStyles.headline1,
                    )
                    Text(
                        text = when (SmsCodeNotifier.islandProbeState()) {
                            null -> stringResource(R.string.diagnostics_island_unknown)
                            true -> stringResource(R.string.diagnostics_island_blocked)
                            false -> stringResource(R.string.diagnostics_island_ok)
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
                    title = stringResource(R.string.diagnostics_log_export),
                    summary = stringResource(R.string.diagnostics_log_export_summary),
                    onClick = { exportLogLauncher.launch(logFileName()) },
                )
            }
        }

        val current = report
        if (current == null) {
            item {
                Card {
                    Text(
                        text = stringResource(R.string.diagnostics_idle),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(DiagnosticsMargin),
                    )
                }
            }
            return@LazyColumn
        }

        if (current.empty) {
            item {
                Card {
                    Text(
                        text = stringResource(R.string.diagnostics_no_rules),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(DiagnosticsMargin),
                    )
                }
            }
            return@LazyColumn
        }

        item { ResultCard(report = current, stripTracking = stripTracking) }

        if (systemLinkHandling || stripTracking) {
            item {
                Card {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(DiagnosticsMargin),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (systemLinkHandling) {
                            HintLine(text = stringResource(R.string.diagnostics_system_link))
                        }
                        if (stripTracking) {
                            val url = current.chosen?.resolvedUrl
                            val cleaned = url?.let { stripTrackingParams(it) }
                            if (cleaned != null && cleaned != url) {
                                HintLine(text = stringResource(R.string.diagnostics_cleaned_url, cleaned))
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
                stringResource(R.string.diagnostics_show_key)
            } else {
                stringResource(R.string.diagnostics_show_all, current.items.size)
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
}

@Composable
private fun ResultCard(report: DiagnosticsReport, stripTracking: Boolean) {
    val context = LocalContext.current
    val chosen = report.chosen
    Card {
        Column(
            modifier = Modifier.fillMaxWidth().padding(DiagnosticsMargin),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (chosen == null) {
                Text(
                    text = stringResource(R.string.diagnostics_hit_none),
                    style = MiuixTheme.textStyles.headline1,
                )
                val triggerMiss = report.items.count { it.verdict == RuleVerdict.TriggerMiss }
                val targetMissing = report.items.count { it.verdict == RuleVerdict.TargetMissing }
                val disabled = report.items.count { it.verdict == RuleVerdict.Disabled }
                Text(
                    text = stringResource(R.string.diagnostics_hit_none_summary, triggerMiss, targetMissing, disabled),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            } else {
                Text(
                    text = stringResource(R.string.diagnostics_hit, chosen.rule.name),
                    style = MiuixTheme.textStyles.headline1,
                    color = MiuixTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(
                        R.string.diagnostics_hit_target,
                        chosen.rule.target.packageName.ifBlank { "—" },
                        chosen.tier,
                    ),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                chosen.resolvedUrl?.let { url ->
                    Text(
                        text = stringResource(R.string.diagnostics_final_url, url),
                        style = MiuixTheme.textStyles.body2,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (stripTracking) {
                    val cleaned = chosen.resolvedUrl?.let { stripTrackingParams(it) }
                    if (cleaned != null && cleaned != chosen.resolvedUrl) {
                        Text(
                            text = stringResource(R.string.diagnostics_cleaned_url, cleaned),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
                if (chosen.hits > 0) {
                    Text(
                        text = stringResource(R.string.diagnostics_hits, chosen.hits),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            // 排查问题要贴给别人看，逐条截图太费劲
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(
                    text = stringResource(R.string.diagnostics_copy_report),
                    onClick = {
                        val copied = AppClipboard.copyVerified(context, buildReportText(context, report))
                        context.toast(
                            context.getString(
                                if (copied) R.string.diagnostics_copied else R.string.sms_code_copy_failed,
                            ),
                        )
                    },
                )
            }
        }
    }
}

private fun buildReportText(context: Context, report: DiagnosticsReport): String {
    val sb = StringBuilder()
    val chosen = report.chosen
    if (chosen == null) {
        sb.appendLine(context.getString(R.string.diagnostics_hit_none))
    } else {
        sb.appendLine(context.getString(R.string.diagnostics_hit, chosen.rule.name))
        sb.appendLine(
            context.getString(
                R.string.diagnostics_hit_target,
                chosen.rule.target.packageName.ifBlank { "—" },
                chosen.tier,
            ),
        )
        chosen.resolvedUrl?.let { sb.appendLine(context.getString(R.string.diagnostics_final_url, it)) }
    }
    report.items.forEach { item ->
        sb.append("- ").append(item.rule.name).append(": ")
            .append(context.getString(verdictRes(item.verdict))).appendLine()
    }
    return sb.toString().trim()
}

@Composable
private fun DiagnosisItemCard(item: RuleDiagnosis) {
    val matched = item.verdict == RuleVerdict.Matched
    Card {
        Row(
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
                        text = stringResource(R.string.diagnostics_pattern, pattern),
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
                            text = stringResource(R.string.diagnostics_params, readable),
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
                        text = stringResource(R.string.diagnostics_shadowed),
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
private fun verdictLabel(item: RuleDiagnosis): String = stringResource(verdictRes(item.verdict))

private fun verdictRes(verdict: RuleVerdict): Int = when (verdict) {
    RuleVerdict.Matched -> R.string.diagnostics_verdict_matched
    RuleVerdict.Disabled -> R.string.diagnostics_verdict_disabled
    RuleVerdict.TriggerMiss -> R.string.diagnostics_verdict_trigger_miss
    RuleVerdict.ExtractMiss -> R.string.diagnostics_verdict_extract_miss
    RuleVerdict.TargetMissing -> R.string.diagnostics_verdict_target_missing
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
private fun logFileName(): String {
    val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
    return "hypercopy-log-$stamp.txt"
}

private val DiagnosticsMargin = PaddingValues(horizontal = CardInnerPadding, vertical = 14.dp)
