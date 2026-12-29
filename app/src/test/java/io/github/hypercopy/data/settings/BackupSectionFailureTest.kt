package io.github.hypercopy.data.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「这一段到底恢复进没进来」的判定（[sectionFailed]）。
 *
 * 记录、跳转历史、邮箱词表这些附加数据整份 runCatching 兜着，坏了也只是恢复 0 条，
 * 主文案照样说「已恢复」——用户要到换机后打开记录页才发现是空的。这条判定把
 * 「本来就没有」和「有内容却没进来」分开，提示里才能补一句。
 */
class BackupSectionFailureTest {

    @Test
    fun `有内容却一条都没进来才算坏`() {
        assertTrue(sectionFailed(present = true, expected = 12, restored = 0))
        assertTrue(sectionFailed(present = true, expected = 1, restored = 0))
    }

    @Test
    fun `有内容也恢复进来了就不算坏`() {
        assertFalse(sectionFailed(present = true, expected = 12, restored = 12))
        // 部分进来（比如坏了几条）同样不算整段失败，至少数据不是空的
        assertFalse(sectionFailed(present = true, expected = 12, restored = 3))
    }

    @Test
    fun `老备份压根没这一段就不该报坏`() {
        assertFalse(sectionFailed(present = false, expected = 0, restored = 0))
    }

    @Test
    fun `备份那一刻本来就是空的段不算坏`() {
        // 段在，但里面是空数组：用户那时确实一条记录都没有，恢复 0 条是正确结果
        assertFalse(sectionFailed(present = true, expected = 0, restored = 0))
    }

    @Test
    fun `恢复界面确实会把失败段数说给用户`() {
        val source = java.io.File("src/main/java/io/github/hypercopy/ui/pages/settings/SettingsBackupFlow.kt")
        assertTrue("找不到 SettingsBackupFlow.kt", source.exists())
        val text = source.readText()
        assertTrue(
            "restore 结果里的 failedSections 没被用上，等于白算",
            text.contains("result.failedSections") &&
                text.contains("R.string.settings_backup_import_sections_failed"),
        )
    }

    @Test
    fun `导入侧真的会统计失败段数`() {
        val text = java.io.File("src/main/java/io/github/hypercopy/data/settings/FullBackup.kt").readText()
        val body = text.substringAfter("fun import(context: Context, text: String)").substringBefore("internal fun sectionFailed")
        assertTrue("import 没统计失败段", body.contains("failedSections = failedSections"))
        // 六段附加数据都得参与判定，少一段就会出现「坏了也不吭声」
        listOf("ignored", "smsPacks", "block", "events", "history", "mailHints", "cloudVersions").forEach { section ->
            assertTrue("$section 段没参与失败判定", body.contains("""sectionFailed(root.has("$section")"""))
        }
        // 分组段同理：带着组却没恢复进来，也要算一段
        assertTrue("分组段没参与失败判定", body.contains("groupsFailed,"))
    }

    @Test
    fun `带着分组却没恢复进来才算分组段坏了`() {
        assertTrue(groupsSectionFailed(present = true, inBackup = 6, restored = false))
        assertFalse(groupsSectionFailed(present = true, inBackup = 6, restored = true))
        // 老备份压根没有分组段：是「本来就没有」，不是坏了
        assertFalse(groupsSectionFailed(present = false, inBackup = 0, restored = false))
        // 段在、备份那一刻分组表就是空的：同理不算坏
        assertFalse(groupsSectionFailed(present = true, inBackup = 0, restored = false))
    }

    @Test
    fun `分组恢复失败不再套备份没带分组那句`() {
        val flow = java.io.File("src/main/java/io/github/hypercopy/ui/pages/settings/SettingsBackupFlow.kt")
            .readText()
        assertTrue(
            "分组段坏了还在用「备份不含分组」的文案，说的不是事实",
            flow.contains("result.groupsRestored || result.groupsFailed") &&
                flow.contains("R.string.settings_backup_import_groups_failed"),
        )
        val zh = java.io.File("src/main/res/values/strings.xml").readText()
        val en = java.io.File("src/main/res/values-en/strings.xml").readText()
        listOf(zh, en).forEach { res ->
            assertTrue("缺 settings_backup_import_groups_failed", res.contains("settings_backup_import_groups_failed"))
        }
    }
}
