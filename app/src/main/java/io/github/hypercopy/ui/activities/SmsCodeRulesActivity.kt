package io.github.hypercopy.ui.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.R
import io.github.hypercopy.data.AppIoScope
import io.github.hypercopy.data.rules.SmsCodeRule
import io.github.hypercopy.data.rules.SmsCodeRuleRepository
import io.github.hypercopy.ui.framework.HyperCopyTheme
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.PageTopInset
import io.github.hypercopy.ui.framework.SecondaryPageScaffold
import io.github.hypercopy.ui.framework.toast
import io.github.hypercopy.ui.pages.smscode.SmsCodeRulesPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 验证码规则库。
 *
 * 开关写盘走 IO 线程，但界面上的开关要立刻跟手：先改本地状态再落盘，
 * 否则点一下要等几毫秒才动，手感像没点中。
 */
class SmsCodeRulesActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val repository = remember { SmsCodeRuleRepository(applicationContext) }
            var rules by remember { mutableStateOf<List<SmsCodeRule>?>(null) }
            LaunchedEffect(repository) {
                rules = withContext(Dispatchers.IO) { repository.rules() }
            }

            HyperCopyTheme(registryOwner = this@SmsCodeRulesActivity) {
                SecondaryPageScaffold(
                    title = stringResource(R.string.sms_rules_title),
                    onBack = ::finish,
                ) { paddingValues, scrollModifier ->
                    SmsCodeRulesPage(
                        rules = rules.orEmpty(),
                        onToggle = { rule, enabled ->
                            // 先动界面，再落盘：把开关做成「等写盘完成才更新」会有明显延迟
                            rules = rules.orEmpty().map {
                                if (it.id == rule.id) it.copy(enabled = enabled) else it
                            }
                            AppIoScope.launch {
                                runCatching { repository.setEnabled(rule.id, enabled) }
                                    .onFailure {
                                        runOnUiThread {
                                            this@SmsCodeRulesActivity.toast(R.string.sms_rules_save_failed)
                                        }
                                    }
                            }
                        },
                        modifier = scrollModifier,
                        topContentPadding = paddingValues.calculateTopPadding() + PageTopInset,
                        bottomContentPadding = paddingValues.calculateBottomPadding() + PageBottomInset,
                    )
                }
            }
        }
    }
}
