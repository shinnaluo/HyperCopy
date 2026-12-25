package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 导出中心那句说明必须把整机备份里真正会写进去的东西都点出来。
 *
 * 原来只写了「设置、规则、分组 + 云规则名册 + 短信包账本」，而 `FullBackup.build` 实际还往里塞
 * `block`（短信拦截黑白名单）、`events`（跳转/验证码/短信/通知记录）、`history`（跳转历史）、
 * `mailHints`（邮箱关键词）、`cloudVersions`（每条云规则装到哪一版）。
 *
 * 这里面 `events` 带的是验证码和短信记录的原文片段：用户看到一个「含设置、规则、分组」的说明，
 * 很可能把导出的 json 直接发给别人或丢进云盘。说明漏项不只是不准确，是把这类内容藏在用户预期之外。
 *
 * 这条断言把「备份段」和「说明文案」钉在一起：以后谁再加一个段而不同步那句说明，就会红。
 */
class ExportSummaryCoversBackupSectionsTest {

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    private fun backupSource(): String =
        read("src/main/java/io/github/hypercopy/data/settings/FullBackup.kt")

    /** export() 里真正写进文件的顶层段名。 */
    private fun writtenSections(): Set<String> {
        val source = backupSource()
        if (source.isEmpty()) return emptySet()
        val build = source.substringAfter("fun export(", "").substringBefore("fun import(", "")
        return Regex("\\.put\\(\"([A-Za-z_]+)\"").findAll(build).map { it.groupValues[1] }.toSet()
    }

    @Test
    fun `说明文案覆盖每一个备份段`() {
        val sections = writtenSections()
        assertTrue("没解析到 FullBackup.export 的段名", sections.size >= 8)

        // 段名 -> (中文里必须出现的词, 英文里必须出现的词)
        val expected = mapOf(
            "prefs" to ("设置" to "settings"),
            "rules" to ("规则" to "rules"),
            "groups" to ("分组" to "groups"),
            "ignored" to ("云规则名册" to "cloud rule roster"),
            "smsPacks" to ("短信包" to "SMS packs"),
            "block" to ("拦截" to "block"),
            "events" to ("记录" to "records"),
            "history" to ("跳转" to "jumps"),
            "mailHints" to ("邮箱" to "mail"),
            "cloudVersions" to ("云端规则版本" to "cloud rule versions"),
        )
        val zh = read("src/main/res/values/strings.xml")
            .substringAfter("<string name=\"export_center_summary\">")
            .substringBefore("</string>")
        val en = read("src/main/res/values-en/strings.xml")
            .substringAfter("<string name=\"export_center_summary\">")
            .substringBefore("</string>")
        assertTrue("没取到 export_center_summary 中文文案", zh.isNotBlank())
        assertTrue("没取到 export_center_summary 英文文案", en.isNotBlank())

        expected.forEach { (section, words) ->
            if (section !in sections) return@forEach
            assertTrue("中文说明漏了 $section", zh.contains(words.first))
            assertTrue("英文说明漏了 $section", en.contains(words.second))
        }
    }

    @Test
    fun `记录段带的是真实内容而不是空壳`() {
        val source = backupSource()
        if (source.isEmpty()) return
        // events 来自 EventLogRepository.read，history 来自 JumpHistoryRepository：不是常量空数组
        assertTrue(source.contains("EventLogRepository"))
        assertTrue(source.contains("JumpHistoryRepository"))
    }
}
