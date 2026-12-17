package io.github.hypercopy.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 超级岛只在 MIUI / HyperOS 上生效；别的系统会整段忽略 `miui.focus.*`。
 *
 * 这里钉住降级口径：不支持就按实时通知走。以前验证码侧会判机型、跳转侧不判，
 * 于是不支持的机器上选了超级岛，设置里看着设好了，实际只是一条普通通知。
 */
class JumpNotificationModeEffectiveTest {

    @Test
    fun `不支持的机器上超级岛按实时通知走`() {
        assertEquals(
            JumpNotificationMode.Normal,
            effectiveJumpNotificationMode(JumpNotificationMode.MiuiIsland, islandSupported = false),
        )
    }

    @Test
    fun `支持的机器上超级岛照旧`() {
        assertEquals(
            JumpNotificationMode.MiuiIsland,
            effectiveJumpNotificationMode(JumpNotificationMode.MiuiIsland, islandSupported = true),
        )
    }

    @Test
    fun `其余三种方式不受机型影响`() {
        listOf(JumpNotificationMode.None, JumpNotificationMode.Normal, JumpNotificationMode.Live).forEach { mode ->
            assertEquals(mode, effectiveJumpNotificationMode(mode, islandSupported = false))
            assertEquals(mode, effectiveJumpNotificationMode(mode, islandSupported = true))
        }
    }
}
