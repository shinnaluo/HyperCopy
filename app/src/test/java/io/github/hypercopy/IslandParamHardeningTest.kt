package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 岛参数这一层不许再把原始文字直接拼进 JSON。
 *
 * `org.json` 在 JVM 单测里是桩，没法断言输出的 JSON 内容，所以这里守源文件：
 * - 所有文案都要过 `IslandText`；
 * - 拼好的参数要过 3072 字节上限（超了系统整段丢岛）；
 * - 息屏用的 `aodTitle` 要点上，不留给系统拿正文去凑。
 */
class IslandParamHardeningTest {

    private fun source(path: String): String {
        val file = File("src/main/java/io/github/hypercopy/$path")
        return if (file.exists()) file.readText() else ""
    }

    /** 只留代码行，注释里出现的名字不算。 */
    private fun codeLines(text: String): List<String> = text.lines()
        .map { it.trim() }
        .filterNot { it.startsWith("//") || it.startsWith("*") || it.startsWith("/*") }

    @Test
    fun 岛参数文案全部经过清洗() {
        val code = codeLines(source("island/MiuiIslandParam.kt"))
        assertTrue(code.isNotEmpty())
        // 六个文案字段各过一遍，缺一个就是漏洗
        listOf("ticker", "bigTitle", "bigFrontTitle", "bigContent", "baseTitle", "shareTitle").forEach { name ->
            assertTrue(
                "字段 $name 没有经过 IslandText 清洗",
                code.any { it.contains("IslandText.") && it.contains(name) },
            )
        }
    }

    @Test
    fun 参数有字节上限且超限会重来一次() {
        val code = codeLines(source("island/MiuiIslandParam.kt"))
        assertTrue(code.any { it.contains("PARAM_BYTE_LIMIT = 3072") })
        assertTrue(code.any { it.contains("toByteArray(Charsets.UTF_8).size <= PARAM_BYTE_LIMIT") })
        assertTrue(code.any { it.contains("tight = true") })
    }

    @Test
    fun 息屏标题跟着应用名走() {
        val code = codeLines(source("island/MiuiIslandParam.kt"))
        assertTrue(code.any { it.contains("\"aodTitle\"") })
    }
}
