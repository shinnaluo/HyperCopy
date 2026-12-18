package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 日志标签只留一处。
 *
 * tag 是用户抓 logcat 过滤的抓手，同一条日志改一次名就等于搜不到。以前 33 个文件各自
 * `private const val TAG = "HyperCopy"`，另有十来处直接把字面量塞进 `HyperLog.d("HyperCopy", …)`，
 * 改 tag 时漏一处就是沉默的坏日志。
 */
class LogTagSingleSourceTest {

    private fun sources(): List<File> =
        File("src/main/java").walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }.toList()

    @Test
    fun `不再有第二份字面量 tag`() {
        val offenders = sources().filter { file ->
            file.readLines().withIndex().any { (index, line) ->
                // 白名单：User-Agent、导出文件的 exportedBy、注释里提到这个字符串
                val isNetworkOrExport = line.contains("User-Agent") || line.contains("exportedBy") ||
                    line.contains("USER_AGENT")
                val trimmed = line.trimStart()
                val isComment = trimmed.startsWith("*") || trimmed.startsWith("//") || trimmed.startsWith("/*")
                val isDeclaration = line.contains("const val TAG = \"HyperCopy\"")
                (line.contains("\"HyperCopy\"") && !isNetworkOrExport && !isComment && !isDeclaration) ||
                    (isDeclaration && !file.name.startsWith("HyperLog"))
            }.let { it }
        }.map { it.name }
        assertEquals("只允许 HyperLog.kt 里出现那一份字面量", emptyList<String>(), offenders)
    }

    @Test
    fun `HyperLog 暴露统一 tag`() {
        val hyperLog = File("src/main/java/io/github/hypercopy/HyperLog.kt").readText()
        assertTrue(hyperLog.contains("const val TAG = \"HyperCopy\""))
    }
}
