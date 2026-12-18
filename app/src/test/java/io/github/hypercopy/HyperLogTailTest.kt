package io.github.hypercopy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 落盘日志的收尾规则：读回时只要最近若干行，裁剪时不留半行。
 *
 * 这两条规则存在的理由是同一个：日志导出以前只读内存缓冲，进程一被系统重建就空了；
 * 现在改成落盘 + 启动时读回，那就必须能「只取尾部」，否则文件越滚越大。
 */
class HyperLogTailTest {

    @Test
    fun `行数不够时全拿走`() {
        assertEquals(listOf("a", "b"), tailLines("a\nb\n", 10))
    }

    @Test
    fun `超出行数只留最后几行`() {
        assertEquals(listOf("c", "d", "e"), tailLines("a\nb\nc\nd\ne\n", 3))
    }

    @Test
    fun `空行不占名额`() {
        assertEquals(listOf("x", "y"), tailLines("x\n\n\ny\n\n", 5))
    }

    @Test
    fun `没超长就原样返回`() {
        assertEquals("a\nb", trimToTail("a\nb", 100))
    }

    @Test
    fun `裁剪从整行开始 不留半行`() {
        val text = "12345\n67890\nabcde"
        // 只留最后 8 个字符会切在 "67890" 中间，结果必须从下一行开头起
        assertEquals("abcde", trimToTail(text, 8))
    }

    @Test
    fun `裁剪不会把内容变多`() {
        val text = (1..50).joinToString("\n") { "line-$it" }
        assertTrue(trimToTail(text, 100).length <= 100)
    }

    @Test
    fun `读回的旧行排在这次启动的新行前面`() {
        // 读回落盘改成异步之后，新行可能先进缓冲：拼的时候旧行必须在前，否则导出顺序是乱的
        assertEquals(listOf("old-1", "old-2", "new-1"), mergeRestoredLines(listOf("old-1", "old-2"), listOf("new-1"), 10))
    }

    @Test
    fun `读回期间的新行不会被丢掉`() {
        // 以前读回直接 clear()，启动那几行会静默消失
        val merged = mergeRestoredLines(listOf("old"), listOf("new"), 10)
        assertTrue(merged.contains("old") && merged.contains("new"))
    }

    @Test
    fun `拼完超上限只留最近的尾部`() {
        assertEquals(listOf("old-2", "new-1"), mergeRestoredLines(listOf("old-1", "old-2"), listOf("new-1"), 2))
    }
}
