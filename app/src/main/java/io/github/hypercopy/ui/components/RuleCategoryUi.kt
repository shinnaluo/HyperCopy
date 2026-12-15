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

/**
 * 内置分类大类的显示名。
 *
 * `RuleCategoryDef.name` 是写死在数据层的中文常量（老配置里也存过中文），
 * 直接上屏会让英文界面露出「网盘类」。这里按下发 id 换成本地化文案，
 * 认不出的 id（以后新加的、或用户导入的旧配置）再退回原来存的名字。
 */
internal fun categoryDisplayName(context: android.content.Context, category: io.github.hypercopy.data.rules.RuleCategoryDef): String {
    return when (category.id) {
        "netdisk" -> context.getString(R.string.rule_category_netdisk)
        "media" -> context.getString(R.string.rule_category_media)
        "shopping" -> context.getString(R.string.rule_category_shopping)
        "social" -> context.getString(R.string.rule_category_social)
        "tool" -> context.getString(R.string.rule_category_tool)
        "other" -> context.getString(R.string.rule_category_other)
        else -> category.name
    }
}
