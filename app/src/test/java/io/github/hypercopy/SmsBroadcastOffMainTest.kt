package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 短信广播的主线程不该碰磁盘。
 *
 * `SmsCodeReceiver.onReceive` 是清单里静态注册的接收器，跑在主线程上。它原来在
 * `goAsync()` 之前先问一句 `SmsIntake.wanted(context)`「这两个功能开没开」——而 `wanted()`
 * 读的是拦截配置（`hypercopy_sms_block.json` 整份读文本 + `JSONObject` 解析，
 * `AtomicWrite.read` 解析不出来还要退 `.bak` 再读一遍）外加一次 prefs。
 *
 * 结果就是这条链上唯一真正碰磁盘的动作留在了主线程，而紧接着的 PDU 解析（纯 CPU、还带
 * 长短信拼接循环）反倒被挪进了子线程。每来一条短信（含每条验证码短信）都要在主线程上
 * 走一次文件读取，收得密集时正是界面最容易卡的时候。
 */
class SmsBroadcastOffMainTest {

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    private val receiver = read("src/main/java/io/github/hypercopy/sms/SmsCodeReceiver.kt")
    private val intake = read("src/main/java/io/github/hypercopy/sms/SmsIntake.kt")

    @Test
    fun `总开关判断跑在子线程里`() {
        if (receiver.isEmpty() || intake.isEmpty()) return
        val onReceive = receiver.substringAfter("class SmsCodeReceiver", "")
            .substringAfter("override fun onReceive", "")
            .substringBefore("private companion object", "")
        assertTrue("没找到 onReceive", onReceive.isNotEmpty())

        val goAsyncAt = onReceive.indexOf("goAsync()")
        val wantedAt = onReceive.indexOf("SmsIntake.wanted(")
        val threadAt = onReceive.indexOf("Thread {")
        assertTrue("onReceive 里应该先拿 goAsync", goAsyncAt >= 0)
        assertTrue("onReceive 里应该调 SmsIntake.wanted", wantedAt >= 0)
        assertTrue("wanted 必须在 goAsync 之后", goAsyncAt < wantedAt)
        assertTrue("wanted 必须在线程块里，不能留在广播主线程", threadAt in 0 until wantedAt)
    }

    @Test
    fun `这个判断确实会读盘`() {
        if (intake.isEmpty()) return
        val wanted = intake.substringAfter("fun wanted(context: Context)", "")
            .substringBefore("\n}\n", "")
        assertTrue("wanted 会读拦截配置", wanted.contains("SmsBlockRepository(context).read()"))
        assertTrue("wanted 会读验证码开关", wanted.contains("readSmsCodeEnabled()"))
    }
}
