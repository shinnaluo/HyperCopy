package io.github.hypercopy.notify

import io.github.hypercopy.data.settings.JumpNotificationMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 断网会话只在「这条通知第一次上岛」时走。
 *
 * 那次会话本身不便宜：Shizuku 下要 fork `app_process`、轮询等它就绪（超时 1.5 秒）、
 * 发完再等它退出。收成小岛和再展开是同一条通知在换内容，断网窗口早就过去了，
 * 再 fork 一次只会把用户正要点的那两个按钮往后拖。
 */
class MiuiIslandBlockPolicyTest {

    @Test
    fun `超级岛 加 Shizuku 加 开了绕过 且第一次发 才断网`() {
        assertTrue(
            shouldStartIslandNetworkBlock(
                mode = JumpNotificationMode.MiuiIsland,
                shizukuMode = true,
                bypassEnabled = true,
                alreadyPosted = false,
            ),
        )
    }

    @Test
    fun `同一条通知 收岛 或 展开 时不再断网`() {
        assertFalse(
            shouldStartIslandNetworkBlock(
                mode = JumpNotificationMode.MiuiIsland,
                shizukuMode = true,
                bypassEnabled = true,
                alreadyPosted = true,
            ),
        )
    }

    @Test
    fun `没开 Shizuku 就不走断网`() {
        assertFalse(
            shouldStartIslandNetworkBlock(
                mode = JumpNotificationMode.MiuiIsland,
                shizukuMode = false,
                bypassEnabled = true,
                alreadyPosted = false,
            ),
        )
    }

    @Test
    fun `用户没开绕过岛限制就不该断网`() {
        assertFalse(
            shouldStartIslandNetworkBlock(
                mode = JumpNotificationMode.MiuiIsland,
                shizukuMode = true,
                bypassEnabled = false,
                alreadyPosted = false,
            ),
        )
    }

    @Test
    fun `普通通知和常驻通知模式都没有岛 不该断网`() {
        assertFalse(
            shouldStartIslandNetworkBlock(
                mode = JumpNotificationMode.Normal,
                shizukuMode = true,
                bypassEnabled = true,
                alreadyPosted = false,
            ),
        )
    }
}
