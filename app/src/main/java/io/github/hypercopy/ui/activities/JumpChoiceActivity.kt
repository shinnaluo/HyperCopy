package io.github.hypercopy.ui.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hypercopy.Config
import io.github.hypercopy.R
import io.github.hypercopy.clipboard.jump.PendingJumpCoordinator
import io.github.hypercopy.ui.framework.HyperCopyTheme
import io.github.hypercopy.ui.framework.PageTopInset
import io.github.hypercopy.ui.framework.SecondaryPageScaffold
import io.github.hypercopy.ui.pages.jump.JumpChoicePage

/**
 * 「换一个目标」页：点岛体或通知正文时打开。
 *
 * 只做一件事——把这次复制的候选列出来，点一条就走正常的确认路径。
 * 候选存在内存里（PendingJumpCoordinator），所以这里不读磁盘、不留历史：
 * 进程被回收或岛已经过期，这一页就是空页，不会拿着旧链接乱跳。
 */
class JumpChoiceActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val intentId = intent?.getLongExtra(Config.EXTRA_PENDING_JUMP_ID, 0L) ?: 0L
        setContent {
            val choices = remember { PendingJumpCoordinator.peekChoices(applicationContext) }
            HyperCopyTheme(registryOwner = this@JumpChoiceActivity) {
                SecondaryPageScaffold(
                    title = stringResource(R.string.jump_choice_title),
                    onBack = ::finish,
                ) { paddingValues, scrollModifier ->
                    JumpChoicePage(
                        choices = choices,
                        onChoice = { choice ->
                            val id = intentId.takeIf { it != 0L } ?: PendingJumpCoordinator.peekPendingId()
                            // 分身行自带用户号：一次点选同时定下「用哪个用户」和「哪条候选」
                            PendingJumpCoordinator.choose(applicationContext, id, choice.index, choice.userId)
                            finish()
                        },
                        modifier = scrollModifier,
                        topContentPadding = paddingValues.calculateTopPadding() + PageTopInset,
                        bottomContentPadding = paddingValues.calculateBottomPadding() + 16.dp,
                    )
                }
            }
        }
    }
}