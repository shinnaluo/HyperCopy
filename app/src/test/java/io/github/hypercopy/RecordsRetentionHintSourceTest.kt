package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 记录页那句「留多久、最多几条」必须把每一类都说到。
 *
 * 通知记录是独立的一组（[io.github.hypercopy.data.events.LimitGroup.Notice]）：同样是 3 天保留，
 * 但名额是 300 条，和跳转的 100 条、短信的 200 条都不一样。文案只写两类时，用户看到的
 * 「两类的规矩」和代码里跑的三类规矩对不上——通知攒到 300 条后被裁掉，页面上找不到任何
 * 说明来解释它为什么开始消失。
 */
class RecordsRetentionHintSourceTest {

    private fun resource(path: String): String =
        File("src/main/res/$path").takeIf { it.exists() }?.readText().orEmpty()

    private fun source(path: String): String =
        File("src/main/java/io/github/hypercopy/$path").takeIf { it.exists() }?.readText().orEmpty()

    private val zh = resource("values/strings.xml")
    private val en = resource("values-en/strings.xml")
    private val repo = source("data/events/EventLogRepository.kt")

    @Test
    fun `三组名额与代码里的常量一致`() {
        listOf("MAX_ENTRIES = 100", "MAX_SMS_CODES = 30", "MAX_SMS_MESSAGES = 200", "MAX_NOTICES = 300")
            .forEach { assertTrue("EventLogRepository 缺少约束：$it", repo.contains(it)) }
    }

    @Test
    fun `文案里三类都写到`() {
        val zhHint = zh.lineSequence().firstOrNull { it.contains("name=\"events_retention_hint\"") }.orEmpty()
        val enHint = en.lineSequence().firstOrNull { it.contains("name=\"events_retention_hint\"") }.orEmpty()
        assertTrue("中文文案缺通知这一组", zhHint.contains("通知") && zhHint.contains("300"))
        assertTrue("英文文案缺通知这一组", enHint.contains("notices") && enHint.contains("300"))
        // 短信那组是另一种保留期，不能被顺手改掉
        assertTrue("中文文案丢了短信 7 天", zhHint.contains("短信留 7 天"))
        assertTrue("英文文案丢了短信 7 天", enHint.contains("7 days"))
    }
}
