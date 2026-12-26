package io.github.hypercopy.mail

import io.github.hypercopy.data.rules.CodeShape
import io.github.hypercopy.data.rules.SmsCodeRule
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 邮件这条路上「有没有码」的判断必须和派发侧同一口径。
 *
 * 以前 OCR 之前的判断直接调 `SmsCodeExtractor.extract(text)`，走内置默认词表；
 * 而真正派发时用的是用户配的关键词和自定义正则。两个口径并存时，用户一旦换了关键词或正则，
 * 「正文里有没有码」的答案就可能和「最后能不能取到码」相反：该跳过 OCR 的去跑 OCR，
 * 该跑 OCR 的反而跳过、这封邮件白跑。
 */
class MailCodeRulesTest {

    @Test
    fun `用户自定义的关键词在判断阶段就生效`() {
        val rules = MailCodeRules(listOf("校验码"), null)
        assertEquals("8842", rules.extract("您的校验码 8842，十分钟内有效"))
    }

    @Test
    fun `自定义正则收窄时判断跟着收窄`() {
        // 用户限定 8 位：正文里的 6 位码不该被当成「已经有码」
        val strict = MailCodeRules(listOf("验证码"), Regex("""\d{8}"""))
        assertNull(strict.extract("验证码 123456"))

        val loose = MailCodeRules(listOf("验证码"), Regex("""\d{6}"""))
        assertEquals("123456", loose.extract("验证码 123456"))
    }

    @Test
    fun `规则库认得出的写法判断这一步也要算有码`() {
        // 「安全令」不在内置关键词表里，走关键词这条路是取不到的；
        // 但派发侧会先过一遍验证码规则库，那条规则认得出来——判断这一步必须跟上
        val rule = SmsCodeRule(
            id = "test.safe",
            name = "测试银行",
            keywords = listOf("安全令"),
            shapes = setOf(CodeShape.Digits),
            minLength = 6,
            maxLength = 6,
            priority = 100,
            builtin = false,
        )
        val rules = MailCodeRules(listOf(), null, listOf(rule))
        val text = "您的安全令 482915，5 分钟内有效"
        assertNull(rules.extract(text))
        assertEquals("482915", rules.firstCode(text))
        assertTrue(rules.hasCode(text))
    }

    @Test
    fun `有码时判断与派发取同一个码`() {
        // 派发侧的顺序是「规则库优先，取不到再退回关键词 + 自定义正则」，
        // 判断这一步必须同序，否则两边说的不是同一个码
        val rule = SmsCodeRule(
            id = "test.priority",
            name = "测试规则",
            keywords = listOf("验证码"),
            shapes = setOf(CodeShape.Digits),
            minLength = 6,
            maxLength = 6,
            priority = 100,
            builtin = false,
        )
        val loose = MailCodeRules(listOf("验证码"), Regex("""\d{4}"""), listOf(rule))
        assertEquals("123456", loose.firstCode("验证码 123456"))
    }

    @Test
    fun `什么都没有时判断是否定的`() {
        val rules = MailCodeRules(listOf("验证码"), null)
        assertFalse(rules.hasCode("本周上新，满 100 减 20"))
    }

    @Test
    fun `邮件链路里不再直接拿默认词表做判断`() {
        val dir = File("src/main/java/io/github/hypercopy/mail")
        if (!dir.isDirectory) return
        // MailCodeRules 自己是唯一允许拼参数的地方，其余文件都必须经它
        val offenders = dir.listFiles { file -> file.isFile && file.extension == "kt" }
            ?.filter { it.name != "MailCodeRules.kt" }
            ?.filter { it.readText().contains("SmsCodeExtractor.extract(") }
            ?.map { it.name }
            .orEmpty()
        assertTrue(
            "这些文件绕开了 MailCodeRules 自己拼参数：$offenders",
            offenders.isEmpty(),
        )
    }

    @Test
    fun `轮询与通知两条路都取一份规则`() {
        listOf("MailCodePoller.kt", "MailCodeNotificationListener.kt").forEach { name ->
            val file = File("src/main/java/io/github/hypercopy/mail/$name")
            if (!file.exists()) return@forEach
            val text = file.readText().replace("\r\n", "\n")
            assertTrue("$name 没走 MailCodeRules.of", text.contains("MailCodeRules.of("))
            assertTrue("$name 还在用 _ 或默认参数调 extract", text.contains("rules.extract("))
        }
    }
}
