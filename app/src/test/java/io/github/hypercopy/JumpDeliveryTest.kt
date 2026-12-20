package io.github.hypercopy

import io.github.hypercopy.data.settings.JumpDelivery
import io.github.hypercopy.data.settings.JumpNotificationMode
import io.github.hypercopy.data.settings.jumpDelivery
import io.github.hypercopy.data.settings.jumpNotificationPostMode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 「复制之后做什么」这一层的三分法。
 *
 * 这三种出路原来是 `submit()` 里连着三段 if：复制直达 return、不提醒直接跳、剩下的发通知。
 * 中间那段还因为「要不要先问 hook 活着没有」出过一次真机故障——系统气泡和超级岛同时冒出来。
 * 现在它是纯函数，五种模式一次全钉住。
 */
class JumpDeliveryTest {

    @Test
    fun `复制直达什么都不发`() {
        // 气泡归系统，我们只在 aicr 进程里改目标；这里再发一条就是两套 UI 打架
        assertEquals(JumpDelivery.Silent, jumpDelivery(JumpNotificationMode.MiuiDirect))
    }

    @Test
    fun `不提醒就直接跳`() {
        assertEquals(JumpDelivery.Launch, jumpDelivery(JumpNotificationMode.None))
    }

    @Test
    fun `三种通知模式都走发通知`() {
        listOf(
            JumpNotificationMode.Normal,
            JumpNotificationMode.Live,
            JumpNotificationMode.MiuiIsland,
        ).forEach { mode ->
            assertEquals(JumpDelivery.Notify, jumpDelivery(mode))
        }
    }

    @Test
    fun `静默档不算计发通知用哪个模式`() {
        // 复制直达虽然「发通知的话按超级岛」，但它根本走不到发通知那一步；
        // 这两个函数各管一段，混起来就会退回「读不到状态就降级发岛」的老毛病
        assertEquals(JumpDelivery.Silent, jumpDelivery(JumpNotificationMode.MiuiDirect))
        assertEquals(JumpNotificationMode.MiuiIsland, jumpNotificationPostMode(JumpNotificationMode.MiuiDirect))
    }
}
