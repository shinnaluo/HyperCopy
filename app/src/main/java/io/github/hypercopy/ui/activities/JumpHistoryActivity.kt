package io.github.hypercopy.ui.activities

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hypercopy.R
import io.github.hypercopy.clipboard.AppClipboard
import io.github.hypercopy.data.events.EventLogRepository
import io.github.hypercopy.data.history.JumpHistoryRepository
import io.github.hypercopy.sms.SmsCodeRecordStore
import io.github.hypercopy.ui.framework.HyperCopyTheme
import io.github.hypercopy.ui.framework.SecondaryPageScaffold
import io.github.hypercopy.ui.framework.toast
import io.github.hypercopy.ui.pages.history.JumpHistoryPage
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.overlay.OverlayDialog

class JumpHistoryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val context = LocalContext.current
            val historyRepository = remember { JumpHistoryRepository(applicationContext) }
            var entries by remember { mutableStateOf(historyRepository.read()) }
            var events by remember { mutableStateOf(EventLogRepository.read(applicationContext)) }
            var showClearDialog by remember { mutableStateOf(false) }

            HyperCopyTheme(registryOwner = this@JumpHistoryActivity) {
                SecondaryPageScaffold(
                    title = stringResource(R.string.events_title),
                    onBack = ::finish,
                    actions = {
                        if (entries.isNotEmpty() || events.isNotEmpty()) {
                            // 顶栏只放一个图标：以前那枚带底色的「清空」按钮和返回箭头不一个量级，
                            // 站在标题旁边很抢眼，点一下还会直接把记录全删掉
                            IconButton(onClick = { showClearDialog = true }) {
                                Icon(
                                    imageVector = MiuixIcons.Delete,
                                    contentDescription = stringResource(R.string.jump_history_clear),
                                )
                            }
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
                        onEventClick = { event ->
                            val code = event.code ?: return@JumpHistoryPage
                            val copied = copyToClipboard(context, code)
                            context.toast(
                                if (copied) R.string.jump_history_code_copied else R.string.clipboard_copy_failed,
                            )
                        },
                    )
                }

                // 清空不可逆，点一下先问一次
                OverlayDialog(
                    title = stringResource(R.string.jump_history_clear),
                    summary = stringResource(R.string.jump_history_clear_confirm),
                    show = showClearDialog,
                    onDismissRequest = { showClearDialog = false },
                ) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        TextButton(
                            text = stringResource(R.string.action_cancel),
                            onClick = { showClearDialog = false },
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(20.dp))
                        TextButton(
                            text = stringResource(R.string.jump_history_clear),
                            onClick = {
                                historyRepository.clear()
                                EventLogRepository.clear(applicationContext)
                                // 首页「最近验证码」读的是这张小表，不清掉的话清空后还会挂在那儿
                                SmsCodeRecordStore.clear(applicationContext)
                                entries = emptyList()
                                events = emptyList()
                                showClearDialog = false
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                }
            }
        }
    }

    private fun copyToClipboard(context: Context, text: String): Boolean {
        return AppClipboard.copyVerified(context, text)
    }
}