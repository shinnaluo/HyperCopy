package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 边界上的文案里写死了数字：这些数字必须跟代码里的常量对得上。
 *
 * 这类文案最难自查——改常量时没人会想起还有一句话在描述它，用户看到的却是旧数字。
 * 本轮核对时唯一对不上的是候选页那条「候选只保留 8 秒」：多候选 + 超级岛其实是大岛 8 秒
 * 收成小岛、小岛再留 5 秒（共 13 秒），只按 8 秒写就短了；已改成不带秒数的说法。
 * 其余几处（保留期、内置关键词个数、IMAP 轮询间隔）都核对无误，这里钉住防止以后漂。
 */
class CopyNumbersTest {

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    private fun stringsOf(path: String): Map<String, String> =
        Regex("""<string name="([^"]+)">(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(read(path))
            .associate { it.groupValues[1] to it.groupValues[2] }

    /** 从源码里取一个整数型常量的字面值（`3L * 24 * ...` 取 3，`100` 取 100）。 */
    private fun constInt(source: String, name: String): Int {
        val match = Regex("""const val $name = (\d+)""").find(source)
        assertTrue("找不到常量 $name", match != null)
        return match!!.groupValues[1].toInt()
    }

    @Test
    fun `记录保留期的文案与常量一致`() {
        val repo = read("src/main/java/io/github/hypercopy/data/events/EventLogRepository.kt")
        val keepDays = constInt(repo, "KEEP_MILLIS")
        val smsKeepDays = constInt(repo, "SMS_KEEP_MILLIS")
        val maxEntries = constInt(repo, "MAX_ENTRIES")
        val maxCodes = constInt(repo, "MAX_SMS_CODES")
        val maxNotices = constInt(repo, "MAX_NOTICES")
        val maxSms = constInt(repo, "MAX_SMS_MESSAGES")
        // 常量本身是「天数 × 24 小时」的写法，取到的字面值就是天数
        assertEquals(3, keepDays)
        assertEquals(7, smsKeepDays)

        val zh = stringsOf("src/main/res/values/strings.xml").getValue("events_retention_hint")
        assertTrue(zh, zh.contains("验证码留 $keepDays 天"))
        assertTrue(zh, zh.contains("最多 $maxEntries 条"))
        assertTrue(zh, zh.contains("其中验证码最多 $maxCodes 条"))
        assertTrue(zh, zh.contains("通知留 $keepDays 天、最多 $maxNotices 条"))
        assertTrue(zh, zh.contains("短信留 $smsKeepDays 天、最多 $maxSms 条"))

        val en = stringsOf("src/main/res/values-en/strings.xml").getValue("events_retention_hint")
        assertTrue(en, en.contains("kept for $keepDays days"))
        assertTrue(en, en.contains("up to $maxEntries records"))
        assertTrue(en, en.contains("at most $maxCodes codes"))
        assertTrue(en, en.contains("up to $maxNotices"))
        assertTrue(en, en.contains("SMS is kept for $smsKeepDays days, up to $maxSms"))
    }

    @Test
    fun `内置关键词个数与文案一致`() {
        val source = read("src/main/java/io/github/hypercopy/sms/SmsCodeExtractor.kt")
        val block = Regex("""private val KEYWORDS: List<String> = listOf\((.*?)\n    \)""", RegexOption.DOT_MATCHES_ALL)
            .find(source)
        assertTrue("找不到 KEYWORDS 列表", block != null)
        val count = Regex(""""([^"]*)"""").findAll(block!!.groupValues[1]).count()
        assertTrue("关键词表不该是空的", count > 0)

        val zh = stringsOf("src/main/res/values/strings.xml").getValue("settings_sms_code_keywords_summary")
        assertTrue(zh, zh.contains("内置 $count 个"))
        val en = stringsOf("src/main/res/values-en/strings.xml").getValue("settings_sms_code_keywords_summary")
        assertTrue(en, en.contains("built-in $count"))
    }

    @Test
    fun `IMAP 轮询间隔的文案与常量一致`() {
        val policy = read("src/main/java/io/github/hypercopy/mail/MailPollPolicy.kt")
        val base = constInt(policy, "BASE_INTERVAL_MINUTES")
        val max = constInt(policy, "MAX_INTERVAL_MINUTES")

        val zh = stringsOf("src/main/res/values/strings.xml").getValue("mail_code_footnote")
        assertTrue(zh, zh.contains("$base 分钟一轮"))
        assertTrue(zh, zh.contains("放到 ${max / 60} 小时"))
        val en = stringsOf("src/main/res/values-en/strings.xml").getValue("mail_code_footnote")
        assertTrue(en, en.contains("$base minutes apart"))
        assertTrue(en, en.contains("easing to an hour"))
    }

    @Test
    fun `候选过期文案不再写死秒数`() {
        // 大岛 8 秒 + 小岛 5 秒，普通通知模式只有 8 秒：写死任何一个数都会在另一种模式下骗人
        val zh = stringsOf("src/main/res/values/strings.xml").getValue("jump_choice_empty_summary")
        val en = stringsOf("src/main/res/values-en/strings.xml").getValue("jump_choice_empty_summary")
        assertFalse(zh, Regex("""\d+ ?秒""").containsMatchIn(zh))
        assertFalse(en, Regex("""\d+ ?seconds?""").containsMatchIn(en))
        // 但要说清「过一会儿就没了」和「重新复制就能再来一次」
        assertTrue(zh, zh.contains("一小会儿") && zh.contains("重新复制"))
        assertTrue(en, en.contains("short while") && en.contains("Copy the link again"))
    }
}
