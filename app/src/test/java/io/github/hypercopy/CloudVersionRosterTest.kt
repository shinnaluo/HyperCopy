package io.github.hypercopy

import io.github.hypercopy.data.rules.cloudVersionEntries
import io.github.hypercopy.data.rules.cloudVersionRestoreCount
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 云规则版本名册的还原：写盘失败不能报「已恢复 N 条」，也必须在导入回执里算一段坏段。
 *
 * 这段名册没进来时用户看到的是「每条云规则都没装过 / 有新版本」，而回执说「都好了」——
 * 上一轮建议里点名的那处「restore 不论写盘成败都返回 entries.size」就是这个坑。
 */
class CloudVersionRosterTest {

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    @Test
    fun `空 id 与空 hash 的条目都不算数`() {
        val entries = cloudVersionEntries(
            mapOf(
                "cloud_a" to "hash-a",
                "" to "hash-b",
                "cloud_c" to "",
                "cloud_d" to "   ",
                "cloud_e" to "hash-e",
            ),
        )
        assertEquals(setOf("cloud_a", "cloud_e"), entries.keys)
        assertEquals(mapOf("cloud_a" to "hash-a", "cloud_e" to "hash-e"), entries)
    }

    @Test
    fun `写盘成功才算恢复，失败一律报 0`() {
        val entries = mapOf("cloud_a" to "hash-a", "cloud_b" to "hash-b")
        assertEquals(2, cloudVersionRestoreCount(entries, written = true))
        assertEquals(0, cloudVersionRestoreCount(entries, written = false))
        // 备份里这一段本来就是空的：写成功也不算「恢复了 N 条」
        assertEquals(0, cloudVersionRestoreCount(emptyMap(), written = true))
    }

    @Test
    fun `restore 不再无条件返回条数`() {
        val store = read("src/main/java/io/github/hypercopy/data/rules/CloudVersionStore.kt")
        assertTrue("restore 应走 cloudVersionRestoreCount", store.contains("return cloudVersionRestoreCount(entries, written)"))
        assertFalse("不许再直接 return entries.size", store.contains("return entries.size"))
        assertTrue("写盘结果要接住", store.contains(".isSuccess"))
    }

    @Test
    fun `云版本段也算进导入回执的坏段`() {
        val backup = read("src/main/java/io/github/hypercopy/data/settings/FullBackup.kt")
        assertTrue(
            "failedSections 里要有 cloudVersions 这一段",
            backup.contains("""sectionFailed(root.has("cloudVersions"), cloudVersionsInBackup, cloudVersionsRestored)"""),
        )
        assertTrue("条数要按 restore 的真实返回值算", backup.contains("val cloudVersionsRestored = cloudVersionsRoot?.let {"))
    }
}
