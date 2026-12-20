package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 候选页第一帧不许跑 shell。
 *
 * 分身那几行要问 Shizuku（`pm list users` + 每用户一条 `pm path`，都是 fork app_process），
 * 一次几百毫秒；以前整页在 `remember` 里一次算完，等于把这几百毫秒压在第一帧上，点开先白一下。
 * 现在第一帧只画内存里那份（[PendingJumpCoordinator.peekBaseChoices]），带 shell 的那份放
 * `Dispatchers.IO` 补进来。
 */
class JumpChoiceFirstFrameTest {

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    private fun stripComments(text: String): String = text
        .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("//[^\\n]*"), "")

    private fun functionBody(source: String, signature: String): String {
        val start = source.indexOf(signature)
        if (start < 0) return ""
        val next = Regex("\\n    (internal|private|public) fun ").find(source, start + signature.length)
        return source.substring(start, next?.range?.first ?: source.length)
    }

    @Test
    fun `第一帧走只读内存的那份，带 shell 的那份在 IO 上`() {
        val activity = stripComments(
            read("src/main/java/io/github/hypercopy/ui/activities/JumpChoiceActivity.kt"),
        )
        assertTrue("第一帧应先画 peekBaseChoices", activity.contains("PendingJumpCoordinator.peekBaseChoices("))
        assertTrue(
            "带 shell 的 peekChoices 必须放在 withContext(Dispatchers.IO) 里",
            Regex("""withContext\(Dispatchers\.IO\)\s*\{\s*PendingJumpCoordinator\.peekChoices\(""")
                .containsMatchIn(activity),
        )
        assertFalse(
            "remember 里不许再直接调 peekChoices：那等于把 shell 压回第一帧",
            Regex("""remember\([^)]*\)\s*\{\s*PendingJumpCoordinator\.peekChoices\(""")
                .containsMatchIn(activity),
        )
    }

    @Test
    fun `peekBaseChoices 只碰内存，不碰 Shizuku`() {
        val coordinator = stripComments(
            read("src/main/java/io/github/hypercopy/clipboard/jump/PendingJumpCoordinator.kt"),
        )
        val base = functionBody(coordinator, "internal fun peekBaseChoices(")
        assertTrue("找不到 peekBaseChoices", base.isNotEmpty())
        listOf("cloneChoices(", "readUsers(", "isPackageInstalledForUser(", "PrivilegedShell").forEach { call ->
            assertFalse("peekBaseChoices 里不许出现 $call", base.contains(call))
        }
        // 完整那份必须由「内存那份 + 分身行」拼成，两条路径不能长歪
        val full = functionBody(coordinator, "internal fun peekChoices(")
        assertTrue(full.contains("peekBaseChoices("))
        assertTrue(full.contains("cloneChoices("))
        assertEquals(
            "peekChoices 必须是「内存那份 + 分身行」，不能长成别的东西",
            "return peekBaseChoices(appContext, entry.id) + cloneChoices(appContext, entry)",
            Regex("""return peekBaseChoices\(appContext, entry\.id\) \+ cloneChoices\(appContext, entry\)""")
                .find(full)?.value,
        )
    }
}
