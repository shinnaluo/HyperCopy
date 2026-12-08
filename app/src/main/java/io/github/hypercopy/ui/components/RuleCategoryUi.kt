package io.github.hypercopy.ui.components

import androidx.annotation.StringRes
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.RuleActionMode
import io.github.hypercopy.data.rules.RuleCategory

/**
 * 规则页一级分类。
 * - System：系统链接接管
 * - Detail：「详情」—— 链接、文本、地址、快递四类规则合并展示，内部再按平台大类分组
 * - Link / Text：仅云端规则页使用，本地页不再单独成 Tab
 */
internal enum class RulePageCategory {
    System,
    Detail,
    Link,
    Text,
}

@StringRes
internal fun rulePageTabTitle(category: RulePageCategory): Int = when (category) {
    RulePageCategory.System -> R.string.category_system
    RulePageCategory.Detail -> R.string.category_detail
    RulePageCategory.Link -> R.string.category_link
    RulePageCategory.Text -> R.string.category_text
}

/** 本地规则页：默认落在「详情」，系统链接接管放第二。 */
internal val localRuleCategoryTabTitles: List<Int> = listOf(
    R.string.category_detail,
    R.string.category_system,
)

internal val cloudRuleCategoryTabTitles: List<Int> = listOf(
    R.string.category_link,
    R.string.category_text,
)

internal fun RulePageCategory.tabIndex(): Int = when (this) {
    RulePageCategory.Detail -> 0
    RulePageCategory.System -> 1
    RulePageCategory.Link -> 1
    RulePageCategory.Text -> 1
}

internal fun localRulePageCategoryFromTab(index: Int): RulePageCategory = when (index) {
    1 -> RulePageCategory.System
    else -> RulePageCategory.Detail
}

internal fun cloudRulePageCategoryFromTab(index: Int): RulePageCategory = when (index) {
    1 -> RulePageCategory.Text
    else -> RulePageCategory.Link
}

internal fun RulePageCategory.cloudTabIndex(): Int = when (this) {
    RulePageCategory.Text -> 1
    else -> 0
}

internal fun RulePageCategory.ruleCategories(): Set<RuleCategory> = when (this) {
    RulePageCategory.System -> emptySet()
    RulePageCategory.Detail -> setOf(RuleCategory.Link, RuleCategory.Text, RuleCategory.Address, RuleCategory.Express)
    RulePageCategory.Link -> setOf(RuleCategory.Link)
    RulePageCategory.Text -> setOf(RuleCategory.Text, RuleCategory.Address, RuleCategory.Express)
}

@StringRes
internal fun RulePageCategory.titleRes(): Int = when (this) {
    RulePageCategory.System -> R.string.category_system
    RulePageCategory.Detail -> R.string.category_detail
    RulePageCategory.Link -> R.string.category_link
    RulePageCategory.Text -> R.string.category_text
}

internal fun RulePageCategory.folderName(): String = when (this) {
    RulePageCategory.System -> "system"
    RulePageCategory.Detail -> "detail"
    RulePageCategory.Link -> "link"
    RulePageCategory.Text -> "text"
}

@StringRes
internal fun RulePageCategory.testHintRes(): Int = when (this) {
    RulePageCategory.System -> R.string.rule_test_link_hint
    RulePageCategory.Detail -> R.string.rule_test_link_hint
    RulePageCategory.Link -> R.string.rule_test_link_hint
    RulePageCategory.Text -> R.string.rule_test_text_hint
}

@StringRes
internal fun RulePageCategory.emptyDescriptionRes(): Int = when (this) {
    RulePageCategory.System -> R.string.rule_system_empty_description
    RulePageCategory.Detail -> R.string.rule_empty_link_description
    RulePageCategory.Link -> R.string.rule_empty_link_description
    RulePageCategory.Text -> R.string.rule_empty_text_description
}

@StringRes
internal fun RuleCategory.titleRes(): Int = when (this) {
    RuleCategory.Link -> R.string.category_link
    RuleCategory.Text -> R.string.category_text
    RuleCategory.Address -> R.string.category_address
    RuleCategory.Express -> R.string.category_express
}

@StringRes
internal fun RuleActionMode.labelRes(): Int = when (this) {
    RuleActionMode.ParseAndOpen -> R.string.rule_action_parse_and_open
    RuleActionMode.DirectOpen -> R.string.rule_action_direct_open_app
    RuleActionMode.WebViewResolveAndOpen -> R.string.rule_action_webview_open
}

@StringRes
internal fun ruleActionLabelRes(rule: io.github.hypercopy.data.rules.RuleConfig): Int {
    if (rule.category != RuleCategory.Link) {
        return if (rule.target.template.isBlank()) R.string.rule_action_direct_open_app else R.string.rule_action_open_url
    }
    return rule.actionMode.labelRes()
}