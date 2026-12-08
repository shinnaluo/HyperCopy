package io.github.hypercopy.ui.pages.rules

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.RuleActionMode
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.directIntent
import io.github.hypercopy.data.rules.findRule
import io.github.hypercopy.data.rules.parseIntent
import io.github.hypercopy.data.rules.resolveInputUrl
import io.github.hypercopy.data.systemlink.SystemLinkApp
import io.github.hypercopy.data.systemlink.SystemLinkRepository
import io.github.hypercopy.ui.components.RulePageCategory
import io.github.hypercopy.ui.components.titleRes
import java.util.Locale
import kotlin.concurrent.thread

/**
 * 规则页的纯逻辑与后台动作。
 *
 * 原来这些都挤在 RulesPage.kt 里，页面文件一个 1400 行既放布局又放线程/数据转换，
 * 改一处要翻半屏。这里只放「与界面无关」的部分：系统链接开关、App 显示名、规则合并、测试执行。
 */

internal fun toggleSystemLinkDomain(
    context: android.content.Context,
    repository: SystemLinkRepository,
    userId: Int,
    app: SystemLinkApp,
    host: String,
    enabled: Boolean,
    onReloaded: (List<SystemLinkApp>) -> Unit,
) {
    thread(name = "HyperCopySystemLinkToggle") {
        if (!Regex("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z0-9_]+)+").matches(app.packageName)) {
            HyperLog.d("HyperCopy", "invalid system link package: ${app.packageName}")
            return@thread
        }
        runCatching { repository.setDomainEnabled(userId, app.packageName, host, enabled) }
            .onFailure { HyperLog.d("HyperCopy", "toggle system link failed", it) }
        val apps = runCatching { repository.readApps(userId) }
            .getOrElse { throwable ->
                HyperLog.d("HyperCopy", "reload system links failed", throwable)
                listOf(app)
            }
        (context as? android.app.Activity)?.runOnUiThread { onReloaded(apps) }
    }
}

internal fun toggleSystemLinkApp(
    context: android.content.Context,
    repository: SystemLinkRepository,
    userId: Int,
    app: SystemLinkApp,
    enabled: Boolean,
    onReloaded: (List<SystemLinkApp>) -> Unit,
) {
    thread(name = "HyperCopySystemLinkAppToggle") {
        runCatching { repository.setLinkHandlingAllowed(userId, app.packageName, enabled) }
            .onFailure { HyperLog.d("HyperCopy", "toggle app system link failed", it) }
        val apps = runCatching { repository.readApps(userId) }
            .getOrElse { throwable ->
                HyperLog.d("HyperCopy", "reload system links failed", throwable)
                listOf(app)
            }
        (context as? android.app.Activity)?.runOnUiThread { onReloaded(apps) }
    }
}

internal fun chineseOrdinal(index: Int): String = when (index) {
    1 -> "一"
    2 -> "二"
    3 -> "三"
    4 -> "四"
    5 -> "五"
    6 -> "六"
    7 -> "七"
    8 -> "八"
    9 -> "九"
    10 -> "十"
    else -> index.toString()
}

/** 「第一优先级」；英文环境下退回数字，避免出现中文数字。 */
@Composable
internal fun priorityTierLabel(tier: Int): String {
    val ordinal = if (Locale.getDefault().language.startsWith("zh")) chineseOrdinal(tier) else tier.toString()
    return stringResource(R.string.rule_priority_tier, ordinal)
}

/** 同一层里指向同一个 App 的多条规则（不同正则），界面上合并成一条显示。 */
internal data class RuleAppCell(
    val packageName: String,
    val label: String,
    val rules: List<RuleConfig>,
    val tier: Int,
)

internal fun buildAppCells(
    rules: List<RuleConfig>,
    tiers: List<Int>,
    label: (RuleConfig) -> String,
): List<RuleAppCell> {
    val cells = LinkedHashMap<String, RuleAppCell>()
    rules.forEachIndexed { index, rule ->
        val tier = tiers[index]
        val key = "$tier|${rule.target.packageName.ifBlank { rule.id }}"
        val existing = cells[key]
        cells[key] = if (existing == null) {
            RuleAppCell(rule.target.packageName, label(rule), listOf(rule), tier)
        } else {
            existing.copy(rules = existing.rules + rule)
        }
    }
    return cells.values.toList()
}

/** App 显示名：装了就用系统标签，没装退回规则名里的别名（「百度网盘（云取）」→「云取」）。 */
internal fun appLabel(context: android.content.Context, rule: RuleConfig): String {
    val packageName = rule.target.packageName
    if (packageName.isBlank()) return rule.name
    val packageManager = context.packageManager
    val info = runCatching { packageManager.getApplicationInfo(packageName, 0) }.getOrNull()
    if (info != null) {
        val label = runCatching { packageManager.getApplicationLabel(info).toString() }.getOrNull()
        if (!label.isNullOrBlank()) return label
    }
    val alias = rule.name.substringAfter("（", "").substringBefore("）", "")
    if (alias.isNotBlank()) return alias
    return rule.name.substringBefore("（")
}

internal fun executeRuleTest(
    context: android.content.Context,
    input: String,
    rules: List<RuleConfig>,
    category: RulePageCategory,
    onStartWebViewResolve: (String, RuleConfig) -> Unit,
    onStartRedirectParse: (String, RuleConfig) -> Unit,
    onStartActivity: (Intent) -> Unit,
): String {
    val value = input.trim()
    val categoryTitle = context.getString(category.titleRes())
    if (value.isBlank()) return context.getString(R.string.rule_result_input_required, categoryTitle)
    val rule = findRule(value, rules, context.packageManager) ?: return context.getString(R.string.rule_result_no_match, categoryTitle)
    return when (rule.actionMode) {
        RuleActionMode.ParseAndOpen -> {
            // 规则已经命中，这里只补参数；取不到捕获组就和运行时一样算「命中但没参数」
            val intent = rule.parseIntent(value, requireMatch = false)
                ?: return context.getString(R.string.rule_result_match_no_param, rule.name)
            runCatching { onStartActivity(intent) }
                .fold(
                    onSuccess = { context.getString(R.string.rule_result_match_parse_open, rule.name, intent.data) },
                    onFailure = { context.getString(R.string.rule_result_launch_failed, it.message) },
                )
        }

        RuleActionMode.DirectOpen -> {
            val intent = rule.directIntent(value, context.packageManager)
            runCatching { onStartActivity(intent) }
                .fold(
                    onSuccess = { context.getString(R.string.rule_result_match_direct_open, rule.name, intent.data) },
                    onFailure = { context.getString(R.string.rule_result_launch_failed, it.message) },
                )
        }

        RuleActionMode.WebViewResolveAndOpen -> {
            val resolveUrl = rule.resolveInputUrl(value)
            if (rule.parseAfterRedirect) {
                onStartRedirectParse(resolveUrl, rule)
                return context.getString(R.string.rule_result_match_redirect_parse, rule.name)
            }
            onStartWebViewResolve(resolveUrl, rule)
            context.getString(R.string.rule_result_match_webview, rule.name)
        }
    }
}