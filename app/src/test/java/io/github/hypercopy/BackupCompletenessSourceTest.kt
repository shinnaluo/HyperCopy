package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 整包备份必须真的「整」，这一层用源码结构守着。
 *
 * 备份能不能恢复得出来没法在 JVM 单测里跑（要 Context、要文件系统），所以把
 * 「漏一段就等于换机丢配置」的几个点钉在源码上：
 * - 设置项在 prefs 里，整份 dump 就够，新增项不用改这里；
 * - 规则、分组、删过的云规则、已加入的短信包都不在 prefs 里，一段都不能少；
 * - 段存在才覆盖，段缺失（老备份）绝不能反过来把本地名册清空。
 */
class BackupCompletenessSourceTest {

    private fun source(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    private fun codeLines(text: String): List<String> = text.lines()
        .map { it.trim() }
        .filterNot { it.startsWith("//") || it.startsWith("*") || it.startsWith("/*") }

    private val backup = source("src/main/java/io/github/hypercopy/data/settings/FullBackup.kt")
    private val flow = source("src/main/java/io/github/hypercopy/ui/pages/settings/SettingsBackupFlow.kt")
    private val ignoreStore = source("src/main/java/io/github/hypercopy/data/rules/CloudIgnoreStore.kt")
    private val smsStore = source("src/main/java/io/github/hypercopy/data/rules/SmsPackStore.kt")
    private val versionStore = source("src/main/java/io/github/hypercopy/data/rules/CloudVersionStore.kt")
    private val settings = source("src/main/java/io/github/hypercopy/data/settings/SettingsRepository.kt")

    @Test
    fun `整包格式到七`() {
        assertTrue(backup.contains("const val FORMAT_VERSION = 7"))
    }

    @Test
    fun `导出要带上云规则版本名册`() {
        val code = codeLines(backup).joinToString("\n")
        // 「已装 / 有新版本」的唯一依据，只在 filesDir 里：不带上，换机后每条云规则都算没装过
        assertTrue(code.contains("CloudVersionStore(context).toJson()"))
        assertTrue(code.contains("put(\"cloudVersions\""))
    }

    @Test
    fun `导入要恢复云规则版本名册且段缺失时不动本地`() {
        val code = codeLines(backup).joinToString("\n")
        assertTrue(code.contains("""CloudVersionStore(context).restore(it)"""))
        // 段缺失就不动本地：先取出来再 ?.let，取不到（老备份没这一段）就一条都不写
        assertTrue(code.contains("""val cloudVersionsRoot = root.optJSONObject("cloudVersions")"""))
        assertTrue(code.contains("""cloudVersionsRoot?.let"""))
    }

    @Test
    fun `导出要带上邮箱标题判据词表`() {
        val code = codeLines(backup).joinToString("\n")
        // 词表是用户能逐条删改的配置，只存在 filesDir 里：不带上，换机后自己攒的词全丢
        assertTrue(code.contains("MailHintStore(context).toJson()"))
        assertTrue(code.contains("put(\"mailHints\""))
    }

    @Test
    fun `导入要恢复邮箱词表且段缺失时不动本地`() {
        val code = codeLines(backup).joinToString("\n")
        assertTrue(code.contains("MailHintStore(context).restore(it)"))
        assertTrue(code.contains("""val mailHintsRestored = root.optJSONObject("mailHints")?.let"""))
    }

    @Test
    fun `导出要带上拦截配置、记录与跳转历史`() {
        val code = codeLines(backup).joinToString("\n")
        // 这三份都在各自的 filesDir 文件里，不在 prefs：不显式带上，换机后拦截是空的、记录页也是空的
        assertTrue(code.contains("SmsBlockRepository(context).exportJson()"))
        assertTrue(code.contains("EventLogRepository.exportJson(context)"))
        assertTrue(code.contains("JumpHistoryRepository(context).exportJson()"))
        assertTrue(code.contains("put(\"block\""))
        assertTrue(code.contains("put(\"events\""))
        assertTrue(code.contains("put(\"history\""))
    }

    @Test
    fun `导入要恢复这三份且段缺失时不动本地`() {
        val code = codeLines(backup).joinToString("\n")
        assertTrue(code.contains("SmsBlockRepository(context).importJson(it)"))
        assertTrue(code.contains("EventLogRepository.restore(context, it)"))
        assertTrue(code.contains("JumpHistoryRepository(context).restoreJson(it)"))
        assertTrue(code.contains("""val blockRoot = root.optJSONObject("block")"""))
        assertTrue(code.contains("""val eventsRestored = root.optJSONArray("events")?.let"""))
        assertTrue(code.contains("""val historyRestored = root.optJSONArray("history")?.let"""))
    }

    @Test
    fun `导出要带上不在 prefs 里的两本名册`() {
        val code = codeLines(backup).joinToString("\n")
        // 少任一段：换机恢复后点一次「下载全部」，用户删过的云规则会自己长回来
        assertTrue(code.contains("put(\"ignored\""))
        assertTrue(code.contains("put(\"smsPacks\""))
        assertTrue(code.contains("CloudIgnoreStore(context).toJson()"))
        assertTrue(code.contains("SmsPackStore(context).toJson()"))
    }

    @Test
    fun `导入要恢复这两本名册`() {
        val code = codeLines(backup).joinToString("\n")
        assertTrue(code.contains("""CloudIgnoreStore(context).restore(it)"""))
        assertTrue(code.contains("""SmsPackStore(context).restore(it)"""))
    }

    @Test
    fun `段缺失时不能清空本地名册`() {
        val code = codeLines(backup).joinToString("\n")
        // format 3 及更早的备份没有这两段：必须先把 null 判掉再 restore，
        // 顺手 restore(空) 会把新机上原有的名册抹平
        assertTrue(code.contains("""val ignoredRoot = root.optJSONObject("ignored")"""))
        assertTrue(code.contains("""val packsRoot = root.optJSONObject("smsPacks")"""))
        assertTrue(code.contains("ignoredRoot?.let"))
        assertTrue(code.contains("packsRoot?.let"))
    }

    @Test
    fun `认文件时也认这两段`() {
        val code = codeLines(backup).joinToString("\n")
        assertTrue(code.contains("""root.has("ignored")"""))
        assertTrue(code.contains("""root.has("smsPacks")"""))
    }

    @Test
    fun `预检要把这两段算出来`() {
        val code = codeLines(backup).joinToString("\n")
        // -1 表示这段不存在，弹窗据此决定要不要提一句「另含 N 条」
        assertTrue(code.contains("""ignoredInBackup = root.optJSONObject("ignored")?.length() ?: -1"""))
        assertTrue(code.contains("""smsPacksInBackup = root.optJSONObject("smsPacks")?.length() ?: -1"""))
    }

    @Test
    fun `预检拦截规则条数按 rules 数组算，不数配置对象的键`() {
        val code = codeLines(backup).joinToString("\n")
        // block 是 {enabled,rules,whitelist} 配置对象，JSONObject.length() 恒为顶层键个数，
        // 拿去当「条规则」报会把任意备份都报成 3 条；必须取 rules 数组长度
        assertTrue(code.contains("""block.optJSONArray("rules")?.length() ?: 0"""))
    }

    @Test
    fun `两本名册都能整本替换`() {
        assertTrue(ignoreStore.contains("fun restore(root: JSONObject): Int"))
        assertTrue(smsStore.contains("fun restore(root: JSONObject): Int"))
        assertTrue(ignoreStore.contains("fun toJson(): JSONObject"))
        assertTrue(smsStore.contains("fun toJson(): JSONObject"))
    }

    @Test
    fun `云规则版本名册能整份带出与还原`() {
        assertTrue(versionStore.contains("fun toJson(): JSONObject"))
        assertTrue(versionStore.contains("fun restore(root: JSONObject): Int"))
    }

    @Test
    fun `导入后要把两份 hook 侧配置重新推一遍`() {
        // 导入只写了 prefs：不重推，界面显示已开、system_server 里还是导入前那份，要等冷启动才对上
        assertTrue(settings.contains("io.github.hypercopy.link.LinkInterceptSync.sync(context.applicationContext)"))
        assertTrue(settings.contains("io.github.hypercopy.data.rules.TriggerIndexSync.sync(context.applicationContext)"))
    }

    @Test
    fun `全量备份默认带授权码`() {
        // 默认脱敏的话，「全量」就名不副实：换机后邮箱验证码是未配置状态
        assertTrue(backup.contains("includeSecrets: Boolean = true"))
        assertTrue(flow.contains("var exportSecrets by mutableStateOf(true)"))
    }
}
