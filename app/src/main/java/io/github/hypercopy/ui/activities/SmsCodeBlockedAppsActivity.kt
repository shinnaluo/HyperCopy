package io.github.hypercopy.ui.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.R
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.ui.framework.HyperCopyTheme
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.PageTopInset
import io.github.hypercopy.ui.framework.SecondaryPageScaffold
import io.github.hypercopy.ui.pages.applist.AppListPage

/**
 * 「不自动填入的应用」名单。
 *
 * 以前这一项点开的是一个通用选应用弹窗：没有选中标记、挑一个就关掉，用户既看不出自己排除了
 * 哪些，也看不出刚点的是不是已经生效。这里换成和「拦截哪些应用」同一个列表页：每行一个开关，
 * 已排除的自动置顶，进出都看得见。
 */
class SmsCodeBlockedAppsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val repository = remember { SettingsRepository(applicationContext) }
            var blockedPackages by remember { mutableStateOf(repository.readSmsCodeBlockedApps()) }
            HyperCopyTheme(registryOwner = this@SmsCodeBlockedAppsActivity) {
                SecondaryPageScaffold(
                    title = stringResource(R.string.settings_sms_code_blocked),
                    onBack = ::finish,
                ) { paddingValues, scrollModifier ->
                    AppListPage(
                        modifier = scrollModifier,
                        selectedPackages = blockedPackages,
                        onPackageCheckedChange = { packageName, checked ->
                            val updated = if (checked) {
                                blockedPackages + packageName
                            } else {
                                blockedPackages - packageName
                            }
                            blockedPackages = updated
                            // 检出侧每次取码都现读这份名单，所以只要落盘就生效，不用再推给 hook
                            repository.persistSmsCodeBlockedApps(updated)
                        },
                        topContentPadding = paddingValues.calculateTopPadding() + PageTopInset,
                        bottomContentPadding = paddingValues.calculateBottomPadding() + PageBottomInset,
                    )
                }
            }
        }
    }
}
