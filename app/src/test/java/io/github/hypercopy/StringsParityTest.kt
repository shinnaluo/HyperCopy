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
    private val entry = Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)

    private fun keys(file: File): Set<String>? =
        file.takeIf { it.exists() }
            ?.readText()
            ?.let { text -> key.findAll(text).map { it.groupValues[1] }.toSet() }

    private fun values(file: File): Map<String, String>? =
        file.takeIf { it.exists() }
            ?.readText()
            ?.let { text -> entry.findAll(text).associate { it.groupValues[1] to it.groupValues[2] } }

    /**
     * 一条文案要几个参数、各是什么类型。
     *
     * 带位置的（`%1$d`）按位置排好——中英可以换语序，这是允许的，也是唯一该允许的差异；
     * 不带位置的（老文案里的 `%d`）按出现顺序，改语序就没法一一对应了。
     */
    private fun placeholders(text: String): List<String> {
        val body = text.replace("%%", "")
        val positional = Regex("""%(\d+)\$([sd])""").findAll(body)
            .map { it.groupValues[1].toInt() to it.groupValues[2] }
            .toList()
        if (positional.isNotEmpty()) {
            return positional.sortedBy { it.first }.map { "${it.first}:${it.second}" }
        }
        return Regex("""%([sd])""").findAll(body).map { it.groupValues[1] }.toList()
    }

    @Test
    fun everyChineseStringHasAnEnglishTwin() {
        val zhKeys = keys(zh) ?: return
        val enKeys = keys(en) ?: return
        assertTrue("中文文案不该是空的", zhKeys.isNotEmpty())
        assertEquals("只在中文里有的键", emptySet<String>(), zhKeys - enKeys)
        assertEquals("只在英文里有的键", emptySet<String>(), enKeys - zhKeys)
    }

    /**
     * 键名对上还不够：占位符也得对上。
     *
     * `getString(id, a, b)` 的参数是按中文那份的 %1/%2 写的。英文少一个 `%2$s` 不会编译失败，
     * 中文环境也永远看不出来——只有切到英文且真的走到那一刻才炸（或缺一段字）。
     * 反过来英文多一个占位符更糟：格式化时少参数，直接把界面打崩。
     */
    @Test
    fun placeholdersMatchBetweenChineseAndEnglish() {
        val zhValues = values(zh) ?: return
        val enValues = values(en) ?: return
        val drift = zhValues.keys.intersect(enValues.keys)
            .filter { placeholders(zhValues.getValue(it)) != placeholders(enValues.getValue(it)) }
            .sorted()
        assertEquals("中英占位符不一致，切到英文会缺参数或崩", emptyList<String>(), drift)
    }
}
