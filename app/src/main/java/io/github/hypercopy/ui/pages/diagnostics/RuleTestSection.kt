package io.github.hypercopy.ui.pages.diagnostics

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import io.github.hypercopy.R
import io.github.hypercopy.clipboard.handling.OneRedirectResolver
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.RuleTarget
import io.github.hypercopy.data.rules.RuleTargetType
import io.github.hypercopy.data.rules.parseIntent
import io.github.hypercopy.data.rules.toIntent
import io.github.hypercopy.data.systemlink.SystemLinkRepository
import io.github.hypercopy.ui.components.CategoryChip
import io.github.hypercopy.ui.components.HiddenWebViewResolver
import io.github.hypercopy.ui.components.RulePageCategory
import io.github.hypercopy.ui.components.ruleCategories
import io.github.hypercopy.ui.components.testHintRes
import io.github.hypercopy.ui.components.titleRes
import io.github.hypercopy.ui.pages.rules.executeRuleTest
import kotlin.concurrent.thread
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 通用测试：贴一段内容，看它会不会被某条规则接走、走到哪一步。
 *
 * 这块以前是规则页顶上的一张折叠卡，和诊断页的「输入链接看哪条命中」是同一件事的两套界面。
 * 现在只有这一处：规则页不再放测试，诊断页里「测试」分区就是它。
 */
@Composable
internal fun RuleTestSection(
    userId: Int = 0,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repository = remember { RuleRepository(context.applicationContext) }
    val systemLinkRepository = remember { SystemLinkRepository(context.applicationContext) }

    // 只有这三档值得测：详情（链接类全部）、文本、系统链接。Link 是云端页专用的小分类
    val categories = remember {
        listOf(RulePageCategory.Detail, RulePageCategory.Text, RulePageCategory.System)
    }
    var category by remember { mutableStateOf(RulePageCategory.Detail) }
    var input by remember { mutableStateOf("") }
    val waiting = stringResource(R.string.rule_result_waiting)
    var result by remember(waiting) { mutableStateOf(waiting) }
    var resolvingUrl by remember { mutableStateOf<String?>(null) }
    var resolvingRule by remember { mutableStateOf<RuleConfig?>(null) }

    fun runTest() {
        if (category == RulePageCategory.System) {
            val inputUrl = input.trim()
            if (inputUrl.isEmpty()) {
                result = context.getString(R.string.rule_result_input_required, context.getString(category.titleRes()))
                return
            }
            thread(name = "HyperCopySystemLinkTest") {
                val success = systemLinkRepository.openLink(userId, inputUrl)
                (context as? android.app.Activity)?.runOnUiThread {
                    result = context.getString(
                        if (success) R.string.rule_system_test_started else R.string.rule_result_launch_failed,
                        if (success) userId.toString() else "no url found",
                    )
                }
            }
            return
        }
        val rules = repository.readRules().filter { it.category in category.ruleCategories() }
        result = executeRuleTest(
            context = context,
            input = input,
            rules = rules,
            category = category,
            onStartWebViewResolve = { url, rule ->
                resolvingUrl = url
                resolvingRule = rule
            },
            onStartRedirectParse = { url, rule ->
                result = context.getString(R.string.rule_result_match_redirect_parse, rule.name)
                thread(name = "HyperCopyRedirectTest") {
                    val redirectedUrl = OneRedirectResolver.resolve(url)
                    val intent = rule.parseIntent(
                        redirectedUrl,
                        requireMatch = false,
                        extraParameters = mapOf("input" to input.trim(), "redirectUrl" to redirectedUrl),
                    )
                    (context as? android.app.Activity)?.runOnUiThread {
                        result = if (intent == null) {
                            context.getString(R.string.rule_result_redirect_parse_no_param, redirectedUrl)
                        } else {
                            runCatching { context.startActivity(intent) }.fold(
                                onSuccess = { context.getString(R.string.rule_result_match_parse_open, rule.name, intent.data) },
                                onFailure = { context.getString(R.string.rule_result_launch_failed, it.message) },
                            )
                        }
                    }
                }
            },
            onStartActivity = { context.startActivity(it) },
        )
    }

    Box(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                categories.forEach { item ->
                    CategoryChip(
                        text = stringResource(item.titleRes()),
                        selected = category == item,
                        onClick = { category = item },
                    )
                }
            }
            Card {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextField(
                        value = input,
                        onValueChange = { input = it },
                        label = stringResource(category.testHintRes()),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = false,
                        maxLines = 3,
                    )
                    Text(
                        text = result,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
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

        resolvingUrl?.let { url ->
            HiddenWebViewResolver(
                url = url,
                onResolved = { resolvedUrl ->
                    resolvingUrl = null
                    val rule = resolvingRule
                    resolvingRule = null
                    val intent = RuleTarget(
                        type = if (resolvedUrl.startsWith("intent://", true)) RuleTargetType.Intent else RuleTargetType.Url,
                        template = resolvedUrl,
                        packageName = if (resolvedUrl.startsWith("intent://", true)) "" else rule?.target?.packageName.orEmpty(),
                    ).toIntent(emptyMap())
                    result = context.getString(R.string.rule_result_webview_resolved, resolvedUrl)
                    runCatching { context.startActivity(intent) }
                        .onFailure { result = context.getString(R.string.rule_result_launch_failed, it.message) }
                },
                onTimeout = {
                    val rule = resolvingRule
                    resolvingUrl = null
                    resolvingRule = null
                    if (rule == null) {
                        result = context.getString(R.string.rule_result_webview_no_jump)
                    } else {
                        val intent = RuleTarget(
                            type = RuleTargetType.Url,
                            template = url,
                            packageName = rule.target.packageName,
                        ).toIntent(emptyMap())
                        result = context.getString(R.string.rule_result_webview_fallback, intent.data)
                        runCatching { context.startActivity(intent) }
                            .onFailure { result = context.getString(R.string.rule_result_launch_failed, it.message) }
                    }
                },
                onPageLoaded = {
                    result = context.getString(R.string.rule_toast_page_loaded)
                },
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            )
        }
    }
}
