package io.github.hypercopy.data

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AtomicWriteTest {

    private lateinit var dir: File
    private lateinit var file: File

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("atomic-write").toFile()
        file = File(dir, "rules.json")
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    /**
     * 生产代码传给 [AtomicWrite.read] 的是真 JSON 解析；这里用一个够用的替身：
     * 以 `[` / `{` 开头且成对收尾才算完整。截断的文件正好卡在这一点上。
     */
    private fun read(): String? = AtomicWrite.read(file) { text ->
        val complete = (text.startsWith("[") && text.endsWith("]")) ||
            (text.startsWith("{") && text.endsWith("}"))
        text.takeIf { complete }
    }

    @Test
    fun writeThenReadGivesBackTheContent() {
        assertTrue(AtomicWrite.write(file, """{"v":1}"""))
        assertEquals("""{"v":1}""", read())
    }

    @Test
    fun rewritingLeavesNoTempFileBehind() {
        AtomicWrite.write(file, """{"v":1}""")
        AtomicWrite.write(file, """{"v":2}""")
        assertEquals("""{"v":2}""", read())
        assertEquals(listOf("rules.json", "rules.json.bak"), dir.list()!!.sorted())
    }

    /** 半截文件（写到一半被杀）时退回上一份完整内容，而不是当成空文件。 */
    @Test
    fun truncatedFileFallsBackToPreviousCopy() {
        AtomicWrite.write(file, """[{"id":"a"}]""")
        AtomicWrite.write(file, """[{"id":"a"},{"id":"b"}]""")
        // 模拟写一半：直接截断主文件
        file.writeText("""[{"id":""")
        assertEquals("""[{"id":"a"}]""", read())
    }

    @Test
    fun missingFileReturnsNull() {
        assertNull(read())
    }

    @Test
    fun blankPrimaryIsTreatedAsMissing() {
        AtomicWrite.write(file, """{"v":1}""")
        AtomicWrite.write(file, """{"v":2}""")
        file.writeText("")
        assertEquals("""{"v":1}""", read())
    }

    /** 只删主文件的话，读取会退回 .bak，清掉的东西又会「复活」。 */
    @Test
    fun deleteRemovesBackupToo() {
        AtomicWrite.write(file, """{"v":1}""")
        AtomicWrite.write(file, """{"v":2}""")
        AtomicWrite.delete(file)
        assertNull(read())
        assertTrue(dir.list()!!.isEmpty())
    }

    /** 两边都读不懂时返回 null，调用方自己决定要不要报错，别在这里静默给空值。 */
    @Test
    fun unreadableBothSidesReturnNull() {
        AtomicWrite.write(file, "not json")
        assertNull(read())
    }

    /** 写不进去（父目录不存在）时必须返回 false，而不是靠抛异常让调用方去猜。 */
    @Test
    fun writeReturnsFalseWhenTargetIsNotWritable() {
        val unwritable = File(dir, "missing-dir/child.json")
        assertFalse(AtomicWrite.write(unwritable, """{"v":1}"""))
        assertFalse(unwritable.exists())
    }

    /**
     * 落盘成功与否只能看 write 的 Boolean。
     *
     * 这里钉住的是旧写法的错处：`runCatching { write(...) }.isSuccess` 把「没抛异常」当成写成功，
     * 而 write 自己已经把异常吞成 false，于是这个表达式恒为 true——快照与活动记录写失败照样报成功。
     */
    @Test
    fun writeOkReadsTheReturnedBooleanNotTheException() {
        val unwritable = File(dir, "missing-dir/child.json")
        assertFalse(runCatching { AtomicWrite.write(unwritable, "{}") }.writeOk())
        assertTrue(runCatching { AtomicWrite.write(file, "{}") }.writeOk())
        assertFalse(runCatching<Boolean> { throw java.io.IOException("boom") }.writeOk())
    }
}
