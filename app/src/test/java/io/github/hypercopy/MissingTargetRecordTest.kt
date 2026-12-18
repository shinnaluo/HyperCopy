package io.github.hypercopy

import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.RuleTarget
import io.github.hypercopy.data.rules.RuleTargetType
import io.github.hypercopy.data.rules.firstMissingTargetMatch
import java.io.File
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 命中规则、但目标 App 没装时，不能再一声不响。
 *
 * 这条链以前的表现是：复制 → 候选为空 → 系统链接也没接 → 记录里要么空白要么「未识别链接」。
 * 用户分不清是自己规则写错，还是那个 App 早卸载了。
 */
class MissingTargetRecordTest {

    private fun rule(pkg: String) = RuleConfig(
        name = "淘宝短链",
        matchRegex = "https?://e\\.tb\\.cn/\\S+",
        parameterRegex = "",
        target = RuleTarget(type = RuleTargetType.Url, template = "", packageName = pkg),
    )

    @Test
    fun `没有 PackageManager 时不误报`() {
        assertNull(firstMissingTargetMatch("https://e.tb.cn/abc", listOf(rule("com.taobao.taobao")), null))
    }

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    @Test
    fun `未识别链接之前先查一次目标是否装了`() {
        val handler = read("src/main/java/io/github/hypercopy/clipboard/handling/ClipboardTextHandler.kt")
        if (handler.isEmpty()) return
        val branch = handler.substringAfter("if (resolved == null)", "").substringBefore("val rule = resolved.rule")
        if (branch.isEmpty()) return
        val missingAt = branch.indexOf("event_detail_target_missing")
        val noMatchAt = branch.indexOf("event_detail_no_match")
        assertTrue("应在普通未命中文案之前", missingAt in 0..noMatchAt)
        assertTrue(branch.contains("firstMissingTargetMatch("))
    }
}
