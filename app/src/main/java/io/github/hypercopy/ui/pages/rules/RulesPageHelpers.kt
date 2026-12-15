package io.github.hypercopy.ui.pages.rules

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.data.rules.DefaultRuleGroups
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.RuleTransfer
import io.github.hypercopy.data.systemlink.SystemLinkApp
import io.github.hypercopy.data.systemlink.SystemLinkRepository
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import java.util.Locale
import kotlin.concurrent.thread

/**
 * 规则页的纯逻辑与后台动作。
 *
 * 原来这些都挤在 RulesPage.kt 里，页面文件一个 1400 行既放布局又放线程/数据转换，
 * 改一处要翻半屏。这里只放「与界面无关」的部分：系统链接开关、App 显示名、规则合并、测试执行。
 */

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

/** 同一个 App 的多条规则（不同正则、甚至分在不同优先级层），界面上合并成一条显示。 */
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
        // 只按 App 合并：以前 key 里还带层号，同一个 App 的正则落在两层（如淘宝、闲鱼）
        // 就会被拆成两行单条，既看不到「几条规则」也展不开，层级信息交给 tier 取最小层保留
        val key = rule.target.packageName.ifBlank { rule.id }
        val existing = cells[key]
        cells[key] = if (existing == null) {
            RuleAppCell(rule.target.packageName, label(rule), listOf(rule), tier)
        } else {
            existing.copy(rules = existing.rules + rule, tier = minOf(existing.tier, tier))
        }
    }
    // 层号是靠合并后的最小层算的，排一下序才能和「第 N 优先级」小标题对得上
    return cells.values.sortedBy { it.tier }
}

/** App 显示名：装了就用系统标签，没装先查内置包名表，最后才退回规则名里的别名（「百度网盘（云取）」→「云取」）。 */
internal fun appLabel(context: android.content.Context, rule: RuleConfig): String {
    val packageName = rule.target.packageName
    if (packageName.isBlank()) return rule.name
    val packageManager = context.packageManager
    val info = runCatching { packageManager.getApplicationInfo(packageName, 0) }.getOrNull()
    if (info != null) {
        val label = runCatching { packageManager.getApplicationLabel(info).toString() }.getOrNull()
        if (!label.isNullOrBlank()) return label
    }
    DefaultRuleGroups.displayNameForPackage(packageName)?.let { return it }
    val alias = rule.name.substringAfter("（", "").substringBefore("）", "")
    if (alias.isNotBlank()) return alias
    return rule.name.substringBefore("（")
}
/**
 * 把选中的规则当文本发出去。
 *
 * 走 ACTION_SEND 的纯文本而不是文件：微信、笔记、聊天窗口都能直接接住，
 * 对方把这串 JSON 粘回「导入」框就完成一次增量合并，比传文件少两步。
 */
internal fun shareRules(context: android.content.Context, rules: List<RuleConfig>) {
    if (rules.isEmpty()) return
    val text = RuleTransfer.exportBundle(rules)
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_SUBJECT, context.getString(R.string.rule_share_subject, rules.size))
        putExtra(android.content.Intent.EXTRA_TEXT, text)
    }
    runCatching {
        context.startActivity(
            android.content.Intent.createChooser(send, context.getString(R.string.rule_share_chooser)),
        )
    }
}
