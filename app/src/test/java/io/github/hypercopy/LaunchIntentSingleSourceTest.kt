package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * 「只拉起 App / 某个界面」只许有一份实现。
 *
 * 以前编辑页「测试跳转」自己拼 `Intent(ACTION_MAIN).setComponent(...)`，真实跳转走
 * `toIntent`（ACTION_VIEW）。同一个界面两个 action，测试能开、真复制不跳（或反过来）时，
 * 用户没法判断是规则写错了还是 App 的问题。
 */
class LaunchIntentSingleSourceTest {

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    @Test
    fun `启动 intent 只有一个出处`() {
        val engine = read("src/main/java/io/github/hypercopy/data/rules/RuleEngine.kt")
        if (engine.isEmpty()) return
        assertEquals(
            "ACTION_MAIN 的兜底只该在 launchIntentFor 里出现一次",
            1,
            occurrences(engine, "Intent(Intent.ACTION_MAIN)"),
        )
    }

    @Test
    fun `编辑页不再自己拼启动 intent`() {
        val editor = read("src/main/java/io/github/hypercopy/ui/pages/rules/RuleEditorPage.kt")
        if (editor.isEmpty()) return
        assertFalse("测试跳转不该自己拼 ACTION_MAIN", editor.contains("Intent(Intent.ACTION_MAIN)"))
        assertFalse("测试跳转不该自己 new ComponentName", editor.contains("ComponentName("))
        assertEquals(1, occurrences(editor, "launchIntentFor("))
    }

    @Test
    fun `只拉起 App 的两条分支都走同一实现`() {
        val engine = read("src/main/java/io/github/hypercopy/data/rules/RuleEngine.kt")
        if (engine.isEmpty()) return
        // 声明一处 + directIntent 一处 + toIntent 里「只有组件」那支一处
        assertEquals(3, occurrences(engine, "launchIntentFor("))
    }

    private fun occurrences(haystack: String, needle: String): Int {
        var count = 0
        var index = haystack.indexOf(needle)
        while (index >= 0) {
            count++
            index = haystack.indexOf(needle, index + needle.length)
        }
        return count
    }
}
