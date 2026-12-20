package io.github.hypercopy.ui.activities

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.clipboard.AppClipboard
import io.github.hypercopy.clipboard.jump.PendingJumpCoordinator
import io.github.hypercopy.data.AppIoScope
import io.github.hypercopy.data.events.EventEntry
import io.github.hypercopy.data.events.EventLogRepository
import io.github.hypercopy.data.history.JumpHistoryEntry
import io.github.hypercopy.data.history.JumpHistoryRepository
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.HyperCopyTheme
import io.github.hypercopy.ui.framework.PageTopInset
import io.github.hypercopy.ui.framework.SecondaryPageScaffold
import io.github.hypercopy.ui.framework.toast
import io.github.hypercopy.ui.pages.history.JumpHistoryPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 活动记录页的一次读盘结果：链接明细 + 最近事件，两个文件一起读、一起上屏。 */
private data class HistorySnapshot(
    val entries: List<JumpHistoryEntry>,
    val events: List<EventEntry>,
)

/**
 * 活动记录页。
 *
 * 这一页只是「想看一眼刚才为什么没跳」时翻一下：没有清空按钮、没有搜索、没有导出。
 * 记录自己 3 天过期，清理由仓库在写入时顺手做掉。
 */
class JumpHistoryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val context = LocalContext.current
            val historyRepository = remember { JumpHistoryRepository(applicationContext) }
            // 两份记录都是整文件读 + JSON 解析，几天的量就是几千行；放在组合里同步读，
            // 这一页冷启动首帧就要等磁盘。改成进页面先摆骨架、读完再填。
            var snapshot by remember { mutableStateOf<HistorySnapshot?>(null) }
            LaunchedEffect(historyRepository) {
                snapshot = withContext(Dispatchers.IO) {
                    HistorySnapshot(
                        entries = historyRepository.read(),
                        events = EventLogRepository.read(applicationContext),
                    )
                }
            }

            HyperCopyTheme(registryOwner = this@JumpHistoryActivity) {
                SecondaryPageScaffold(
                    title = stringResource(R.string.events_title),
                    onBack = ::finish,
                ) { paddingValues, scrollModifier ->
                    JumpHistoryPage(
                        entries = snapshot?.entries.orEmpty(),
                        events = snapshot?.events.orEmpty(),
                        loading = snapshot == null,
                        modifier = scrollModifier,
                        topContentPadding = paddingValues.calculateTopPadding() + PageTopInset,
                        bottomContentPadding = paddingValues.calculateBottomPadding() + PageBottomInset,
                        onEntryClick = { entry ->
                            if (entry.link.isNotBlank()) {
                                val copied = copyToClipboard(context, entry.link)
                                context.toast(
                                    if (copied) R.string.jump_history_copied else R.string.clipboard_copy_failed,
                                )
                            }
                        },
                        onRetryEntry = { entry ->
                            // 启动要过 binder、特权模式下还要 fork shell：不能压在点击回调上
                            AppIoScope.launch {
                                val launched = runCatching {
                                    PendingJumpCoordinator.retry(
                                        applicationContext,
                                        entry.link,
                                        entry.packageName,
                                    )
                                }.getOrDefault(false)
                                withContext(Dispatchers.Main) {
                                    context.toast(
                                        if (launched) {
                                            R.string.history_retry_started
                                        } else {
                                            R.string.toast_open_target_failed
                                        },
                                    )
                                }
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
            }
        }
    }

    private fun copyToClipboard(context: Context, text: String): Boolean {
        return AppClipboard.copyVerified(context, text)
    }
}
