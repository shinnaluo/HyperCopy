package io.github.hypercopy.ui.framework

import android.app.ActivityManager
import android.net.Uri
import android.os.Bundle
import android.content.ContextWrapper
import android.content.Intent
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
import io.github.hypercopy.data.AppIoScope
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.mail.MailCodePoller
import kotlinx.coroutines.launch
import java.util.Locale
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

class MainActivity : ComponentActivity() {
    /** 分享 / 打开文件送进来的规则文本。放在 Activity 上，onNewIntent 才能续到同一份状态。 */
    private val sharedImportText = mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        receiveSharedRules(intent)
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
                        sharedImportText = sharedImportText.value,
                        onSharedImportConsumed = { sharedImportText.value = "" },
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateRecentsVisibility(SettingsRepository(applicationContext).readHideFromRecents())
        // 回到 App 顺手补查一次邮箱：用户在等验证码时最常做的就是切回来看看
        MailCodePoller.requestPoll(applicationContext)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // singleTask 之下再分享一次不会重建 Activity，得手动把新内容接过来
        setIntent(intent)
        receiveSharedRules(intent)
    }

    /**
     * 分享文本（ACTION_SEND）或直接打开 json 文件（ACTION_VIEW）都收在这里。
     *
     * 文件要读流，放到后台线程做：规则包不大，但读主线程上的 content:// 一样会被系统判成卡顿。
     */
    private fun receiveSharedRules(intent: Intent?) {
        if (intent == null) return
        val direct = if (intent.action == Intent.ACTION_SEND) {
            intent.getStringExtra(Intent.EXTRA_TEXT)
        } else {
            null
        }
        if (!direct.isNullOrBlank()) {
            sharedImportText.value = direct
            return
        }
        val uri: Uri? = intent.data
            ?: intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        if (uri == null) return
        // 走 AppIoScope 而不是每次分享都 new 一个裸线程：连着打开几个规则文件时，
        // 以前就是几个线程同时读、谁先回来谁覆盖
        AppIoScope.launch {
            val text = runCatching {
                contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (!text.isNullOrBlank()) sharedImportText.value = text
        }
    }

    fun updateRecentsVisibility(hideFromRecents: Boolean) {
        val activityManager = getSystemService(ActivityManager::class.java)
        activityManager.appTasks
            .firstOrNull { it.taskInfo?.taskId == taskId }
            ?.setExcludeFromRecents(hideFromRecents)
    }
}
