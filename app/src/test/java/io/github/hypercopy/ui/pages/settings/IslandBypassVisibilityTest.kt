package io.github.hypercopy.ui.pages.settings

import io.github.hypercopy.data.settings.JumpNotificationMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「绕过超级岛限制」这一行的显示条件。
 *
 * 这个开关同时作用于跳转岛和验证码岛，以前只按跳转提醒方式判断，
 * 于是只用验证码岛的人看不到它。
 */
class IslandBypassVisibilityTest {

    @Test
    fun jumpIslandShowsSwitch() {
        assertTrue(
            shouldShowIslandBypassSwitch(
                jumpNotificationMode = JumpNotificationMode.MiuiIsland,
                smsIslandActive = false,
            ),
        )
    }

    @Test
    fun smsIslandAloneShowsSwitch() {
        assertTrue(
            shouldShowIslandBypassSwitch(
                jumpNotificationMode = JumpNotificationMode.None,
                smsIslandActive = true,
            ),
        )
    }

    @Test
    fun noIslandAtAllHidesSwitch() {
        listOf(JumpNotificationMode.None, JumpNotificationMode.Normal, JumpNotificationMode.Live).forEach { mode ->
            assertFalse(
                shouldShowIslandBypassSwitch(
                    jumpNotificationMode = mode,
                    smsIslandActive = false,
                ),
            )
        }
    }
}
