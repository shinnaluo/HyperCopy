package io.github.hypercopy.ui.pages.settings

import io.github.hypercopy.data.settings.JumpNotificationMode
import io.github.hypercopy.ui.framework.ClipboardMonitorMode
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
    fun jumpIslandInShizukuModeShowsSwitch() {
        assertTrue(
            shouldShowIslandBypassSwitch(
                jumpNotificationMode = JumpNotificationMode.MiuiIsland,
                smsIslandActive = false,
                clipboardMonitorMode = ClipboardMonitorMode.Shizuku,
            ),
        )
    }

    @Test
    fun smsIslandAloneShowsSwitch() {
        assertTrue(
            shouldShowIslandBypassSwitch(
                jumpNotificationMode = JumpNotificationMode.None,
                smsIslandActive = true,
                clipboardMonitorMode = ClipboardMonitorMode.Shizuku,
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
                    clipboardMonitorMode = ClipboardMonitorMode.Shizuku,
                ),
            )
        }
    }

    @Test
    fun copyDirectModeShowsSwitch() {
        // 复制直达不发岛，但 hook 没挂上时它的降级动作就是发岛——这次也得能绕过限制
        assertTrue(
            shouldShowIslandBypassSwitch(
                jumpNotificationMode = JumpNotificationMode.MiuiDirect,
                smsIslandActive = false,
                clipboardMonitorMode = ClipboardMonitorMode.Shizuku,
            ),
        )
    }

    @Test
    fun lsposedModeHidesSwitchEvenWhenIslandsAreOn() {
        assertFalse(
            shouldShowIslandBypassSwitch(
                jumpNotificationMode = JumpNotificationMode.MiuiIsland,
                smsIslandActive = true,
                clipboardMonitorMode = ClipboardMonitorMode.LSPosed,
            ),
        )
    }
}
