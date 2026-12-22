package io.github.hypercopy.ui.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.HyperCopyTheme
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.PageTopInset
import io.github.hypercopy.ui.framework.SecondaryPageScaffold
import io.github.hypercopy.ui.pages.smscode.SmsCodeRulesSection

/**
 * 验证码规则库（独立页）。
 *
 * 读写逻辑在 [SmsCodeRulesSection] 里：规则页的「验证码」分区用的是同一个，
 * 这里只负责套一层带返回的壳，别让两处各写一份加载/落盘。
 */
class SmsCodeRulesActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            HyperCopyTheme(registryOwner = this@SmsCodeRulesActivity) {
                SecondaryPageScaffold(
                    title = stringResource(R.string.sms_rules_title),
                    onBack = ::finish,
                ) { paddingValues, scrollModifier ->
                    SmsCodeRulesSection(
                        modifier = scrollModifier,
                        topContentPadding = paddingValues.calculateTopPadding() + PageTopInset,
                        bottomContentPadding = paddingValues.calculateBottomPadding() + PageBottomInset,
                    )
                }
            }
        }
    }
}
