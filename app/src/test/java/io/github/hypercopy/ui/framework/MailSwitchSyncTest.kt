package io.github.hypercopy.ui.framework

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 邮箱验证码的开关有两个能改的地方：设置列表那张卡、详情页顶上那张卡。
 *
 * 设置页里的开关状态来自 [AppSettingsState]，只在构造和整包导入后重读。详情页是另一个
 * Activity，改的是同一份 prefs，回来时主界面 resume 一次，如果不补读，列表卡片还停在
 * 「已开启」，和详情页刚说的「已关闭」打架。
 */
class MailSwitchSyncTest {

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    private val state by lazy { read("src/main/java/io/github/hypercopy/ui/framework/AppSettingsState.kt") }
    private val screen by lazy { read("src/main/java/io/github/hypercopy/ui/framework/AppScreen.kt") }
    private val activity by lazy {
        read("src/main/java/io/github/hypercopy/ui/activities/MailCodeActivity.kt")
    }

    @Test
    fun `只有一条键需要在别的页面改过之后重读`() {
        if (state.isEmpty()) return
        val start = state.indexOf("fun syncMailCodeEnabled()")
        assertTrue("要有一个只重读这一条键的入口", start >= 0)
        val body = state.substring(start).take(160)
        assertTrue("读的是磁盘上的值", body.contains("repository.readMailCodeEnabled()"))
        assertTrue("写回同一个状态", body.contains("mailCodeEnabled ="))
    }

    @Test
    fun `回前台时把它对齐`() {
        if (screen.isEmpty() || state.isEmpty()) return
        val resume = screen.indexOf("Lifecycle.Event.ON_RESUME")
        assertTrue("主界面要有一个 resume 观察者", resume >= 0)
        val block = screen.substring(resume).take(400)
        assertTrue(
            "resume 分支里要补读邮箱验证码开关，否则详情页关的那一下回来看不到",
            block.contains("settingsState.syncMailCodeEnabled()"),
        )
    }

    @Test
    fun `详情页确实是另一个写入口`() {
        if (activity.isEmpty()) return
        assertTrue(
            "详情页能改开关是这套同步存在的前提；哪天它不能改了，这段就可以删",
            activity.contains("setMailCodeEnabled(this@MailCodeActivity, enabled)"),
        )
    }
}
