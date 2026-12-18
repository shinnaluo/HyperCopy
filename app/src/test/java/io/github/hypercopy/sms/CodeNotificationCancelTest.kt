package io.github.hypercopy.sms

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 填入成功后该不该撤那条验证码通知。
 *
 * 通知只有一个 id（短信、邮件共用），所以「填进去了」不等于「通知上挂的就是这条」。
 * 以前无条件撤：两个站点几秒内各发一条码，B 填进去，被撤掉的却是还没用的 A。
 */
class CodeNotificationCancelTest {

    @Test
    fun `挂的就是这条码 撤掉`() {
        assertTrue(shouldCancelPostedNotification("482913", "482913"))
    }

    @Test
    fun `挂的是另一条码 留着`() {
        assertFalse(shouldCancelPostedNotification("123456", "482913"))
    }

    @Test
    fun `没有通知在挂 什么都不做`() {
        assertFalse(shouldCancelPostedNotification("", "482913"))
    }

    @Test
    fun `码为空不撤`() {
        assertFalse(shouldCancelPostedNotification("482913", ""))
    }
}
