package io.github.hypercopy.ui.pages.home

import io.github.hypercopy.notify.AppNotificationChannels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 首页「通知权限」那一行：应用级开关之外还要看真会用到的那几条渠道。
 *
 * 只看总开关时，用户把「跳转提醒」那条渠道关掉，首页仍显示「已授权」——
 * 发送端却是按渠道判的，通知一条也出不来。
 *
 * 同一条道理漏在「目标应用被冻结」那条上更隐蔽：它没有设置开关，被关掉时发送端
 * 只能给一句瞬间消失的 Toast，说不清是哪条渠道被关，用户只剩「复制了没反应」这一个观感。
 */
class NotificationReadinessTest {

    @Test
    fun `用到的渠道按跳转 短信 邮箱 冻结提醒顺序给出`() {
        val ids = inUseNotificationChannels(
            jumpChannelId = AppNotificationChannels.JUMP_ISLAND,
            smsCodeEnabled = true,
            mailCodeEnabled = true,
        )
        assertEquals(
            listOf(
                AppNotificationChannels.JUMP_ISLAND,
                AppNotificationChannels.SMS_CODE,
                AppNotificationChannels.MAIL_CODE,
                AppNotificationChannels.FROZEN_TARGET,
            ),
            ids,
        )
    }

    @Test
    fun `不提醒且两个验证码都关着时只剩冻结提醒那条`() {
        val ids = inUseNotificationChannels(jumpChannelId = null, smsCodeEnabled = false, mailCodeEnabled = false)
        // 冻结提醒没有开关，命中被停用的目标就会发，所以它永远算在用；
        // 剩下三条都关着时，页面上不该因为它们报出任何东西
        assertEquals(listOf(AppNotificationChannels.FROZEN_TARGET), ids)
    }

    @Test
    fun `冻结提醒渠道被关也会被指认`() {
        // 发不出去时 FrozenTargetNotice 只能回一句 Toast，说不清是哪条渠道被关；
        // 首页不点名的话，用户只剩「复制了没反应」这一个观感
        assertEquals(
            AppNotificationChannels.FROZEN_TARGET,
            firstBlockedChannel(listOf(AppNotificationChannels.FROZEN_TARGET)) { CHANNEL_IMPORTANCE_NONE },
        )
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
