package io.github.hypercopy

import io.github.hypercopy.data.settings.JumpDelivery
import io.github.hypercopy.data.settings.JumpNotificationMode
import io.github.hypercopy.data.settings.jumpDelivery
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 「复制之后做什么」这一层的两分法：不提醒就直接跳，其余发通知。
 *
 * 原来是 `submit()` 里连着几段 if，加一种模式就得把整段重读一遍；现在是纯函数，
 * 四种模式一次全钉住。
 */
class JumpDeliveryTest {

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
}
