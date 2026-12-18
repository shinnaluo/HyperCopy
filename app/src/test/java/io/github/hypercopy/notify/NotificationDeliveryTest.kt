package io.github.hypercopy.notify

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 通知「能不能真出现在用户眼前」与「三条路都断了怎么办」。
 *
 * 只看运行时权限是不够的：用户把整个 App 的通知关掉、或者只关掉某一条渠道时，
 * 权限依旧是「已允许」，`notify()` 也照样成功，只是系统把通知直接丢掉。
 */
class NotificationDeliveryTest {

    @Test
    fun `权限 应用开关 渠道 三者都正常才发得出去`() {
        assertTrue(canDeliverNotification(true, true, 4))
        assertTrue(canDeliverNotification(true, true, null))
    }

    @Test
    fun `任一项不成立就发不出去`() {
        assertFalse(canDeliverNotification(false, true, 4))
        assertFalse(canDeliverNotification(true, false, 4))
        assertFalse(canDeliverNotification(true, true, 0))
    }

    @Test
    fun `填进去了就不用兜底`() {
        assertFalse(shouldFallbackToClipboard(filled = true, clipboardWritten = false, notificationDeliverable = false))
    }

    @Test
    fun `已经写过剪贴板就不重复写`() {
        assertFalse(shouldFallbackToClipboard(filled = false, clipboardWritten = true, notificationDeliverable = false))
    }

    @Test
    fun `通知发得出去时不越权写剪贴板`() {
        assertFalse(shouldFallbackToClipboard(filled = false, clipboardWritten = false, notificationDeliverable = true))
    }

    @Test
    fun `三条路都断了才写剪贴板`() {
        assertTrue(shouldFallbackToClipboard(filled = false, clipboardWritten = false, notificationDeliverable = false))
    }
}
