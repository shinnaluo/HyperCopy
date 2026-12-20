package io.github.hypercopy

import io.github.hypercopy.data.settings.JumpNotificationMode
import io.github.hypercopy.data.settings.effectiveJumpNotificationMode
import io.github.hypercopy.data.settings.jumpNotificationPostMode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 复制直达这一档的模式本身没有界面状态，只有两条规矩要守住：
 * 存进去的值读得回来、非小米机器上不会变成「什么都不发」。
 */
class CopyDirectModeTest {

    @Test
    fun `存下来的 miui_direct 读回来还是它自己`() {
        assertEquals(JumpNotificationMode.MiuiDirect, JumpNotificationMode.from(Config.JUMP_NOTIFICATION_MODE_MIUI_DIRECT))
    }

    @Test
    fun `复制直达的存值与超级岛不共用`() {
        // 两个模式必须是两个值：共用的话用户在两个选项之间来回切，prefs 里看不出是哪一次
        assertEquals(false, Config.JUMP_NOTIFICATION_MODE_MIUI_DIRECT == Config.JUMP_NOTIFICATION_MODE_MIUI_ISLAND)
        assertEquals(false, Config.JUMP_NOTIFICATION_MODE_MIUI_DIRECT == Config.JUMP_NOTIFICATION_MODE_NORMAL)
    }

    @Test
    fun `机型不支持时复制直达降级成普通通知`() {
        // 降级到 Normal 而不是 None：非小米机器上气泡根本不会出现，选「不提醒」就是复制后一片安静
        assertEquals(
            JumpNotificationMode.Normal,
            effectiveJumpNotificationMode(JumpNotificationMode.MiuiDirect, islandSupported = false),
        )
    }

    @Test
    fun `要发通知时复制直达按超级岛发`() {
        // 复制直达自己没有渠道；半路重发（收成小岛、点小岛展开）不能拿着它去 post
        assertEquals(
            JumpNotificationMode.MiuiIsland,
            jumpNotificationPostMode(JumpNotificationMode.MiuiDirect),
        )
    }

    @Test
    fun `其它模式发通知时原样不动`() {
        listOf(
            JumpNotificationMode.None,
            JumpNotificationMode.Normal,
            JumpNotificationMode.Live,
            JumpNotificationMode.MiuiIsland,
        ).forEach { mode ->
            assertEquals(mode, jumpNotificationPostMode(mode))
        }
    }

    @Test
    fun `机型支持时保持复制直达`() {
        assertEquals(
            JumpNotificationMode.MiuiDirect,
            effectiveJumpNotificationMode(JumpNotificationMode.MiuiDirect, islandSupported = true),
        )
    }
}
