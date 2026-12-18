package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 云端下载时的判重口径。
 *
 * 云端列表按「包名 + 名字主干」判「已安装」（`（云取）` 这类括号备注会被剥掉），
 * 如果落盘时只比全名，用户点一下那张已经显示「已安装」的卡片，本地就会多出一份同一条规则。
 * 这里把写入侧的判重钉住：全名不同、主干相同的同一条规则必须认成一条。
 */
class RuleNameKeyMatchTest {
    private fun rule(
        id: String,
        name: String = "115分享链接",
        packageName: String = "com.ylmf.androidclient",
        regex: String = "115\\.com/s/",
    ) = RuleConfig(
        id = id,
        name = name,
        enabled = true,
        matchRegex = regex,
        parameterRegex = "",
        target = RuleTarget(
            type = RuleTargetType.Url,
            template = "app://open?url=${'$'}{input}",
            packageName = packageName,
        ),
        groupKey = "netdisk",
        createdAt = 0L,
    )

    @Test
    fun bracketSuffixInImportedNameStillMatchesCloudRule() {
        // 导入来的那条带「（云取）」，云端那条没有：全名对不上，但必须是同一条
        val existing = listOf(rule("imported-uuid", name = "115分享链接（云取）"))
        val index = RuleTransfer.indexOfSameRule(existing, rule("cloud_link_115"))

        assertEquals(0, index)
    }

    @Test
    fun sameNameButDifferentRegexIsNotMerged() {
        // 名字主干一样、正则不同是真两条规则，不能被并掉
        val existing = listOf(rule("a", name = "网盘链接（云取）", regex = "pan\\.quark\\.cn"))
        val index = RuleTransfer.indexOfSameRule(existing, rule("b", name = "网盘链接", regex = "pan\\.baidu\\.com"))

        assertEquals(-1, index)
    }

    @Test
    fun nameKeyIgnoresBracketSuffixCaseAndSpaces() {
        val withSuffix = RuleTransfer.ruleNameKey("115分享链接（云取）", "com.ylmf.androidclient")
        val plain = RuleTransfer.ruleNameKey(" 115分享链接 ", "com.ylmf.androidclient")
        val halfWidth = RuleTransfer.ruleNameKey("115分享链接(云下载)", "com.ylmf.androidclient")

        assertEquals(plain, withSuffix)
        assertEquals(plain, halfWidth)
    }
}
