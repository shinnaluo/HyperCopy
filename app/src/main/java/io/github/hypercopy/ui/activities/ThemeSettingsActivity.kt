package io.github.hypercopy.ui.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.appColorModeFromValue
import io.github.hypercopy.ui.framework.HyperCopyTheme
import io.github.hypercopy.ui.framework.PageTopInset
import io.github.hypercopy.ui.framework.SecondaryPageScaffold
import io.github.hypercopy.ui.pages.themesettings.ThemeSettingsPage

class ThemeSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val settingsRepository = remember { SettingsRepository(applicationContext) }
            var colorMode by remember { mutableStateOf(appColorModeFromValue(settingsRepository.readColorMode())) }

            // 主题页要把选中的模式立刻套上去，所以这里显式传 colorMode，而不是让外壳自己读设置
            HyperCopyTheme(registryOwner = this@ThemeSettingsActivity, colorMode = colorMode) {
                SecondaryPageScaffold(
                    title = stringResource(R.string.theme),
                    onBack = ::finish,
                ) { paddingValues, scrollModifier ->
                    Box(modifier = Modifier.fillMaxSize()) {
                        ThemeSettingsPage(
                            modifier = scrollModifier,
                            colorMode = colorMode,
                            onColorModeChange = {
                                colorMode = it
                                settingsRepository.persistColorMode(it.value)
                            },
                            topContentPadding = paddingValues.calculateTopPadding() + PageTopInset,
                            bottomContentPadding = paddingValues.calculateBottomPadding() + 16.dp,
                        )
                    }
                }
            }
        }
    }
}
