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
import io.github.hypercopy.ui.pages.smsblock.SmsBlockSection

/**
 * 短信拦截规则（独立页）。
 *
 * 读写逻辑在 [SmsBlockSection] 里：规则页的「拦截」分区用的是同一个。
 * 这里只负责套一层带返回的壳。
 */
class SmsBlockActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            HyperCopyTheme(registryOwner = this@SmsBlockActivity) {
                SecondaryPageScaffold(
                    title = stringResource(R.string.sms_block_title),
                    onBack = ::finish,
                ) { paddingValues, scrollModifier ->
                    SmsBlockSection(
                        modifier = scrollModifier,
                        topContentPadding = paddingValues.calculateTopPadding() + PageTopInset,
                        bottomContentPadding = paddingValues.calculateBottomPadding() + PageBottomInset,
                    )
                }
            }
        }
    }
}
