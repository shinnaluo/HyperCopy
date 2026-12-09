package io.github.hypercopy.ui.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hypercopy.R
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.ui.framework.appColorModeFromValue
import io.github.hypercopy.ui.framework.colorSchemeModeOf
import io.github.hypercopy.ui.pages.diagnostics.DiagnosticsPage
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

class RuleDiagnosticsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val settingsRepository = remember { SettingsRepository(applicationContext) }
            val colorMode = remember { appColorModeFromValue(settingsRepository.readColorMode()) }
            val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

            MiuixTheme(controller = ThemeController(colorSchemeModeOf(colorMode))) {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = stringResource(R.string.settings_diagnostics),
                            largeTitle = stringResource(R.string.settings_diagnostics),
                            scrollBehavior = scrollBehavior,
                            navigationIcon = {
                                IconButton(onClick = { finish() }) {
                                    Icon(imageVector = MiuixIcons.Back, contentDescription = stringResource(R.string.action_back))
                                }
                            },
                        )
                    },
                ) { paddingValues ->
                    DiagnosticsPage(
                        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                        topContentPadding = paddingValues.calculateTopPadding() + 12.dp,
                        bottomContentPadding = paddingValues.calculateBottomPadding() + 16.dp,
                    )
                }
            }
        }
    }
}