package io.github.hypercopy.clipboard.jump

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 跳转失败时要把清掉的链接放回去。
 *
 * 「跳转后清空剪贴板」的前提是跳过去了；清空又发生在启动之前（Shizuku 那条路要靠
 * 「拉起目标应用」的那一下顺手清），所以启动失败时剪贴板已经空了——用户最需要这条链接的
 * 那一刻反而什么都没有，记录里还写着「启动失败」。
 */
class RestoreClipboardDecisionTest {

    @Test
    fun `清空过又没启动起来才还原`() {
        assertTrue(shouldRestoreClipboardAfterFailure(clearClipboardAfterJump = true, launched = false))
    }

    @Test
    fun `跳成功了不用还原`() {
        assertFalse(shouldRestoreClipboardAfterFailure(clearClipboardAfterJump = true, launched = true))
    }

    @Test
    fun `本来就不清空的 失败时也无从还原`() {
        assertFalse(shouldRestoreClipboardAfterFailure(clearClipboardAfterJump = false, launched = false))
        assertFalse(shouldRestoreClipboardAfterFailure(clearClipboardAfterJump = false, launched = true))
    }

    @Test
    fun `还原也失败时要给用户一句提示 两个语言都得有`() {
        listOf(
            "src/main/res/values/strings.xml",
            "src/main/res/values-en/strings.xml",
        ).forEach { path ->
            val file = File(path)
            if (!file.exists()) return@forEach
            assertTrue(path, file.readText().contains("name=\"toast_jump_failed_clipboard_cleared\""))
        }
    }

    @Test
    fun `只有还原失败才提示 还原成功不打扰`() {
        val file = File("src/main/java/io/github/hypercopy/clipboard/jump/PendingJumpCoordinator.kt")
        if (!file.exists()) return
        val text = file.readText()
        // 提示必须挂在 restored 为 false 的分支上
        assertTrue(
            Regex("""if \(!restored\) handler\.post \{ context\.toast\(R\.string\.toast_jump_failed_clipboard_cleared\) \}""")
                .containsMatchIn(text),
        )
    }

    @Test
    fun `跳转收尾那条路上真的接了还原`() {
        val file = File("src/main/java/io/github/hypercopy/clipboard/jump/PendingJumpCoordinator.kt")
        if (!file.exists()) return
        val text = file.readText()
        assertTrue(text.contains("shouldRestoreClipboardAfterFailure"))
        assertTrue(text.contains("copyVerified"))
    }
}
