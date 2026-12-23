package io.github.hypercopy.ui.pages.smscode

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.SmsCodeRule
import io.github.hypercopy.data.rules.SmsCodeRuleRepository
import io.github.hypercopy.ui.components.LoadingPage
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 带状态的验证码规则库：自己读盘、自己落盘，页面本身只管画。
 *
 * 原来这套读写逻辑写死在一个独立 Activity 里，规则页想复用就得把 Activity
 * 抄一份；现在独立成一个 `@Composable`，独立页面和规则页的「验证码」分区共用同一份。
 */
@Composable
fun SmsCodeRulesSection(
    modifier: Modifier = Modifier,
    topContentPadding: Dp = PagePadding,
    bottomContentPadding: Dp = PageBottomInset,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { SmsCodeRuleRepository(context.applicationContext) }
    var rules by remember { mutableStateOf<List<SmsCodeRule>?>(null) }

    LaunchedEffect(repository) {
        rules = withContext(Dispatchers.IO) {
            runCatching { repository.rules() }.getOrDefault(emptyList())
        }
    }

    val current = rules
    if (current == null) {
        LoadingPage(modifier = modifier)
        return
    }

    SmsCodeRulesPage(
        rules = current,
        onToggle = { rule, enabled ->
            // 先动界面再落盘：等写盘回来才拨开关会有明显延迟。
            // 落盘失败就把这一条拨回去，别让界面显示「已停用」而文件里还是启用的。
            // 读的是点下去那一刻的状态，不是组合时那份快照：连点两下时旧快照会把前一下的改动吞掉
            val previous = rules.orEmpty()
            rules = previous.map { if (it.id == rule.id) it.copy(enabled = enabled) else it }
            scope.launch {
                // 落盘结果要真的看：这两条写路径都不抛异常，「没抛异常」不等于写进去了
                val ok = withContext(Dispatchers.IO) {
                    runCatching { repository.setEnabled(rule.id, enabled) }.getOrDefault(false)
                }
                if (!ok) {
                    rules = previous
                    context.toast(R.string.sms_rules_save_failed)
                }
            }
        },
        modifier = modifier,
        topContentPadding = topContentPadding,
        bottomContentPadding = bottomContentPadding,
    )
}
