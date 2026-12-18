package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 接收器里的后台活儿统一交给 AppIoScope。
 *
 * 这两处原来都是 `Thread { … }.start()`：验证码通知按钮那条是「用户点完正在等结果」，
 * 建线程的时间直接摊进等待；邮件闹钟每响一次起一个线程，IMAP 要跑好几秒，闹钟密集时
 * 线程数跟着涨。全 App 其它后台任务都走 AppIoScope，这里没有理由例外。
 */
class ReceiverBackgroundDispatchTest {

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    private val receivers = listOf(
        "src/main/java/io/github/hypercopy/sms/SmsCodeFillReceiver.kt",
        "src/main/java/io/github/hypercopy/mail/MailCodePollReceiver.kt",
    )

    @Test
    fun `接收器不再裸起线程`() {
        for (path in receivers) {
            val source = read(path)
            if (source.isEmpty()) continue
            assertFalse("$path 还在 new Thread", source.contains("Thread {"))
            assertFalse("$path 还在 new Thread(", source.contains("}, \"HyperCopy-MailPollAlarm\").start()"))
            assertTrue("$path 应走 AppIoScope", source.contains("AppIoScope.launch"))
        }
    }

    @Test
    fun `goAsync 的牌一定会还`() {
        for (path in receivers) {
            val source = read(path)
            if (source.isEmpty()) continue
            assertTrue("$path 必须 goAsync", source.contains("goAsync()"))
            assertTrue("$path 必须在 finally 里 finish", source.contains("pending.finish()"))
        }
    }
}
