package io.github.hypercopy.ui.pages.settings

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 设置页搜索是「按卡过滤」而不是「按段过滤」。
 *
 * 「验证码与邮件」这一屏并排放了两张卡：短信验证码（三十多行）和邮箱验证码（三行）。
 * 段关键词是两张卡的合集，只按段过滤的话，搜「邮箱」这一屏会命中，然后把三十多行短信设置
 * 原样铺下来——真正想看的那一行被推到屏幕外，等于没搜到。通用设置那四段从第一轮起就是
 * 各管各的，这一屏当时漏了，用户搜不到东西不会有任何报错，所以只能靠源码守卫钉住。
 */
class SettingsBlockCardGuardTest {

    private val dir = File("src/main/java/io/github/hypercopy/ui/pages/settings")

    private fun read(name: String): String =
        File(dir, name).takeIf { it.exists() }?.readText().orEmpty()

    /** 只留非注释行：注释里提到 `settingsSectionMatches(` 不算数。 */
    private fun codeOnly(source: String): String = source
        .lineSequence()
        .filterNot {
            val t = it.trimStart()
            t.startsWith("*") || t.startsWith("//") || t.startsWith("/*")
        }
        .joinToString("\n")

    @Test
    fun `验证码屏两张卡各自按自己的关键词过滤`() {
        val source = codeOnly(read("SettingsPageSections.kt"))
        if (source.isEmpty()) return
        val body = source.substringAfter("fun LazyListScope.settingsSmsSection(", "")
            .substringBefore("fun LazyListScope.settingsJumpSection(")
        assertTrue("settingsSmsSection 没解析到", body.isNotEmpty())
        assertTrue("没有 query 参数，搜索进不来", body.contains("query: String"))
        assertTrue("没有 lookup 参数", body.contains("lookup: (Int) -> String"))
        assertTrue("短信卡没按自己的关键词过滤", body.contains("settingsSectionMatches(SmsCardText, query, lookup)"))
        assertTrue("邮箱卡没按自己的关键词过滤", body.contains("settingsSectionMatches(MailCardText, query, lookup)"))
    }

    @Test
    fun `通用设置四段各自过滤不许退化`() {
        val source = codeOnly(read("SettingsPageSections.kt"))
        if (source.isEmpty()) return
        val body = source.substringAfter("fun LazyListScope.settingsGeneralSection(", "")
            .substringBefore("fun LazyListScope.settingsNotifySection(")
        val guards = Regex("settingsSectionMatches\\(").findAll(body).count()
        assertEquals("通用设置的四段守卫被合并了，搜一个词会铺一整屏", 4, guards)
    }

    @Test
    fun `设置页把搜索词传给了验证码屏`() {
        val source = codeOnly(read("SettingsPage.kt"))
        if (source.isEmpty()) return
        val body = source.substringAfter("SettingsBlock.Sms -> settingsSmsSection(", "").substringBefore("SettingsBlock.Jump ->")
        assertTrue("没传 query", body.contains("query = query"))
        assertTrue("没传 lookup", body.contains("lookup = lookup"))
    }
}
