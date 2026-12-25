package io.github.hypercopy.sms

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 验证码到期清理到底在哪一侧比对内容。
 *
 * 这条清理原先在自己进程里读剪贴板做判断。看着没问题，实际一次都不会生效：验证码到点时
 * 用户几乎不可能停在 HyperCopy 里，而 Android 10 起后台应用读剪贴板一律拿到 null，
 * null 和验证码当然不相等，`shouldClear` 恒为 false，于是什么都不清。
 *
 * 所以这里钉两件事：一是必须先交给 system_server 比对（同「跳转后清空剪贴板」那条路），
 * 二是退回本进程时读不到就不许清——「读不到」和「内容不对」是两件不同的事，前者绝不能
 * 变成「那就清掉」，那会误删用户后来复制的东西。
 */
class SmsCodeExpiryClipboardPathTest {

    private fun expirySource(): String {
        val file = File("src/main/java/io/github/hypercopy/sms/SmsCodeClipboardExpiry.kt")
        return if (file.exists()) file.readText() else ""
    }

    @Test
    fun comparesInSystemServerBeforeTouchingLocalRead() {
        val source = expirySource()
        if (source.isEmpty()) return
        val lsposed = source.indexOf("clearByLsposed")
        val localRead = source.indexOf("AppClipboard.read")
        assertTrue("到期清理必须走 system_server 比对，否则后台读不到剪贴板就永远不清", lsposed >= 0)
        assertTrue("本进程读取只能作为 system_server 够不着时的兜底，必须排在它后面", localRead > lsposed)
    }

    @Test
    fun waitsOffTheMainThread() {
        val source = expirySource()
        if (source.isEmpty()) return
        assertTrue(
            "等有序广播回执最多 500ms，放主线程会卡界面：要用自己的 HandlerThread",
            source.contains("HandlerThread"),
        )
        assertFalse(
            "不要再回到主线程 Handler 上做剪贴板比对",
            source.contains("Looper.getMainLooper()"),
        )
    }

    @Test
    fun unreadableClipboardIsNeverCleared() {
        // current == null 就是「后台读不到」，不是「内容已变」；两种情况都只能不动
        assertFalse(SmsCodeClipboardExpiry.shouldClear(null, "123456"))
        assertFalse(SmsCodeClipboardExpiry.shouldClear("", "123456"))
        assertTrue(SmsCodeClipboardExpiry.shouldClear("123456", "123456"))
    }
}
