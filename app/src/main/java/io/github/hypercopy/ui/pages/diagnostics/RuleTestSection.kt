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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.clipboard.privileged.ActivityLaunchStrategy
import io.github.hypercopy.data.rules.directIntent
import io.github.hypercopy.data.rules.resolveRuleCandidates
import io.github.hypercopy.data.rules.RuleActionMode
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.SmsCodeRuleEngine
import io.github.hypercopy.data.rules.SmsCodeRuleRepository
import io.github.hypercopy.clipboard.handling.SystemLinkHandler
import io.github.hypercopy.data.systemlink.SystemLinkRepository
import io.github.hypercopy.ErrorSummary
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.sms.SmsCodeExtractor
import io.github.hypercopy.ui.components.ruleCategories
import io.github.hypercopy.ui.components.RulePageCategory
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.SpacingSm
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 通用测试：一段内容，一次给出链接、文本、系统链接、验证码四档结论。
 *
 * 以前这里是「详情 / 文本 / 系统」三枚胶囊，同一句话要切三次、点三次测试才知道三档各自怎么判；
 * 现在一次输入就把四档都算完，哪一档判不了再单独说。
 * 四档判定都只读规则、不起 Activity，「交给系统打开」还是要用户自己点一下。
 * 验证码原来是页面底部另一个入口、还要再开一个弹窗贴一次同样的文本，同样一段内容贴两次没人愿意干。
 */
/** 测试区写日志用的标签。 */
private const val TestLogTag = "RuleTest"

@Composable
internal fun RuleTestSection(
    userId: Int = 0,
    smsKeywords: String = "",
    smsPattern: String = "",
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { RuleRepository(context.applicationContext) }
    val systemLinkRepository = remember { SystemLinkRepository(context.applicationContext) }

    var input by remember { mutableStateOf("") }
    // 四行结论：链接 / 文本 / 系统链接 / 验证码，一开始都空着，点过测试才有内容
    var linkResult by remember { mutableStateOf("") }
    var textResult by remember { mutableStateOf("") }
    var systemResult by remember { mutableStateOf("") }
    var smsResult by remember { mutableStateOf("") }

    fun judge(category: RulePageCategory, value: String): String {
        // 规则库里的正则、包名都是用户手填的：任何一条判崩了都只该让这一栏显示失败，
        // 而不是把整个诊断页带走
        return runCatching {
            val rules = repository.readRules().filter { it.category in category.ruleCategories() }
            if (rules.isEmpty()) return context.getString(R.string.rule_test_no_rules)
            // 必须走运行时那条选规则的路，不能另写一个「第一条命中」的简化版：
            // 真实链路里通用浏览器要让位给专属 App（淘宝短链只给淘宝），解析型规则提取不到
            // 捕获组时算没命中、继续往下退让。用简化版会给出一个实际不会执行的结论。
            val rule = resolveRuleCandidates(
                text = value,
                rules = rules,
                packageManager = context.packageManager,
                limit = 1,
                isGenericBrowser = { packageName -> SystemLinkHandler.isGenericWebPackage(context, packageName) },
            ).firstOrNull()?.rule ?: return context.getString(R.string.rule_test_no_hit)
            val hit = context.getString(R.string.rule_test_hit, rule.name)
            // 命中不等于跳得动：目标 App 可能只认剪贴板、不注册这类链接的入口。
            // 这里顺手把「受理不受理」一起判出来，用户不用去看日志就知道卡在哪一环。
            if (rule.actionMode != RuleActionMode.DirectOpen) return hit
            val intent = rule.directIntent(value, context.packageManager)
            if (ActivityLaunchStrategy.canHandle(context, intent)) return hit
            return context.getString(R.string.rule_test_target_reject, hit)
        }.getOrElse {
            HyperLog.e(HyperLog.TAG, "rule test failed", it)
            context.getString(R.string.rule_test_failed, it.message ?: it.javaClass.simpleName)
        }
    }

    fun judgeSms(value: String): String {
        return runCatching {
            // 和派发侧同一个顺序（SmsCodeDispatcher.handle）：先走验证码规则库，认不出再退回
            // 关键词 + 自定义正则。只调 SmsCodeExtractor 的时候，规则库认得出、关键词认不出的
            // 短信（「【铁路12306】您正在登录，口令 726451」）在这里被判成「没有识别到验证码」，
            // 用户照着这条结论去补关键词，其实运行时早就把码复制走了。
            val byRules = runCatching {
                SmsCodeRuleEngine.match(value, SmsCodeRuleRepository(context).rules())
            }.getOrNull()
            if (byRules != null) {
                return context.getString(R.string.sms_code_test_hit_by_rule, byRules.code, byRules.rule.name)
            }
            val code = SmsCodeExtractor.test(value, smsKeywords, smsPattern)
            if (code != null) {
                context.getString(R.string.sms_code_test_hit, code)
            } else {
                context.getString(R.string.sms_code_test_miss)
            }
        }.getOrElse {
            HyperLog.e(HyperLog.TAG, "sms code test failed", it)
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
            smsResult = emptyHint
            return
        }
        // 四档判定要读整库规则（磁盘 + JSON 解析）、再为「链接」「文本」各编译一遍正则，
        // 还要问一次 PackageManager。以前这四件事全在点击回调里跑在主线程上，
        // 规则一多就是点一下卡一下——同一张卡片的「交给系统打开」早就挪到 IO 了，这里漏了。
        scope.launch {
            val results = withContext(Dispatchers.IO) {
                listOf(
                    judge(RulePageCategory.Detail, value),
                    judge(RulePageCategory.Text, value),
                    if (userId >= 0) {
                        context.getString(R.string.rule_test_system_ready, userId)
                    } else {
                        context.getString(R.string.rule_test_system_ready_current)
                    },
                    judgeSms(value),
                )
            }
            linkResult = results[0]
            textResult = results[1]
            systemResult = results[2]
            smsResult = results[3]
        }
    }

    fun openWithSystem() {
        val value = input.trim()
        if (value.isEmpty()) {
            systemResult = context.getString(R.string.rule_test_input_required)
            return
        }
        // 起 Activity 要等系统回执，放 IO；以前用裸 thread + runOnUiThread，异常没人接
        scope.launch {
            // 失败原因照实返回：以前不管为什么失败都写死一句 no url found，
            // 真正卡住的点（am 的退出码、被哪一步拦下）全被这句话盖掉了
            val failure = withContext(Dispatchers.IO) {
                runCatching { systemLinkRepository.openLinkWithReason(userId, value) }
                    .onFailure { HyperLog.e(TestLogTag, "system link test failed", it) }
                    .getOrElse { ErrorSummary.brief(it) }
            }
            systemResult = if (failure == null) {
                if (userId >= 0) {
                    context.getString(R.string.rule_system_test_started, userId.toString())
                } else {
                    context.getString(R.string.rule_system_test_started_current)
                }
            } else {
                context.getString(R.string.rule_result_launch_failed, failure)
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
            ResultLine(stringResource(R.string.rule_test_group_sms), smsResult)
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
