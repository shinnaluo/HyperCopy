package io.github.hypercopy.notify

import io.github.hypercopy.data.settings.JumpNotificationMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 跳转提醒方式与通知渠道的对应关系。
 *
 * 这里以前是「按字符串比对，剩下的全当实时通知」：`none`、空串、写错的值都会落到
 * 实时渠道上——用户明明选了「不提醒」，却还给实时渠道建渠道、往里发通知。
 * 现在按枚举穷举，这份测试钉住四条对应关系，顺带保证「不提醒」没有渠道。
 */
class AppNotificationChannelsTest {

    @Test
    fun `四种提醒方式各自落到自己的渠道`() {
        assertEquals(AppNotificationChannels.JUMP_NORMAL, AppNotificationChannels.idForJumpMode(JumpNotificationMode.Normal))
        assertEquals(AppNotificationChannels.JUMP_LIVE, AppNotificationChannels.idForJumpMode(JumpNotificationMode.Live))
        assertEquals(AppNotificationChannels.JUMP_ISLAND, AppNotificationChannels.idForJumpMode(JumpNotificationMode.MiuiIsland))
    }

    @Test
    fun `不提醒和复制直达都没有自己的渠道`() {
        assertNull(AppNotificationChannels.idForJumpMode(JumpNotificationMode.None))
        // 复制直达的气泡由系统弹，模块这边一条通知都不发，建渠道只会多出一条永远空的设置项
        assertNull(AppNotificationChannels.idForJumpMode(JumpNotificationMode.MiuiDirect))
    }

    @Test
    fun `每种提醒方式一个渠道、互不重复`() {
        val ids = JumpNotificationMode.entries.mapNotNull { AppNotificationChannels.idForJumpMode(it) }
        // 两类没有渠道：不提醒、复制直达（气泡归系统）
        assertEquals(JumpNotificationMode.entries.size - 2, ids.size)
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.none { it.isBlank() })
        // 跟短信/邮箱/前台服务也得分得开，否则渠道会被别的通知借用
        val others = setOf(
            AppNotificationChannels.SMS_CODE,
            AppNotificationChannels.MAIL_CODE,
            AppNotificationChannels.FOREGROUND_SERVICE,
        )
        assertTrue(ids.none { it in others })
    }
}
