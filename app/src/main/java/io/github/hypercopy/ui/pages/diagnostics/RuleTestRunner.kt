package io.github.hypercopy.ui.pages.diagnostics

import android.content.Context
import android.content.Intent
import io.github.hypercopy.data.rules.directIntent
import io.github.hypercopy.data.rules.findRule
import io.github.hypercopy.data.rules.parseIntent
import io.github.hypercopy.data.rules.resolveInputUrl
import io.github.hypercopy.data.rules.RuleActionMode
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.R
import io.github.hypercopy.ui.components.RulePageCategory
import io.github.hypercopy.ui.components.titleRes

/**
 * 规则测试的执行体。
 *
 * 以前它躺在规则页的 helpers 里，可唯一的调用方就是诊断页的测试卡——
 * 规则页自己并不提供测试入口了，函数却还挂在规则页名下，属于错位。
 */
internal fun executeRuleTest(
    context: Context,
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
    val rule = findRule(value, rules, context.packageManager)
        ?: return context.getString(R.string.rule_result_no_match, categoryTitle)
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
