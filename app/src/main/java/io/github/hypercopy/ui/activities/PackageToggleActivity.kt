package io.github.hypercopy.ui.activities

import android.content.Context
import android.content.Intent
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
 * 一个「勾选哪些应用」的名单页。
 *
 * 以前「拦截哪些应用」「不自动填入的应用」各是一个 Activity，两份代码除了标题和存哪个 key
 * 之外一模一样：`remember` 一个集合、读写同一套 prefs、拼同一串 [AppListPage] 参数。
 * 加第三个名单时又要复制一遍，改一处忘一处就会有一份名单不刷新。现在合成一个，靠 [Mode] 分。
 */
class PackageToggleActivity : ComponentActivity() {

    /** 哪份名单。标题与读写都挂在这里，加名单只加一个枚举项。 */
    enum class Mode(val titleRes: Int) {
        /** 点链接拦截：这些 App 里点的网页链接交给 HyperCopy。 */
        LinkIntercept(R.string.link_intercept_apps),

        /** 不自动填入：这些 App 里的验证码不自动填。 */
        SmsCodeBlocked(R.string.settings_sms_code_blocked),
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mode = runCatching { Mode.valueOf(intent.getStringExtra(EXTRA_MODE).orEmpty()) }
            .getOrDefault(Mode.LinkIntercept)
        setContent {
            val repository = remember { SettingsRepository(applicationContext) }
            var selectedPackages by remember {
                mutableStateOf(
                    when (mode) {
                        Mode.LinkIntercept -> repository.readLinkInterceptPackages()
                        Mode.SmsCodeBlocked -> repository.readSmsCodeBlockedApps()
                    },
                )
            }
            HyperCopyTheme(registryOwner = this@PackageToggleActivity) {
                SecondaryPageScaffold(
                    title = stringResource(mode.titleRes),
                    onBack = ::finish,
                ) { paddingValues, scrollModifier ->
                    AppListPage(
                        modifier = scrollModifier,
                        selectedPackages = selectedPackages,
                        onPackageCheckedChange = { packageName, checked ->
                            val updated = if (checked) {
                                selectedPackages + packageName
                            } else {
                                selectedPackages - packageName
                            }
                            selectedPackages = updated
                            when (mode) {
                                Mode.LinkIntercept -> {
                                    repository.persistLinkInterceptPackages(updated)
                                    // 名单一变就推给 hook：否则要等下一次冷启动才生效
                                    LinkInterceptSync.sync(applicationContext)
                                }

                                // 检出侧每次取码都现读这份名单，落盘即生效，不用推给 hook
                                Mode.SmsCodeBlocked -> repository.persistSmsCodeBlockedApps(updated)
                            }
                        },
                        topContentPadding = paddingValues.calculateTopPadding() + PageTopInset,
                        bottomContentPadding = paddingValues.calculateBottomPadding() + PageBottomInset,
                    )
                }
            }
        }
    }

    companion object {
        private const val EXTRA_MODE = "mode"

        fun intent(context: Context, mode: Mode): Intent =
            Intent(context, PackageToggleActivity::class.java).putExtra(EXTRA_MODE, mode.name)
    }
}
