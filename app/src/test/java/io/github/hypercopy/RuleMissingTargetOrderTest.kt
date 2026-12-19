package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「目标 App 没装」那条说明不该反过来拖慢每一次复制。
 *
 * `firstMissingTargetMatch` 只在候选为空、而且输入像链接时才被调用一次，但它以前是先问
 * 「这个包装了没有」再算正则：规则库里八九十条带包名的规则，一条都不匹配也要挨个问一遍
 * PackageManager。`isInstalled` 有 60 秒缓存，可缓存一过期，一次复制就要跨进程问几十次。
 * 顺序换过来之后只有正则先命中的规则才值得去问。
 */
class RuleMissingTargetOrderTest {

    private fun source(): String? {
        val file = File("src/main/java/io/github/hypercopy/data/rules/RuleEngine.kt")
        return if (file.exists()) file.readText() else null
    }

    @Test
    fun `先算正则再过包管理器`() {
        val text = source() ?: return
        val start = text.indexOf("fun firstMissingTargetMatch(")
        assertTrue("找不到 firstMissingTargetMatch", start >= 0)
        val end = text.indexOf("fun resolveRuleCandidates(", start)
        assertTrue("找不到下一个函数，切块边界变了", end > start)
        val body = text.substring(start, end).lines()
            .filterNot { it.trimStart().startsWith("//") }
            .joinToString("\n")
        val matches = body.indexOf("compiled.matches(text)")
        val installed = body.indexOf("isInstalled(")
        assertTrue("判定块里要同时有这两步", matches >= 0 && installed >= 0)
        assertTrue(
            "先问包管理器再算正则，等于替所有不匹配的规则各付一次 IPC；resolveRuleCandidates 也是先 matches 再 isInstalled",
            matches < installed,
        )
    }
}
