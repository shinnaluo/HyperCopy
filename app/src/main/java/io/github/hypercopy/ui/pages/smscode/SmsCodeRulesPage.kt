package io.github.hypercopy.ui.pages.smscode

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.CodeShape
import io.github.hypercopy.data.rules.SmsCodeRule
import io.github.hypercopy.ui.components.GroupHeader
import io.github.hypercopy.ui.components.SettingsRow
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.ListRowVerticalPadding
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.pageContentPadding
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 验证码规则库。
 *
 * 规则按优先级从高到低依次匹配，第一条出码的规则就是这条短信的「认定者」，
 * 记录里会写上它的名字。内置规则只读，只能开关——真正的口径调整靠自定义规则（下一版给编辑入口）。
 */
@Composable
fun SmsCodeRulesPage(
    rules: List<SmsCodeRule>,
    onToggle: (SmsCodeRule, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    topContentPadding: Dp = PagePadding,
    bottomContentPadding: Dp = PageBottomInset,
) {
    val specific = rules.filter { it.priority >= PRIORITY_GENERAL }
    val general = rules.filter { it.priority < PRIORITY_GENERAL }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = pageContentPadding(top = topContentPadding, bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(SpacingMd),
    ) {
        item {
            Card {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = CardInnerPadding, vertical = ListRowVerticalPadding),
                ) {
                    Text(
                        text = stringResource(R.string.sms_rules_intro),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Text(
                        text = stringResource(R.string.sms_rules_priority_hint),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(top = SpacingSm),
                    )
                }
            }
        }
        if (specific.isNotEmpty()) {
            item { GroupHeader(topPadding = 0.dp, text = stringResource(R.string.sms_rules_section_specific)) }
            item { RuleCard(specific, onToggle) }
        }
        if (general.isNotEmpty()) {
            item { GroupHeader(topPadding = 0.dp, text = stringResource(R.string.sms_rules_section_general)) }
            item { RuleCard(general, onToggle) }
        }
    }
}

/** 专项规则的优先级门槛：低于它的都算「通用兜底」，列表里分两段摆。 */
private const val PRIORITY_GENERAL = 30

@Composable
private fun RuleCard(rules: List<SmsCodeRule>, onToggle: (SmsCodeRule, Boolean) -> Unit) {
    Card {
        rules.forEach { rule ->
            SettingsRow(
                title = rule.name.ifBlank { rule.id },
                summary = ruleSummary(rule),
                trailing = {
                    Switch(checked = rule.enabled, onCheckedChange = { onToggle(rule, it) })
                },
            )
        }
    }
}

/** 「数字 6 位 · 优先级 70」这种一眼能比的说明；示例单独一行，超长省略。 */
@Composable
private fun ruleSummary(rule: SmsCodeRule): String {
    val shapes = rule.shapes.map { stringResource(it.labelRes) }.joinToString("/")
    val range = if (rule.minLength == rule.maxLength) {
        stringResource(R.string.sms_rule_len_exact, rule.maxLength)
    } else {
        stringResource(R.string.sms_rule_len_range, rule.minLength, rule.maxLength)
    }
    val base = stringResource(R.string.sms_rule_summary, shapes, range, rule.priority)
    val snippet = smsRuleExampleSnippet(rule.example)
    return if (snippet.isEmpty()) base else "$base\n$snippet"
}

private val CodeShape.labelRes: Int
    get() = when (this) {
        CodeShape.Digits -> R.string.sms_rule_shape_digits
        CodeShape.Letters -> R.string.sms_rule_shape_letters
        CodeShape.Alnum -> R.string.sms_rule_shape_alnum
    }

/** 示例最多显示这么多字，超了打省略号。 */
internal const val SMS_RULE_EXAMPLE_MAX_CHARS = 48

/**
 * 把示例压成一行有上限的摘要。
 *
 * [SettingsRow] 的 summary 只是普通 `Text`，没有行数上限：示例里带换行或者特别长时，
 * 一条规则会撑成四五行的卡片，把整张列表的节奏打散。所以先把空白压成单个空格，
 * 再按字数截断——注释里写的「超长省略」以前只存在于一个没人调用的 composable 里。
 */
internal fun smsRuleExampleSnippet(
    example: String,
    maxChars: Int = SMS_RULE_EXAMPLE_MAX_CHARS,
): String {
    val flat = example.replace(Regex("\\s+"), " ").trim()
    if (flat.isEmpty() || maxChars <= 0) return ""
    if (flat.length <= maxChars) return flat
    return flat.take(maxChars).trimEnd() + "…"
}
