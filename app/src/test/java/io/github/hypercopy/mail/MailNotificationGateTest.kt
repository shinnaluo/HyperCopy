package io.github.hypercopy.mail

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 全机通知的回调里，先看总开关，再看包名。
 *
 * 以前是先 `MailPackages.labelFor` 判包名——它自己要建设置仓库、读一次追加包名、切一遍字符串——
 * 然后把总开关放在后面。开关关着的用户（大多数人）每来一条通知都白做这一整套。
 */
class MailNotificationGateTest {

    private fun listenerSource(): String? {
        val file = File("src/main/java/io/github/hypercopy/mail/MailCodeNotificationListener.kt")
        if (!file.exists()) return null
        return file.readText()
    }

    private fun packagesSource(): String? {
        val file = File("src/main/java/io/github/hypercopy/mail/MailPackages.kt")
        if (!file.exists()) return null
        return file.readText()
    }

    @Test
    fun `先判总开关再判包名`() {
        val text = listenerSource() ?: return
        val start = text.indexOf("override fun onNotificationPosted")
        val end = text.indexOf("private fun tryImageThenPoll")
        assertTrue("找不到 onNotificationPosted", start >= 0)
        assertTrue("找不到 tryImageThenPoll", end > start)
        val body = text.substring(start, end)
        val gate = body.indexOf("readMailCodeEnabled")
        val label = body.indexOf("MailPackages.labelFor")
        assertTrue("总开关应当先判", gate in 0 until label)
    }

    @Test
    fun `通知回调里只建设置仓库一次`() {
        val text = listenerSource() ?: return
        val start = text.indexOf("override fun onNotificationPosted")
        val end = text.indexOf("private fun tryImageThenPoll")
        assertTrue(start >= 0 && end > start)
        val body = text.substring(start, end)
        assertEquals("SettingsRepository(this)", 1, Regex("SettingsRepository\\(this\\)").findAll(body).count())
    }

    @Test
    fun `labelFor 不再自己去读设置`() {
        val text = packagesSource() ?: return
        assertTrue("追加包名应当由调用方传进来", text.contains("extraRaw: String?"))
        assertTrue("白名单不该再抓设置", !text.contains("SettingsRepository"))
    }
}
