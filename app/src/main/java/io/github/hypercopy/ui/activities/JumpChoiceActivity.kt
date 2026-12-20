package io.github.hypercopy.ui.activities

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.Config
import io.github.hypercopy.R
import io.github.hypercopy.clipboard.jump.PendingJumpCoordinator
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.HyperCopyTheme
import io.github.hypercopy.ui.framework.PageTopInset
import io.github.hypercopy.ui.framework.SecondaryPageScaffold
import io.github.hypercopy.ui.pages.jump.JumpChoicePage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 「换一个目标」页：点岛体或通知正文时打开。
 *
 * 只做一件事——把这次复制的候选列出来，点一条就走正常的确认路径。
 * 候选存在内存里（PendingJumpCoordinator），所以这里不读磁盘、不留历史：
 * 进程被回收或岛已经过期，这一页就是空页，不会拿着旧链接乱跳。
 */
class JumpChoiceActivity : ComponentActivity() {

    /**
     * 这一页是给哪一次跳转开的。带着候选页的 Intent 用了 CLEAR_TOP，
     * 页面已经开着的时候再点新链接的岛体不会重建 Activity，只会走 [onNewIntent]；
     * 以前这里只在 onCreate 读一次 id，页面就停在上一次的候选上——看着有候选，
     * 点下去却是「已过期」。现在 id 是状态，新 Intent 来了就换掉，候选跟着重算。
     */
    private val pendingIdState = mutableStateOf(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingIdState.value = intent?.getLongExtra(Config.EXTRA_PENDING_JUMP_ID, 0L) ?: 0L
        setContent {
            val intentId = pendingIdState.value
            // 带上 intentId：页面开着时又复制了新链接，这一页显示旧链接的候选才对得上点下去的动作
            //
            // 第一帧只放内存里那份（候选 + 应用名）：分身那几行要问 Shizuku（`pm list users`
            // 加每用户一条 `pm path`，都是 fork app_process），以前在 remember 里一次算完，
            // 几百毫秒全压在第一帧上，点开这一页先白一下。现在这份同步画，分身行算完补进来。
            var choices by remember(intentId) {
                mutableStateOf(PendingJumpCoordinator.peekBaseChoices(applicationContext, intentId))
            }
            LaunchedEffect(intentId) {
                choices = withContext(Dispatchers.IO) {
                    PendingJumpCoordinator.peekChoices(applicationContext, intentId)
                }
            }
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
                        bottomContentPadding = paddingValues.calculateBottomPadding() + PageBottomInset,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingIdState.value = intent.getLongExtra(Config.EXTRA_PENDING_JUMP_ID, 0L)
    }
}