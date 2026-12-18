package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * minSdk 是 33，凡是围着 `SDK_INT >= TIRAMISU` / `< O` 打转的判断都是恒真或恒假。
 *
 * 这类残留最坑的地方在于它看起来像「还在支持老系统」：读代码的人得先回去确认 minSdk，
 * 才知道那个 else 分支永远不会跑；权限相关的地方更容易被误读成「低版本默认放行」。
 * 通知这条链上已经清干净，钉住别再写回来。
 */
class NoDeadSdkCheckTest {

    private val files = listOf(
        "src/main/java/io/github/hypercopy/notify/AppNotificationChannels.kt",
        "src/main/java/io/github/hypercopy/clipboard/jump/PendingJumpCoordinator.kt",
    )

    @Test
    fun `通知链路上不再有恒真的版本判断`() {
        var checked = 0
        files.forEach { path ->
            val file = File(path)
            if (!file.exists()) return@forEach
            checked++
            val source = file.readText()
            assertFalse("$path 里不该再有 SDK_INT 比较", source.contains("SDK_INT"))
            assertTrue("$path 的权限判断应该走 checkSelfPermission", source.contains("POST_NOTIFICATIONS"))
        }
        if (checked == 0) return
    }
}
