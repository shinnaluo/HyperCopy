package io.github.hypercopy.ui.pages.settings

import io.github.hypercopy.R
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
        assertTrue(
            "段名单独命中没兜住：搜「验证码提取」会剩一行段名、底下空白",
            body.contains("settingsSectionNameHit(SettingsSmsTitleKeywords, query, lookup)"),
        )
        // 段名的放宽只到段这一层：搜「邮箱」时段名不命中，邮箱卡之外的短信卡照旧被挡掉
        assertTrue("两张卡里只有邮箱卡该带段名兜底", !body.contains("settingsSectionNameHit(MailCardText"))
    }

    @Test
    fun `通用设置四段各自过滤不许退化`() {
        val source = codeOnly(read("SettingsPageSections.kt"))
        if (source.isEmpty()) return
        val body = source.substringAfter("fun LazyListScope.settingsGeneralSection(", "")
            .substringBefore("fun LazyListScope.settingsNotifySection(")
        for (keywords in listOf(
            "SettingsNotifyKeywords",
            "SettingsAppearanceKeywords",
            "SettingsMaintenanceKeywords",
            "SettingsBackupKeywords",
        )) {
            assertTrue("$keywords 那一段的搜索守卫不见了", body.contains("shows($keywords)"))
        }
        val guards = Regex("settingsSectionMatches\\(").findAll(body).count()
        assertEquals("四段守卫被合并成一处，搜一个词会铺一整屏", 1, guards)
        assertTrue(
            "段名单独命中没兜住：搜「通用设置」会剩一行段名、底下空白",
            body.contains("settingsSectionNameHit(SettingsGeneralTitleKeywords, query, lookup)"),
        )
    }

    @Test
    fun `段名命中算整段命中，卡文案命中不算`() {
        val general = R.string.settings_section_general
        val lookup: (Int) -> String = { if (it == general) "通用设置" else "别的文案" }
        assertTrue(settingsSectionNameHit(SettingsGeneralTitleKeywords, "通用设置", lookup))
        assertTrue("前后空格要去掉", settingsSectionNameHit(SettingsGeneralTitleKeywords, "  通用设置 ", lookup))
        assertTrue(
            "空搜索不该当成「整段命中」，否则分段模式会把三块全铺出来",
            !settingsSectionNameHit(SettingsGeneralTitleKeywords, "", lookup),
        )
        assertTrue(
            "卡文案命中不等于段名命中",
            !settingsSectionNameHit(SettingsGeneralTitleKeywords, "别的文案", lookup),
        )
    }

    @Test
    fun `段名里的字确实不出现在该段的卡文案里`() {
        val source = File("src/main/res/values/strings.xml").takeIf { it.exists() }?.readText().orEmpty()
        if (source.isEmpty()) return
        val strings = Regex("<string name=\"([^\"]+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
            .findAll(source)
            .associate { it.groupValues[1] to it.groupValues[2] }
        val section = strings["settings_section_general"].orEmpty()
        assertTrue("段名没读到", section.isNotEmpty())
        val cardKeys = listOf(
            "settings_section_notify",
            "settings_section_appearance",
            "settings_section_maintenance",
            "settings_section_backup",
        )
        val hit = cardKeys.filter { key -> strings[key].orEmpty().contains(section, ignoreCase = true) }
        assertTrue(
            "「$section」已经出现在 $hit 的文案里，段名兜底这层可以撤了",
            hit.isEmpty(),
        )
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
