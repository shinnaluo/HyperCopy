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
        // v1.255 起这段从 handle() 收进了 recordNoMatch()，判断的还是同一件事：
        // 先查「目标 App 装没装」，查到了记 TargetMissing，查不到才记普通未命中
        val branch = handler.substringAfter("private fun recordNoMatch(", "")
            .substringBefore("R.string.event_detail_no_match")
        if (branch.isEmpty()) return
        assertTrue("应在普通未命中文案之前", branch.contains("R.string.event_detail_target_missing"))
        assertTrue(branch.contains("firstMissingTargetMatch("))
    }
}
