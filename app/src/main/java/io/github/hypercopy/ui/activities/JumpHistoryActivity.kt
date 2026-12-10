package io.github.hypercopy.ui.activities

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hypercopy.R
import io.github.hypercopy.clipboard.AppClipboard
import io.github.hypercopy.data.events.EventLogRepository
import io.github.hypercopy.data.history.JumpHistoryRepository
import io.github.hypercopy.ui.framework.HyperCopyTheme
import io.github.hypercopy.ui.framework.SecondaryPageScaffold
import io.github.hypercopy.ui.framework.toast
import io.github.hypercopy.ui.pages.history.JumpHistoryPage
import top.yukonga.miuix.kmp.basic.TextButton

class JumpHistoryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val context = LocalContext.current
            val historyRepository = remember { JumpHistoryRepository(applicationContext) }
            var entries by remember { mutableStateOf(historyRepository.read()) }
            var events by remember { mutableStateOf(EventLogRepository.read(applicationContext)) }

            HyperCopyTheme(registryOwner = this@JumpHistoryActivity) {
                SecondaryPageScaffold(
                    title = stringResource(R.string.events_title),
                    onBack = ::finish,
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
                ) { paddingValues, scrollModifier ->
                    JumpHistoryPage(
                        entries = entries,
                        events = events,
                        modifier = scrollModifier,
                        topContentPadding = paddingValues.calculateTopPadding() + 12.dp,
                        bottomContentPadding = paddingValues.calculateBottomPadding() + 16.dp,
                        onEntryClick = { entry ->
                            if (entry.link.isNotBlank()) {
                                val copied = copyToClipboard(context, entry.link)
                                context.toast(
                                    if (copied) R.string.jump_history_copied else R.string.clipboard_copy_failed,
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