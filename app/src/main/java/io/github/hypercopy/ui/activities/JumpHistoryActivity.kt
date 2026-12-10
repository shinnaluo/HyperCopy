package io.github.hypercopy.ui.activities

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hypercopy.R
import io.github.hypercopy.clipboard.AppClipboard
import io.github.hypercopy.data.events.EventLogRepository
import io.github.hypercopy.data.history.JumpHistoryRepository
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.ui.framework.appColorModeFromValue
import io.github.hypercopy.ui.framework.colorSchemeModeOf
import io.github.hypercopy.ui.framework.toast
import io.github.hypercopy.ui.pages.history.JumpHistoryPage
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

class JumpHistoryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val context = LocalContext.current
            val settingsRepository = remember { SettingsRepository(applicationContext) }
            val historyRepository = remember { JumpHistoryRepository(applicationContext) }
            val colorMode = remember { appColorModeFromValue(settingsRepository.readColorMode()) }
            var entries by remember { mutableStateOf(historyRepository.read()) }
            var events by remember { mutableStateOf(EventLogRepository.read(applicationContext)) }
            val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

            MiuixTheme(controller = ThemeController(colorSchemeModeOf(colorMode))) {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = stringResource(R.string.events_title),
                            largeTitle = stringResource(R.string.events_title),
                            scrollBehavior = scrollBehavior,
                            navigationIcon = {
                                IconButton(onClick = { finish() }) {
                                    Icon(imageVector = MiuixIcons.Back, contentDescription = stringResource(R.string.action_back))
                                }
                            },
                            actions = {
                                if (entries.isNotEmpty() || events.isNotEmpty()) {
                                    TextButton(
                                        text = stringResource(R.string.jump_history_clear),
                                        onClick = {
                                            historyRepository.clear()
                                            EventLogRepository.clear(applicationContext)
                                            entries = emptyList()
                                            events = emptyList()
                                        },
                                    )
                                }
                            },
                        )
                    },
                ) { paddingValues ->
                    JumpHistoryPage(
                        entries = entries,
                        events = events,
                        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
                        topContentPadding = paddingValues.calculateTopPadding() + 12.dp,
                        bottomContentPadding = paddingValues.calculateBottomPadding() + 16.dp,
                        onEntryClick = { entry ->
                            if (entry.link.isNotBlank()) {
                                val copied = copyToClipboard(context, entry.link)
                                context.toast(
                                    if (copied) R.string.jump_history_copied else R.string.sms_code_copy_failed,
                                )
                            }
                        },
                    )
                }
            }
        }
    }

    private fun copyToClipboard(context: Context, text: String): Boolean {
        return AppClipboard.copyVerified(context, text)
    }
}