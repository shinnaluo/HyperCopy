package io.github.hypercopy.ui.components

import androidx.annotation.StringRes
import io.github.hypercopy.data.rules.RuleActionMode
import io.github.hypercopy.data.rules.RuleCategory
import io.github.hypercopy.R

/**
 * 规则页一级分类。
 * - System：系统链接接管
 * - Detail：「详情」—— 链接、文本、地址、快递四类规则合并展示，内部再按平台大类分组
 * - Link / Text / Sms：仅云端规则页使用，本地页不再单独成 Tab
 *   Sms 是短信验证码的关键词包，不是 RuleConfig，只走云端下发
 */
internal enum class RulePageCategory {
    System,
    Detail,
    Link,
    Text,
    Sms,
}


internal fun RulePageCategory.ruleCategories(): Set<RuleCategory> = when (this) {
    RulePageCategory.System -> emptySet()
    RulePageCategory.Detail -> setOf(RuleCategory.Link, RuleCategory.Text, RuleCategory.Address, RuleCategory.Express)
    RulePageCategory.Link -> setOf(RuleCategory.Link)
    RulePageCategory.Text -> setOf(RuleCategory.Text, RuleCategory.Address, RuleCategory.Express)
    RulePageCategory.Sms -> emptySet()
}

@StringRes
internal fun RulePageCategory.titleRes(): Int = when (this) {
    RulePageCategory.System -> R.string.category_system
    RulePageCategory.Detail -> R.string.category_detail
    RulePageCategory.Link -> R.string.category_link
    RulePageCategory.Text -> R.string.category_text
    RulePageCategory.Sms -> R.string.category_sms
}

internal fun RulePageCategory.folderName(): String = when (this) {
    RulePageCategory.System -> "system"
    RulePageCategory.Detail -> "detail"
    RulePageCategory.Link -> "link"
    RulePageCategory.Text -> "text"
    RulePageCategory.Sms -> "sms"
}

@StringRes
internal fun RulePageCategory.testHintRes(): Int = when (this) {
    RulePageCategory.System -> R.string.rule_test_link_hint
    RulePageCategory.Detail -> R.string.rule_test_link_hint
    RulePageCategory.Link -> R.string.rule_test_link_hint
    RulePageCategory.Text -> R.string.rule_test_text_hint
    RulePageCategory.Sms -> R.string.rule_test_text_hint
}

@StringRes
internal fun RulePageCategory.emptyDescriptionRes(): Int = when (this) {
    RulePageCategory.System -> R.string.rule_system_empty_description
    RulePageCategory.Detail -> R.string.rule_empty_link_description
    RulePageCategory.Link -> R.string.rule_empty_link_description
    RulePageCategory.Text -> R.string.rule_empty_text_description
    RulePageCategory.Sms -> R.string.cloud_sms_empty_description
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
