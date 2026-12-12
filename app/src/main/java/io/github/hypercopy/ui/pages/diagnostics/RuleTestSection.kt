package io.github.hypercopy.ui.pages.diagnostics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hypercopy.clipboard.privileged.ActivityLaunchStrategy
import io.github.hypercopy.data.rules.directIntent
import io.github.hypercopy.data.rules.findRule
import io.github.hypercopy.data.rules.RuleActionMode
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.systemlink.SystemLinkRepository
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.ui.components.ruleCategories
import io.github.hypercopy.ui.components.RulePageCategory
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.toast
import kotlin.concurrent.thread
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 通用测试：一段内容，一次给出链接、文本、系统链接三档结论。
 *
 * 以前这里是「详情 / 文本 / 系统」三枚胶囊，同一句话要切三次、点三次测试才知道三档各自怎么判；
 * 现在一次输入就把三档都算完，哪一档判不了再单独说。
 * 三档判定都只读规则、不起 Activity，「交给系统打开」还是要用户自己点一下。
 */
@Composable
internal fun RuleTestSection(
    userId: Int = 0,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repository = remember { RuleRepository(context.applicationContext) }
    val systemLinkRepository = remember { SystemLinkRepository(context.applicationContext) }

    var input by remember { mutableStateOf("") }
    // 三行结论：链接 / 文本 / 系统链接，一开始都空着，点过测试才有内容
    var linkResult by remember { mutableStateOf("") }
    var textResult by remember { mutableStateOf("") }
    var systemResult by remember { mutableStateOf("") }

    fun judge(category: RulePageCategory, value: String): String {
        // 规则库里的正则、包名都是用户手填的：任何一条判崩了都只该让这一栏显示失败，
        // 而不是把整个诊断页带走
        return runCatching {
            val rules = repository.readRules().filter { it.category in category.ruleCategories() }
            if (rules.isEmpty()) return context.getString(R.string.rule_test_no_rules)
            val rule = findRule(value, rules, context.packageManager)
                ?: return context.getString(R.string.rule_test_no_hit)
            val hit = context.getString(R.string.rule_test_hit, rule.name)
            // 命中不等于跳得动：目标 App 可能只认剪贴板、不注册这类链接的入口。
            // 这里顺手把「受理不受理」一起判出来，用户不用去看日志就知道卡在哪一环。
            if (rule.actionMode != RuleActionMode.DirectOpen) return hit
            val intent = rule.directIntent(value, context.packageManager)
            if (ActivityLaunchStrategy.canHandle(context, intent)) return hit
            return context.getString(R.string.rule_test_target_reject, hit)
        }.getOrElse {
            HyperLog.e("HyperCopy", "rule test failed", it)
            context.getString(R.string.rule_test_failed, it.message ?: it.javaClass.simpleName)
        }
    }

    fun runTest() {
        val value = input.trim()
        val emptyHint = context.getString(R.string.rule_test_input_required)
        if (value.isEmpty()) {
            linkResult = emptyHint
            textResult = emptyHint
            systemResult = emptyHint
            return
        }
        linkResult = judge(RulePageCategory.Detail, value)
        textResult = judge(RulePageCategory.Text, value)
        systemResult = context.getString(R.string.rule_test_system_ready, userId)
    }

    fun openWithSystem() {
        val value = input.trim()
        if (value.isEmpty()) {
            systemResult = context.getString(R.string.rule_test_input_required)
            return
        }
        thread(name = "HyperCopySystemLinkTest") {
            val success = runCatching { systemLinkRepository.openLink(userId, value) }
                .onFailure { HyperLog.e("HyperCopy", "system link test failed", it) }
                .getOrDefault(false)
            (context as? android.app.Activity)?.runOnUiThread {
                systemResult = context.getString(
                    if (success) R.string.rule_system_test_started else R.string.rule_result_launch_failed,
                    if (success) userId.toString() else "no url found",
                )
            }
        }
    }

    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(CardInnerPadding),
            verticalArrangement = Arrangement.spacedBy(SpacingSm),
        ) {
            TextField(
                value = input,
                onValueChange = { input = it },
                label = stringResource(R.string.rule_test_hint),
                modifier = Modifier.fillMaxWidth(),
                singleLine = false,
                maxLines = 3,
            )
            ResultLine(stringResource(R.string.rule_test_group_link), linkResult)
            ResultLine(stringResource(R.string.rule_test_group_text), textResult)
            ResultLine(
                label = stringResource(R.string.rule_test_group_system),
                value = systemResult,
                action = {
                    TextButton(
                        text = stringResource(R.string.rule_test_system_action),
                        onClick = { openWithSystem() },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                },
            )
            TextButton(
                text = stringResource(R.string.action_run_test),
                onClick = { runTest() },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}

@Composable
private fun ResultLine(
    label: String,
    value: String,
    action: (@Composable () -> Unit)? = null,
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Text(
            text = value.ifBlank { "—" },
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).padding(start = SpacingSm),
        )
        action?.invoke()
    }
}
