package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 诊断页的「验证码」测试必须和真正派发用同一个顺序。
 *
 * 运行时那条路是 SmsCodeDispatcher.handle：先走验证码规则库（银行 / 运营商 / 开发者平台这些
 * 专项规则），认不出再退回用户在设置里配的关键词 + 自定义正则。诊断页原来只调
 * `SmsCodeExtractor.test`，把规则库那一半漏了。
 *
 * 后果是结论反过来：`【铁路12306】您正在登录，口令 726451` 这种正文里没有任何内置关键词、
 * 但 sms.travel 规则（关键词「12306」「铁路」）认得出的短信，测试里显示「没有识别到验证码」，
 * 而运行时早就把 726451 复制走了。用户照着这条结论去补关键词、加自定义正则，全是在修一个
 * 并不存在的问题；反过来，两条路给出不同码时，测试显示的那个码也不是最终进剪贴板的码。
 *
 * 这里只钉顺序（谁先谁后），不改两边各自的取码口径。
 */
class SmsCodeChainOrderTest {

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    /** 去掉注释，免得文档里提到的函数名被当成真实调用。 */
    private fun codeOnly(source: String): String =
        source.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("//[^\n]*"), "")

    /** 某个函数体：从 `fun name(` 起，到下一个顶层 `}` 为止的粗略切片。 */
    private fun bodyOf(source: String, marker: String, nextMarker: String): String =
        codeOnly(source).substringAfter(marker, "").substringBefore(nextMarker, "")

    @Test
    fun `诊断页验证码测试先走规则库再退回关键词`() {
        val source = read("src/main/java/io/github/hypercopy/ui/pages/diagnostics/RuleTestSection.kt")
        if (source.isEmpty()) return
        val body = bodyOf(source, "fun judgeSms(", "fun runTest(")
        assertTrue("judgeSms 没解析到", body.isNotEmpty())
        val byRules = body.indexOf("SmsCodeRuleEngine.match(")
        val byKeywords = body.indexOf("SmsCodeExtractor.test(")
        assertTrue("诊断页没走规则库，又回到只认关键词那条路", byRules >= 0)
        assertTrue("诊断页没退回关键词 + 自定义正则", byKeywords >= 0)
        assertTrue("顺序反了：规则库必须排在关键词前面", byRules < byKeywords)
        // 规则库认出来的要说清是哪条规则，否则用户分不清「哪个码」和「谁认的」
        assertTrue("规则库命中没回显规则名", body.contains("R.string.sms_code_test_hit_by_rule"))
    }

    @Test
    fun `派发侧与邮件判断也是规则库优先`() {
        val dispatcher = read("src/main/java/io/github/hypercopy/sms/SmsCodeDispatcher.kt")
        if (dispatcher.isEmpty()) return
        val body = bodyOf(dispatcher, "private fun handle(", "private fun ")
        assertTrue("handle 没解析到", body.isNotEmpty())
        val byRules = body.indexOf("SmsCodeRuleEngine.match(")
        val byKeywords = body.indexOf("SmsCodeExtractor.extract(")
        assertTrue("派发侧没走规则库", byRules >= 0)
        assertTrue("派发侧没退回关键词 + 正则", byKeywords >= 0)
        assertTrue("派发侧顺序反了", byRules < byKeywords)

        val mail = read("src/main/java/io/github/hypercopy/mail/MailCodeRules.kt")
        if (mail.isEmpty()) return
        val first = bodyOf(mail, "fun firstCode(", "fun hasCode(")
        assertTrue("firstCode 没解析到", first.isNotEmpty())
        val mailRules = first.indexOf("SmsCodeRuleEngine.match(")
        val mailFallback = first.indexOf("extract(text)")
        assertTrue("邮件判断没走规则库", mailRules >= 0)
        assertTrue("邮件判断没退回关键词 + 正则", mailFallback >= 0)
        assertTrue("邮件判断顺序和派发侧不一致", mailRules < mailFallback)
    }

    @Test
    fun `规则库命中的文案中英都带两个占位符`() {
        for (path in listOf("src/main/res/values/strings.xml", "src/main/res/values-en/strings.xml")) {
            val source = read(path)
            if (source.isEmpty()) continue
            val line = source.lines().firstOrNull { it.contains("name=\"sms_code_test_hit_by_rule\"") }
            assertTrue("$path 缺 sms_code_test_hit_by_rule", line != null)
            assertTrue("$path 没带码的占位符", line!!.contains("%1\$s"))
            assertTrue("$path 没带规则名的占位符", line.contains("%2\$s"))
        }
    }
}
