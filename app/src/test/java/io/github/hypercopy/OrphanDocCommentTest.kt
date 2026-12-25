package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 不许出现「两段文档注释叠在一起」。
 *
 * 这是重构留下的典型残渣：函数被搬走或改名时，原来那段 KDoc 留在原地没跟过去，新成员的
 * 注释又紧贴在下面。读代码的人会以为上面那段讲的是下面这个函数——它能编译、单测也全绿，
 * 只有人肉阅读才会被误导。1.7.5 修过三处，本轮一次扫出九处（`resolveRuleCandidates`、
 * `realignGroupKeys`、`persistRules`、`stripHtml`、`nameRes` 等），所以钉成一条断言。
 *
 * 唯一放行的形态是文件头说明：它紧跟在 `package` / `import` 之后、第一个成员之前，
 * 下面再跟第一个成员的注释，这是正常写法。
 */
class OrphanDocCommentTest {

    @Test
    fun noStackedDocComments() {
        val root = File("src/main/java")
        assertTrue("找不到主源码目录：${root.absolutePath}", root.isDirectory)
        val offenders = ArrayList<String>()
        root.walkTopDown()
            .filter { it.isFile && (it.name.endsWith(".kt") || it.name.endsWith(".java")) }
            .forEach { file ->
                val lines = file.readLines()
                for (i in 0 until lines.size - 1) {
                    if (!lines[i].trim().endsWith("*/")) continue
                    if (!lines[i + 1].trim().startsWith("/**")) continue
                    if (isFileHeader(lines, i)) continue
                    offenders += "${file.path}:${i + 1}"
                }
            }
        assertTrue(
            "这些位置的上一段文档注释没有主人（成员被搬走了却没带走）：\n" + offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }

    /** [end] 是上一段注释的收尾行；往上找到它的开头，再看开头之前是不是 package/import。 */
    private fun isFileHeader(lines: List<String>, end: Int): Boolean {
        var start = end
        while (start >= 0 && !lines[start].trim().startsWith("/**")) start--
        if (start < 0) return false
        var before = start - 1
        while (before >= 0 && lines[before].isBlank()) before--
        if (before < 0) return true
        val previous = lines[before].trim()
        return previous.startsWith("import ") || previous.startsWith("package ")
    }
}
