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
import io.github.hypercopy.link.LinkInterceptSync
import io.github.hypercopy.ui.framework.HyperCopyTheme
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.PageTopInset
import io.github.hypercopy.ui.framework.SecondaryPageScaffold
import io.github.hypercopy.ui.pages.applist.AppListPage

/**
 * 「点链接拦截」的应用名单。
 *
 * 直接复用被动监听的列表页（[AppListPage]），只是换一份存储：里面列的是「哪些 App 里点的
 * 网页链接要交给 HyperCopy 处理」。空名单 = 谁都不拦，这一条由 hook 侧兜底。
 */
class LinkInterceptAppsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val repository = remember { SettingsRepository(applicationContext) }
            var selectedPackages by remember { mutableStateOf(repository.readLinkInterceptPackages()) }
            HyperCopyTheme(registryOwner = this@LinkInterceptAppsActivity) {
                SecondaryPageScaffold(
                    title = stringResource(R.string.link_intercept_apps),
                    onBack = ::finish,
                ) { paddingValues, scrollModifier ->
                    AppListPage(
                        modifier = scrollModifier,
                        selectedPackages = selectedPackages,
                        onPackageCheckedChange = { packageName, checked ->
                            val updated = if (checked) selectedPackages + packageName else selectedPackages - packageName
                            selectedPackages = updated
                            repository.persistLinkInterceptPackages(updated)
                            // 名单一变就推给 hook：否则要等下一次冷启动才生效
                            LinkInterceptSync.sync(applicationContext)
                        },
                        topContentPadding = paddingValues.calculateTopPadding() + PageTopInset,
                        bottomContentPadding = paddingValues.calculateBottomPadding() + PageBottomInset,
                    )
                }
            }
        }
    }
}
