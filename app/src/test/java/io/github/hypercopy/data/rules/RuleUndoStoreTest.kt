package io.github.hypercopy.data.rules

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 单层撤销点：一次只留最近一份，撤回一次就没了。
 *
 * 这几条钉的是「撤回」这个动作的可预期性：撤回来的一定是改动**之前**那一份整库，
 * 撤完撤销点消失（不会连环撤到更早），坏文件当作没有撤销点（宁可不给，不给错）。
 */
class RuleUndoStoreTest {

    private fun rule(name: String, regex: String = "https?://example\\.com/.*") = RuleConfig(
        id = "id-$name",
        name = name,
        matchRegex = regex,
        parameterRegex = ".*",
        target = RuleTarget(type = RuleTargetType.Url, template = "", packageName = "com.example.app"),
    )

    /**
     * 单测里的序列化用「名字用逗号连起来」代替真 JSON：`org.json` 在 JVM 单测里是桩
     * （`unitTests.isReturnDefaultValues = true`），`put/optXxx` 一律返回默认值，
     * 真 JSON 在这层根本跑不起来。这里要验的是「撤销点只留一层、撤回拿到的是改动前」，
     * 跟序列化格式无关，所以把序列化抽成参数、测试里换成可读的假实现。
     */
    private fun tempStore(clock: () -> Long = { 1000L }): Pair<RuleUndoStore, File> {
        val dir = Files.createTempDirectory("undo-test").toFile()
        val file = File(dir, RuleUndoStore.FILE_NAME)
        val store = RuleUndoStore(
            file = file,
            clock = clock,
            encode = { rules -> rules.joinToString(",") { it.name } },
            decode = { text -> text.split(",").filter { it.isNotBlank() }.map { rule(it) } },
        )
        return store to file
    }

    @Test
    fun `撤回拿到的是改动前的整库`() {
        val (store, _) = tempStore()
        val before = listOf(rule("淘宝"), rule("京东"))
        store.record(before, "删除 2 条规则")
        val snapshot = store.take()
        assertEquals(setOf("淘宝", "京东"), snapshot?.rules?.map { it.name }?.toSet())
        assertEquals("删除 2 条规则", snapshot?.label)
        assertEquals(1000L, snapshot?.at)
    }

    @Test
    fun `只留一层 撤过一次就没了`() {
        val (store, _) = tempStore()
        store.record(listOf(rule("淘宝")), "第一次")
        store.record(listOf(rule("淘宝"), rule("京东")), "第二次")
        assertEquals("第二次", store.peek()?.label)
        assertEquals(2, store.take()?.rules?.size)
        assertNull("撤回点用过就该消失，不能连环撤", store.take())
        assertNull(store.peek())
    }

    @Test
    fun `没有记录时 peek 和 take 都是空`() {
        val (store, file) = tempStore()
        assertNull(store.peek())
        assertNull(store.take())
        assertTrue("没记录时不该凭空写出文件", !file.exists())
    }

    @Test
    fun `空快照不算撤销点`() {
        val (store, _) = tempStore()
        // 空规则库撤回去等于「清空」，那是最不该被误触的结果
        store.record(emptyList(), "清空规则库")
        assertNull(store.peek())
    }

    @Test
    fun `坏文件当作没有撤销点`() {
        val (store, file) = tempStore()
        file.writeText("{ 这不是 json")
        assertNull(store.peek())
        assertNull(store.take())
    }
}
