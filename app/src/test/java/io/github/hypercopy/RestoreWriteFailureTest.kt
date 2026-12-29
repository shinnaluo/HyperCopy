package io.github.hypercopy

import io.github.hypercopy.data.rules.cloudIgnoreRestoreCount
import io.github.hypercopy.data.rules.cloudIgnoreRestoreEntries
import io.github.hypercopy.data.rules.smsPackRestoreCount
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「已删云规则名册」「短信包账本」的还原：写盘失败不能报「已恢复 N 条」。
 *
 * 上一轮修好了云规则版本名册的同一处口子，这两个 store 是同一副写法：
 * `write()` 把 `AtomicWrite.write` 的返回值丢掉、`restore()` 写完就 `return entries.size`。
 * 写盘失败时导入回执照样算这一段「已恢复」，而 `FullBackup.sectionFailed` 靠条数判断坏段，
 * 于是坏段永远数不出来——用户下次「下载全部」把删过的规则一条条装回来，却没有任何提示。
 */
class RestoreWriteFailureTest {

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    private fun codeOnly(source: String): String = source
        .lineSequence()
        .filterNot { it.trimStart().startsWith("*") || it.trimStart().startsWith("//") || it.trimStart().startsWith("/*") }
        .joinToString("\n")

    @Test
    fun `空 id 不进删除名册`() {
        val entries = cloudIgnoreRestoreEntries(
            mapOf("cloud_a" to "A", "" to "空", "cloud_b" to "B", "   " to "空"),
        )
        assertEquals(mapOf("cloud_a" to "A", "cloud_b" to "B"), entries)
    }

    @Test
    fun `写盘失败时报 0 条`() {
        val entries = mapOf("cloud_a" to "A", "cloud_b" to "B")
        assertEquals(2, cloudIgnoreRestoreCount(entries, written = true))
        assertEquals(0, cloudIgnoreRestoreCount(entries, written = false))
        // 备份里本来就是空名册：写成功也不是「恢复了 N 条」
        assertEquals(0, cloudIgnoreRestoreCount(emptyMap(), written = true))
    }

    @Test
    fun `短信包账本写盘失败时报 0 份`() {
        assertEquals(3, smsPackRestoreCount(3, written = true))
        assertEquals(0, smsPackRestoreCount(3, written = false))
        assertEquals(0, smsPackRestoreCount(0, written = true))
    }

    @Test
    fun `删除名册的 restore 与 clear 都按真实落盘结果报数`() {
        val store = codeOnly(read("src/main/java/io/github/hypercopy/data/rules/CloudIgnoreStore.kt"))
        assertTrue(
            "restore 要走 cloudIgnoreRestoreCount(entries, write(entries))",
            store.contains("return cloudIgnoreRestoreCount(entries, write(entries))"),
        )
        assertFalse("不许再无条件 return entries.size", store.contains("return entries.size"))
        assertTrue(
            "clear 写盘失败不能报清掉了几条",
            store.contains("return if (write(emptyMap())) current.size else 0"),
        )
        assertTrue("write 要把落盘结果带出来", store.contains("private fun write(entries: Map<String, String>): Boolean"))
        assertTrue("runCatching 之后要取回 Boolean", store.contains(".getOrDefault(false)"))
    }

    @Test
    fun `短信包账本的 restore 也按真实落盘结果报数`() {
        val store = codeOnly(read("src/main/java/io/github/hypercopy/data/rules/SmsPackStore.kt"))
        assertTrue(
            "restore 要走 smsPackRestoreCount(packs.size, write(packs))",
            store.contains("return smsPackRestoreCount(packs.size, write(packs))"),
        )
        assertFalse("不许再写完就 return packs.size", store.contains("return packs.size"))
        assertTrue("write 要把落盘结果带出来", store.contains("private fun write(packs: Collection<SmsPack>): Boolean"))
    }

    @Test
    fun `邮箱词表本来就走真实结果，别被顺手改回去`() {
        val store = codeOnly(read("src/main/java/io/github/hypercopy/data/mail/MailHintStore.kt"))
        assertTrue(
            "restore 要按 save 的成功与否报词数",
            store.contains("return if (ok) rules.strong.size + rules.weak.size + rules.negative.size else 0"),
        )
    }

    @Test
    fun `拦截配置导入按真实落盘结果报成功`() {
        val store = codeOnly(read("src/main/java/io/github/hypercopy/data/block/SmsBlockRules.kt"))
        assertTrue(
            "importJson 要复用 write(config) 接住写盘结果",
            store.contains("write(parse(root))"),
        )
        assertTrue("write 要把落盘结果带出来", store.contains("fun write(config: SmsBlockConfig): Boolean"))
        // importJson 里不再单独裸写一版 toJson(config).toString(2)：写盘结果必须由 write(config) 带回
        val importBody = store.substringAfter("fun importJson", "").substringBefore("private companion", "")
        assertFalse("importJson 不许再裸调 AtomicWrite.write", importBody.contains("AtomicWrite.write("))
    }

    @Test
    fun `跳转历史导入按真实落盘结果报条数`() {
        val store = codeOnly(read("src/main/java/io/github/hypercopy/data/history/JumpHistoryRepository.kt"))
        assertTrue(
            "restoreJson 要接住 persist 的布尔结果",
            store.contains("val written = persist(entries)"),
        )
        assertTrue(
            "写盘失败回 0 条，不能照报全条数",
            store.contains("return if (written) entries.size else 0"),
        )
        assertFalse("不许再无条件 return entries.size", store.contains("return entries.size"))
        assertTrue("persist 要把落盘结果带出来", store.contains("private fun persist(entries: List<JumpHistoryEntry>): Boolean"))
    }
}
