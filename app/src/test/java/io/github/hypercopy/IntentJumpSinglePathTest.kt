package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「解析式」和「直接跳」两条分支不许再各写一遍提交流程。
 *
 * 之前两条路各自写着「剥跟踪参数 → 算目标包 → 同 App 不跳 → 记命中 → 提交」，
 * 已经走偏过一次（v1.219 发现对「目标 App 装没装」的处理不一致）。现在只走 `submitIntentJump`。
 */
class IntentJumpSinglePathTest {

    private val source: String by lazy {
        val file = File("src/main/java/io/github/hypercopy/clipboard/handling/ClipboardTextHandler.kt")
        if (!file.exists()) "" else file.readText()
    }

    private val branches: String
        get() = source.substringAfter("when (rule.actionMode)", "")
            .substringBefore("private fun submitIntentJump", "")

    @Test
    fun `分支里不再自己算目标包`() {
        if (source.isEmpty() || branches.isEmpty()) return
        assertFalse("分支里不该再出现 jumpPackageName", branches.contains("jumpPackageName("))
        assertFalse("分支里不该再出现剥跟踪参数", branches.contains("stripTrackingParamsOrSelf"))
    }

    @Test
    fun `两条 Intent 分支都走同一个入口`() {
        if (source.isEmpty() || branches.isEmpty()) return
        assertEquals(2, occurrences(branches, "submitIntentJump("))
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
