package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 冷启动时不该在主线程上等 binder。
 *
 * `App.onCreate` 以前在主线程上直接排 IMAP 闹钟：`setAndAllowWhileIdle` 是一次到
 * AlarmManagerService 的 binder 调用，排晚几十毫秒对「下一次检查」毫无影响，
 * 却正好压在最敏感的启动路径上。分享进来的文件读取以前每次 `new` 一个裸线程，
 * 连着开几个文件就是几个线程同时读、谁后回来谁覆盖。
 */
class ColdStartOffMainTest {

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    @Test
    fun `启动时的闹钟排在后台`() {
        val app = read("src/main/java/io/github/hypercopy/App.kt")
        if (app.isEmpty()) return
        val onCreate = app.substringAfter("override fun onCreate()", "")
            .substringBefore("private fun installCrashLogger", "")
        if (onCreate.isEmpty()) return
        val launchBlock = onCreate.substringAfter("AppIoScope.launch {", "")
        assertTrue("闹钟重排应放进后台块", launchBlock.contains("MailCodePoller.schedule("))
        assertFalse("主线程那一段不该再直接调它", onCreate.substringBefore("AppIoScope.launch").contains("MailCodePoller.schedule("))
    }

    @Test
    fun `绑定服务时同步日志级别不在主线程`() {
        val app = read("src/main/java/io/github/hypercopy/App.kt")
        if (app.isEmpty()) return
        val bind = app.substringAfter("override fun onServiceBind", "")
            .substringBefore("override fun onServiceDied", "")
        if (bind.isEmpty()) return
        assertTrue("同步应放进后台块", bind.substringAfter("AppIoScope.launch").contains("syncLogLevelToLsposed("))
        assertFalse("主线程那一段不该再直接调它", bind.substringBefore("AppIoScope.launch").contains("syncLogLevelToLsposed("))
    }

    @Test
    fun `分享文本读取不再裸起线程`() {
        val activity = read("src/main/java/io/github/hypercopy/ui/framework/MainActivity.kt")
        if (activity.isEmpty()) return
        assertFalse("不该再出现裸线程", activity.contains("thread {"))
        assertTrue("应走 AppIoScope", activity.contains("AppIoScope.launch"))
    }
}
