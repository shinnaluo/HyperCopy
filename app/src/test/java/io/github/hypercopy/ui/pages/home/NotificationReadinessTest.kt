package io.github.hypercopy.ui.pages.home

import io.github.hypercopy.notify.AppNotificationChannels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 首页「通知权限」那一行：应用级开关之外还要看真会用到的那几条渠道。
 *
 * 只看总开关时，用户把「跳转提醒」那条渠道关掉，首页仍显示「已授权」——
 * 发送端却是按渠道判的，通知一条也出不来。
 */
class NotificationReadinessTest {

    @Test
    fun `用到的渠道按跳转 短信 邮箱顺序给出`() {
        val ids = inUseNotificationChannels(
            jumpChannelId = AppNotificationChannels.JUMP_ISLAND,
            smsCodeEnabled = true,
            mailCodeEnabled = true,
        )
        assertEquals(
            listOf(AppNotificationChannels.JUMP_ISLAND, AppNotificationChannels.SMS_CODE, AppNotificationChannels.MAIL_CODE),
            ids,
        )
    }

    @Test
    fun `不提醒且两个验证码都关着时没有渠道要查`() {
        val ids = inUseNotificationChannels(jumpChannelId = null, smsCodeEnabled = false, mailCodeEnabled = false)
        // 空列表等于「没有要查的渠道」，首页不会因为一条陈旧的渠道状态报警
        assertTrue(ids.isEmpty())
    }

    @Test
    fun `关掉的那条渠道被认出来`() {
        val importance = mapOf(
            AppNotificationChannels.JUMP_LIVE to 3,
            AppNotificationChannels.SMS_CODE to CHANNEL_IMPORTANCE_NONE,
        )
        assertEquals(
            AppNotificationChannels.SMS_CODE,
            firstBlockedChannel(listOf(AppNotificationChannels.JUMP_LIVE, AppNotificationChannels.SMS_CODE)) { importance[it] },
        )
    }

    @Test
    fun `渠道还没建过不算被关`() {
        // getNotificationChannel 对没建过的渠道返回 null：默认建出来是高重要性，不该在首页报警
        assertNull(firstBlockedChannel(listOf(AppNotificationChannels.JUMP_NORMAL)) { null })
    }

    @Test
    fun `都没被关时返回空`() {
        assertNull(
            firstBlockedChannel(
                listOf(AppNotificationChannels.SMS_CODE, AppNotificationChannels.MAIL_CODE),
            ) { 4 },
        )
    }

    @Test
    fun `渠道被静音但没关闭不算关`() {
        // IMPORTANCE_LOW 只是不出声，通知照样落在通知栏里，不能说它「发不出去」
        assertNull(firstBlockedChannel(listOf(AppNotificationChannels.SMS_CODE)) { 2 })
    }
}
