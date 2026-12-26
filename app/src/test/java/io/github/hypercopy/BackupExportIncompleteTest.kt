package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 导出「成了」和导出「齐了」是两件事。
 *
 * `FullBackup.export` 里每一段都是 `runCatching{}.getOrNull()`，读不出来就把 null 换成空对象
 * 照样写进文件——文件是合法 JSON，`exportBackup` 也照报「设置已导出」。用户拿着这份备份换机，
 * 导进去才发现规则/记录是空的，那时候原机往往已经不在了。
 *
 * 这一轮把失败段名从 `export` 带出来（[io.github.hypercopy.data.settings.FullBackup.ExportResult]），
 * 由 `SettingsBackupFlow.exportBackup` 分三种收尾说清楚。同时把 `runImport` 里「导入抛异常」
 * 和「这不是本 App 的备份」拆开：以前两者共用一句「这不是 HyperCopy 的备份文件」，
 * 一份好好的备份写盘失败，用户很可能当场把它删了。
 */
class BackupExportIncompleteTest {

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    private fun backupSource(): String =
        read("src/main/java/io/github/hypercopy/data/settings/FullBackup.kt")

    private fun flowSource(): String =
        read("src/main/java/io/github/hypercopy/ui/pages/settings/SettingsBackupFlow.kt")

    @Test
    fun `导出的每一段都记失败段名并带回结果`() {
        val source = backupSource()
        if (source.isEmpty()) return
        val exportBody = source.substringAfter("fun export(", "").substringBefore("fun import(", "")
        assertTrue("export 没解析到", exportBody.isNotEmpty())
        // 十段都得走 part()，不能有谁还自己 runCatching 完就丢
        val wrapped = Regex("part\\(\"").findAll(exportBody).count()
        assertTrue("只有 $wrapped 段挂了失败记录", wrapped >= 10)
        assertTrue("失败段名没往 missing 里记", exportBody.contains("missing += name"))
        assertTrue("没把结果打进 ExportResult", exportBody.contains("ExportResult("))
        assertFalse(
            "export 又退回返回裸字符串了，缺段信息会丢",
            source.contains("fun export(context: Context, includeSecrets: Boolean = true): String"),
        )
    }

    @Test
    fun `导出收尾分清写盘失败_缺段_完整`() {
        val source = flowSource()
        if (source.isEmpty()) return
        val body = source.substringAfter("fun exportBackup(", "").substringBefore("fun exportRules(", "")
        assertTrue("exportBackup 没解析到", body.isNotEmpty())
        assertTrue("缺段没有单独提示", body.contains("R.string.settings_backup_export_incomplete"))
        assertTrue("完整时的提示丢了", body.contains("R.string.settings_backup_export_done"))
        assertTrue("写盘失败没有单独分支", body.contains("R.string.settings_backup_failed"))
        // 只有「段不完整」这一支才算成功导出：以前 ok=true 就直接说「设置已导出」
        assertTrue("没把缺段数从 export 结果里读出来", body.contains("missingSections.size"))
    }

    @Test
    fun `导入抛异常不再说成不是本 App 的备份`() {
        val source = flowSource()
        if (source.isEmpty()) return
        val body = source.substringAfter("fun runImport(", "")
        assertFalse(
            "又把 null 和 REJECT_NOT_BACKUP 并成一条提示了",
            body.contains("result == null || result.prefsApplied == FullBackup.REJECT_NOT_BACKUP"),
        )
        val nullBranch = body.substringAfter("if (result == null)", "").substringBefore("} else if", "")
        assertTrue("null 分支没说读写失败", nullBranch.contains("R.string.settings_backup_failed"))
        val notBackupBranch = body.substringAfter("REJECT_NOT_BACKUP", "").take(200)
        assertTrue("「不是我们的备份」那句被删了", notBackupBranch.contains("R.string.settings_backup_not_ours"))
    }

    @Test
    fun `缺段文案中英都在且带段数占位`() {
        val zh = read("src/main/res/values/strings.xml")
            .substringAfter("<string name=\"settings_backup_export_incomplete\">")
            .substringBefore("</string>")
        val en = read("src/main/res/values-en/strings.xml")
            .substringAfter("<string name=\"settings_backup_export_incomplete\">")
            .substringBefore("</string>")
        assertTrue("中文缺段文案没有", zh.isNotBlank())
        assertTrue("英文缺段文案没有", en.isNotBlank())
        assertTrue("中文没带段数占位", zh.contains("%1\$d"))
        assertTrue("英文没带段数占位", en.contains("%1\$d"))
        assertTrue("中文没说这份备份不完整", zh.contains("不完整"))
        assertTrue("英文没说这份备份不完整", en.contains("incomplete"))
    }
}
