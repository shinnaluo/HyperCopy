package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 中英文案必须一一对应。
 *
 * 少一条英文不会编译失败、也不会在中文环境里露出来，只在切英文时显示成键名。
 * 这轮加「目标分组已不存在」时就差点只改了中文那份，所以直接读两份 strings.xml 对一遍。
 * 读不到源文件（不在模块目录下跑）就跳过，不当成假失败。
 */
class StringsParityTest {

    private val zh = File("src/main/res/values/strings.xml")
    private val en = File("src/main/res/values-en/strings.xml")
    private val key = Regex("""<string name="([^"]+)"""")

    private fun keys(file: File): Set<String>? =
        file.takeIf { it.exists() }
            ?.readText()
            ?.let { text -> key.findAll(text).map { it.groupValues[1] }.toSet() }

    @Test
    fun everyChineseStringHasAnEnglishTwin() {
        val zhKeys = keys(zh) ?: return
        val enKeys = keys(en) ?: return
        assertTrue("中文文案不该是空的", zhKeys.isNotEmpty())
        assertEquals("只在中文里有的键", emptySet<String>(), zhKeys - enKeys)
        assertEquals("只在英文里有的键", emptySet<String>(), enKeys - zhKeys)
    }
}
