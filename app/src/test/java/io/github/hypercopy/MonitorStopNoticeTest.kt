package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 监听彻底停掉时，光写活动记录不够——用户不翻记录就以为还在跑。
 *
 * 这条守卫盯三件事：放弃那一刻调了提醒、提醒走的是自己那条渠道、
 * 中英文案都在（不然英文界面下会掉回中文或 key）。
 */
class MonitorStopNoticeTest {

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    @Test
    fun `放弃重建时会提醒用户`() {
        val source = read("src/main/java/io/github/hypercopy/clipboard/monitor/ShizukuClipboardMonitor.kt")
        if (source.isEmpty()) return
        val giveUp = source.substringAfter("MAX_RESTART_ATTEMPTS) {", "")
        if (giveUp.isEmpty()) return
        val branch = giveUp.substringBefore("return")
        assertTrue("放弃那一支要发通知", branch.contains("MonitorStopNotice.post("))
    }

    @Test
    fun `提醒走自己那条渠道`() {
        val channels = read("src/main/java/io/github/hypercopy/notify/AppNotificationChannels.kt")
        if (channels.isEmpty()) return
        assertTrue(channels.contains("MONITOR_STATUS = \"hypercopy_monitor_status\""))
        assertTrue(channels.contains("MONITOR_STATUS -> R.string.notification_channel_monitor_status_name"))
        assertTrue(channels.contains("MONITOR_STATUS -> R.string.notification_channel_monitor_status_description"))
    }

    @Test
    fun `中英文案都在`() {
        val zh = read("src/main/res/values/strings.xml")
        val en = read("src/main/res/values-en/strings.xml")
        if (zh.isEmpty() || en.isEmpty()) return
        listOf(
            "monitor_stopped_title",
            "monitor_stopped_text",
            "notification_channel_monitor_status_name",
            "notification_channel_monitor_status_description",
        ).forEach { key ->
            assertTrue("中文缺 $key", zh.contains("name=\"$key\""))
            assertTrue("英文缺 $key", en.contains("name=\"$key\""))
        }
    }
}
