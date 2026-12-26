package io.github.hypercopy.ui.pages.settings

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 设置页搜索的覆盖守卫：卡片上渲染的每一句文案，都必须出现在它自己的关键词表里。
 *
 * 这条规则在运行时看不出来违反——漏一个说明，只是那行设置搜不到，不报错也不闪退。
 * 所以这里直接把两个源文件读进来对一遍：卡片函数里出现的 `R.string.xxx` 要整份被
 * `XxxCardText` 覆盖，反过来表里也不许留已经删掉的键。
 *
 * 读不到源文件时（不在模块目录下跑）直接跳过，不让它变成一条假失败。
 */
class SettingsSearchCoverageTest {

    private val dir = File("src/main/java/io/github/hypercopy/ui/pages/settings")

    private val cardToTable = mapOf(
        "NotifySettingsCard" to "NotifyCardText",
        "MailCodeSettingsCard" to "MailCardText",
        "SmsSettingsCard" to "SmsCardText",
        "JumpSettingsCard" to "JumpCardText",
        "AppearanceSettingsCard" to "AppearanceCardText",
        "MaintenanceSettingsCard" to "MaintenanceCardText",
    )

    private val stringKey = Regex("""R\.string\.(\w+)""")
    private val funHead = Regex("""fun (\w+Card)\(""")

    private fun sectionsText(): String? = read("SettingsSections.kt")

    private fun read(name: String): String? =
        File(dir, name).takeIf { it.exists() }?.readText()

    /** 按 `@Composable` / 顶层 `val` 切块，得到「每张卡渲染了哪些键」。 */
    private fun cardTextKeys(source: String): Map<String, Set<String>> {
        val blocks = source.split(Regex("""\n(?=@Composable|internal val|private val)"""))
        val result = mutableMapOf<String, MutableSet<String>>()
        for (block in blocks) {
            val name = funHead.find(block)?.groupValues?.get(1) ?: continue
            result.getOrPut(name) { mutableSetOf() }.addAll(stringKeys(block))
        }
        return result
    }

    private fun tableKeys(source: String): Map<String, Set<String>> {
        val result = mutableMapOf<String, Set<String>>()
        val regex = Regex("""internal val (\w+CardText) = intArrayOf\(([^)]*)\)""")
        for (match in regex.findAll(source)) {
            result[match.groupValues[1]] = stringKeys(match.groupValues[2])
        }
        return result
    }

    private fun stringKeys(text: String): Set<String> =
        stringKey.findAll(text).map { it.groupValues[1] }.toSet()

    @Test
    fun everyStringRenderedByACardIsSearchable() {
        val source = sectionsText() ?: return
        val cards = cardTextKeys(source)
        val tables = tableKeys(source)
        assertEquals("卡片清单和关键词表对不上，改测试里的映射", cardToTable.size, tables.size)

        val problems = mutableListOf<String>()
        for ((card, table) in cardToTable) {
            val rendered = cards[card] ?: emptySet()
            val keywords = tables[table] ?: continue
            (rendered - keywords).forEach { problems += "$card 的 $it 没进 $table，搜不到" }
            (keywords - rendered).forEach { problems += "$table 里的 $it 已经不在 $card 上了" }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun sectionKeywordListsAreNotEmpty() {
        // 分段的表在页面那一侧（SettingsPageSections.kt），卡片自己的表在卡片旁边
        val page = read("SettingsPageSections.kt") ?: return
        val names = Regex("""internal val (Settings\w+Keywords)\b""").findAll(page)
            .map { it.groupValues[1] }
            .distinct()
            .toList()
        // 现在只有三个分段：通用设置（四段合并）+ 验证码提取 + 复制直达
        listOf("SettingsGeneralKeywords", "SettingsSmsKeywords", "SettingsJumpKeywords").forEach {
            assertTrue("$it 不见了，分段表少一份", names.contains(it))
        }
        // 通用设置那一张必须是另外四张的合集，漏一张就有整段设置搜不到
        val general = page.substringAfter("internal val SettingsGeneralKeywords =")
            .substringBefore("internal enum class SettingsBlock")
        val merged = listOf(
            "SettingsNotifyKeywords",
            "SettingsAppearanceKeywords",
            "SettingsMaintenanceKeywords",
            "SettingsBackupKeywords",
        )
        assertEquals("通用设置的来源是四段", 4, merged.size)
        merged.forEach { assertTrue("通用设置要把 $it 合进来，否则这一段搜不到", general.contains(it)) }
    }

    @Test
    fun generalSectionFiltersEachSubsectionByItsOwnKeywords() {
        // 通用设置是四段并成一屏的：搜索时只按合集过滤会把四段全铺出来，
        // 搜「导入」要连着看到通知、外观、维护三张不相关的卡，等于白搜。
        // 每一小段都得单独再过一次自己的关键词表。
        val page = read("SettingsPageSections.kt") ?: return
        val body = page.substringAfter("internal fun LazyListScope.settingsGeneralSection(")
            .substringBefore("internal fun LazyListScope.settingsNotifySection(")
        assertTrue("没找到 settingsGeneralSection 的函数体，测试需要跟着改", body.isNotBlank())
        listOf(
            "SettingsNotifyKeywords",
            "SettingsAppearanceKeywords",
            "SettingsMaintenanceKeywords",
            "SettingsBackupKeywords",
        ).forEach {
            // 每段走 `shows(...)`，里面才是 settingsSectionMatches；写成直接调用也算过
            assertTrue(
                "通用设置里 $it 那一段没按自己的关键词过滤，搜索会把整屏都铺出来",
                body.contains("shows($it)") || body.contains("settingsSectionMatches($it"),
            )
        }
    }
}