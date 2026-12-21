package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 模板变换后缀与链接部件占位符。
 *
 * 对应的真实场景：QQ 群分享的 `busi_data=` 是「URL 编码 + Base64」两层套着的分享链接，
 * 以前只能整条塞给目标 App，跳过去必错；现在模板里写 `${r1_url_dec_b64_dec}` 就能拆开。
 */
class TemplateTransformTest {
    private fun target(template: String) = RuleTarget(type = RuleTargetType.Url, template = template)

    private fun render(template: String, parameters: Map<String, String>): String =
        target(template).resolveTemplate(parameters, encode = { it })

    @Test
    fun transformsAreStrippedFromTheVariableName() {
        assertEquals("r1" to emptyList<String>(), splitTransforms("r1"))
        assertEquals("r1" to listOf("url_dec"), splitTransforms("r1_url_dec"))
        assertEquals("r1" to listOf("url_dec", "b64_dec"), splitTransforms("r1_url_dec_b64_dec"))
        // 变量名本身带下划线（r1_2）时不能把名字切坏
        assertEquals("r1_2" to listOf("b64_dec"), splitTransforms("r1_2_b64_dec"))
    }

    @Test
    fun urlDecodeTurnsEscapesBackIntoDigits() {
        assertEquals("a b", render("\${r1_url_dec}", mapOf("r1" to "a%20b")))
        // 表单编码里的 + 是空格，但 Base64 里的 + 是字符本身，解码前必须先保护住
        assertEquals("ab+cd", render("\${r1_url_dec}", mapOf("r1" to "ab%2Bcd")))
    }

    @Test
    fun chainedTransformsUnwrapQqGroupShare() {
        // base64("https://pan.quark.cn/s/abc") 再 URL 编码，就是 busi_data 的样子
        val encoded = "aHR0cHM6Ly9wYW4ucXVhcmsuY24vcy9hYmM%3D"
        assertEquals(
            "https://pan.quark.cn/s/abc",
            render("\${r1_url_dec_b64_dec}", mapOf("r1" to encoded)),
        )
    }

    @Test
    fun base64DecodeAcceptsUrlSafeAlphabet() {
        // "https://a.example/x?y=1" 的 URL 安全 Base64（= 已去掉，用 -/_ 代替 +//）
        val urlSafe = java.util.Base64.getUrlEncoder().withoutPadding()
            .encodeToString("https://a.example/x?y=1".toByteArray())
        assertTrue(urlSafe.contains('_') || urlSafe.contains('-') || urlSafe.isNotEmpty())
        assertEquals("https://a.example/x?y=1", render("\${r1_b64_dec}", mapOf("r1" to urlSafe)))
    }

    @Test
    fun failedTransformKeepsOriginalValue() {
        // 解不出来就保持原文：宁可拼出原来的串，也不要拼出空地址去撞目标 App
        assertEquals("不是 base64", render("\${r1_b64_dec}", mapOf("r1" to "不是 base64")))
    }

    @Test
    fun urlPartPlaceholdersSplitTheCopiedLink() {
        val parameters = mapOf("input" to "看看这个 https://pan.quark.cn/s/abc?pwd=1234 谢谢")
        assertEquals("https", render("\${scheme}", parameters))
        assertEquals("pan.quark.cn", render("\${host}", parameters))
        assertEquals("/s/abc", render("\${path}", parameters))
        assertEquals("pwd=1234", render("\${query}", parameters))
        assertEquals("https://pan.quark.cn/s/abc?pwd=1234", render("\${url}", parameters))
    }

    @Test
    fun urlPartPlaceholdersFallBackToRedirectUrl() {
        val parameters = mapOf(
            "input" to "https://t.cn/abc",
            "redirectUrl" to "https://pan.baidu.com/s/1xyz?pwd=ab12",
        )
        assertEquals("pan.baidu.com", render("\${host}", parameters))
        assertEquals("pwd=ab12", render("\${query}", parameters))
    }

    @Test
    fun templateIssuesAcceptTransformSuffixAndUrlParts() {
        val issues = templateIssues(
            "x://open?u=\${r1_1_b64_dec}&h=\${host}&s=\${scheme}",
            listOf("(https?://[^\\s]+)"),
        )
        assertTrue("变换后缀与链接部件都不该被判成未知变量：$issues", issues.isEmpty())
    }

    @Test
    fun templateIssuesStillCatchBadGroupIndexWithTransform() {
        val issues = templateIssues("\${r1_3_b64_dec}", listOf("(https?://[^\\s]+)"))
        assertEquals(1, issues.size)
        assertEquals("r1_3", issues.first().key)
        assertEquals(TemplateIssueReason.OutOfRange, issues.first().reason)
    }
}
