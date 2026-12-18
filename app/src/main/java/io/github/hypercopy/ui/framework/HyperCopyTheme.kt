package io.github.hypercopy.ui.framework

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import io.github.hypercopy.data.settings.SettingsRepository
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

/**
 * 二级页面的统一外壳：明暗主题 + 结果回调宿主。
 *
 * 这段样板原来在六个 Activity 里各写一遍，二十多行一次。漏掉一处，那个页面的主题就不跟随设置，
 * 而且从代码上看不出来——长得都一样。
 *
 * @param registryOwner 传 `this@XxxActivity`，`rememberLauncherForActivityResult` 依赖它。
 * @param colorMode 不给就按设置读，主题设置页自己要能改了立刻生效，所以显式传入。
 */
@Composable
fun HyperCopyTheme(
    registryOwner: ActivityResultRegistryOwner,
    colorMode: AppColorMode? = null,
    content: @Composable () -> Unit,
) {
    val activityContext = LocalContext.current
    val repository = remember(activityContext) { SettingsRepository(activityContext.applicationContext) }
    val mode = colorMode ?: remember { appColorModeFromValue(repository.readColorMode()) }

    CompositionLocalProvider(
        LocalContext provides activityContext,
        LocalActivityResultRegistryOwner provides registryOwner,
    ) {
        MiuixTheme(controller = ThemeController(colorSchemeModeOf(mode))) {
            content()
        }
    }
}