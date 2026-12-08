package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Test

class RuleEngineTest {
    private val rule = RuleConfig(
        name = "123网盘",
        actionMode = RuleActionMode.DirectOpen,
        matchRegex = "123pan\\.com|123pan\\.cn|www\\.123\\d{3}\\.com",
        parameterRegex = "\\/123pan\\/([^#&?.]*)",
        extractionRegexes = listOf(
            "\\/123pan\\/([^#&?.]*)",
            "(?:\\?|&)pwd=([^#&\\?]*)(?:#|&|\\?|$)",
        ),
        target = RuleTarget(
            type = RuleTargetType.Url,
            template = "pan://umeng.com/share/list?sharePwd=${'$'}{r2}&_sdk_=umeng&action=share_list&shareKey=${'$'}{r1}",
        ),
    )

    @Test
    fun resolves123PanLinkWithoutPassword() {
        val parameters = rule.extractParameters("https://1818828312.share.123pan.cn/123pan/sJDHjv-VdnSh")

        assertEquals(mapOf("r1" to "sJDHjv-VdnSh", "r1_1" to "sJDHjv-VdnSh", "p1" to "sJDHjv-VdnSh"), parameters)
        assertEquals(
            "pan://umeng.com/share/list?sharePwd=&_sdk_=umeng&action=share_list&shareKey=sJDHjv-VdnSh",
            rule.target.resolveTemplate(parameters, encode = { it }),
        )
    }

    @Test
    fun resolves123PanLinkWithPassword() {
        // 输入必须带 /123pan/ 段，第一条提取正则才有捕获组；老用例给的链接少了这段，断言一直不成立
        val parameters = rule.extractParameters("https://www.123pan.cn/123pan/example?pwd=8abc")

        assertEquals(
            "pan://umeng.com/share/list?sharePwd=8abc&_sdk_=umeng&action=share_list&shareKey=example",
            rule.target.resolveTemplate(parameters, encode = { it }),
        )
    }

    private fun target(template: String) = RuleTarget(type = RuleTargetType.Url, template = template)

    @Test
    fun urlPlaceholdersTakeFirstLinkOnly() {
        val parameters = mapOf("r1" to "分享文本 https://a.example/x?y=1 结束")

        assertEquals(
            "https://a.example/x?y=1",
            target("${'$'}{url:r1}").resolveTemplate(parameters, encode = { it }),
        )
        // urlenc 先取第一个链接再编码
        assertEquals(
            "https%3A%2F%2Fa.example%2Fx%3Fy%3D1",
            target("${'$'}{urlenc:r1}").resolveTemplate(parameters) { it.replace(":", "%3A").replace("/", "%2F").replace("?", "%3F").replace("=", "%3D") },
        )
    }

    @Test
    fun rawKeepsValueUnencodedAndPlainGetsEncoded() {
        val parameters = mapOf("r1" to "a b/c", "input" to "原样 & 不动")

        assertEquals("a b/c", target("${'$'}{raw:r1}").resolveTemplate(parameters) { "[$it]" })
        assertEquals("[a b/c]", target("${'$'}{r1}").resolveTemplate(parameters) { "[$it]" })
        assertEquals("原样 & 不动", target("${'$'}{input}").resolveTemplate(parameters) { "[$it]" })
    }

    @Test
    fun unknownPlaceholderBecomesEmpty() {
        assertEquals("ab", target("a${'$'}{nope}b").resolveTemplate(emptyMap(), encode = { it }))
    }

    /**
     * 剪贴板内容里自带 ${...} 字样时不能再被当成占位符：旧实现会把它清空。
     */
    @Test
    fun clipboardTextWithPlaceholderSyntaxIsPreserved() {
        val parameters = mapOf("input" to "复制内容里写着 ${'$'}{r1} 这种字样")

        assertEquals(
            "复制内容里写着 ${'$'}{r1} 这种字样",
            target("${'$'}{input}").resolveTemplate(parameters, encode = { it }),
        )
    }
}
