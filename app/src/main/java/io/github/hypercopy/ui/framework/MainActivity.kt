package io.github.hypercopy.ui.framework

import android.app.ActivityManager
import android.os.Bundle
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import io.github.hypercopy.data.settings.SettingsRepository
import java.util.Locale
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val settingsRepository = remember { SettingsRepository(applicationContext) }
            var colorMode by remember { mutableStateOf(appColorModeFromValue(settingsRepository.readColorMode())) }
            val activityResultRegistryOwner = this@MainActivity
            val activityContext = LocalContext.current
            val lifecycleOwner = LocalLifecycleOwner.current
            val configuration = LocalConfiguration.current
            // 单语言应用：只保留简体中文，不再读取/提供语言切换，界面资源固定按 zh-CN 取
            val localizedContext = remember(activityContext, configuration) {
                val config = android.content.res.Configuration(configuration)
                config.setLocale(Locale.SIMPLIFIED_CHINESE)
                val localeContext = activityContext.createConfigurationContext(config)
                object : ContextWrapper(activityContext) {
                    override fun getAssets() = localeContext.assets
                    override fun getResources() = localeContext.resources
                }
            }
            val controller = remember(colorMode) { ThemeController(colorSchemeModeOf(colorMode)) }
            val navigationEventDispatcherOwner = remember {
                object : NavigationEventDispatcherOwner {
                    override val navigationEventDispatcher = NavigationEventDispatcher()
                }
            }

            DisposableEffect(lifecycleOwner, settingsRepository) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        colorMode = appColorModeFromValue(settingsRepository.readColorMode())
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            MiuixTheme(controller = controller) {
                CompositionLocalProvider(
                    LocalContext provides localizedContext,
                    LocalActivityResultRegistryOwner provides activityResultRegistryOwner,
                    LocalNavigationEventDispatcherOwner provides navigationEventDispatcherOwner,
                ) {
                    AppScreen(
                        colorMode = colorMode,
                        onColorModeChange = { colorMode = it },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateRecentsVisibility(SettingsRepository(applicationContext).readHideFromRecents())
    }

    fun updateRecentsVisibility(hideFromRecents: Boolean) {
        val activityManager = getSystemService(ActivityManager::class.java)
        activityManager.appTasks
            .firstOrNull { it.taskInfo?.taskId == taskId }
            ?.setExcludeFromRecents(hideFromRecents)
    }
}
