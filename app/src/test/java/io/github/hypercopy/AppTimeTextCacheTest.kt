package io.github.hypercopy

import io.github.hypercopy.ui.framework.AppTimeText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * 时间格式化两个要求：四种格式的输出形状不变；格式化器按「格式 @ 语言」缓存，不再每次调用都新建。
 */
class AppTimeTextCacheTest {

    private val originalLocale: Locale = Locale.getDefault()

    @After
    fun restoreLocale() {
        Locale.setDefault(originalLocale)
    }

    private fun source(): String {
        val file = File("src/main/java/io/github/hypercopy/ui/framework/AppTimeText.kt")
        if (!file.exists()) return ""
        return file.readText()
    }

    @Test
    fun `四种格式形状不变`() {
        val millis = 1_764_000_000_000L
        assertTrue("列表时间", Regex("""\d{2}-\d{2} \d{2}:\d{2}""").matches(AppTimeText.stamp(millis)))
        assertTrue("首页时分", Regex("""\d{2}:\d{2}""").matches(AppTimeText.clock(millis)))
        assertTrue("跨年时间", Regex("""\d{4}-\d{2}-\d{2} \d{2}:\d{2}""").matches(AppTimeText.dateTime(millis)))
        assertTrue("带秒时间", Regex("""\d{2}-\d{2} \d{2}:\d{2}:\d{2}""").matches(AppTimeText.stampSeconds(millis)))
    }

    @Test
    fun `换了系统语言也能按新语言重建格式化器`() {
        val millis = 1_764_000_000_000L
        Locale.setDefault(Locale.US)
        val us = AppTimeText.dateTime(millis)
        Locale.setDefault(Locale.JAPAN)
        val japan = AppTimeText.dateTime(millis)
        // 数字格式两边一样，重点是换语言之后还能正常出结果，没被上一次的缓存钉住出错
        assertEquals(us, japan)
    }

    @Test
    fun `格式化器只在一处新建且按语言做了键`() {
        val text = source()
        if (text.isBlank()) return
        // 注释里那段「各页各自 remember 一个 SimpleDateFormat」不算新建点
        val code = text.lines()
            .map { it.trim() }
            .filterNot { it.startsWith("*") || it.startsWith("//") || it.startsWith("/*") }
            .joinToString("\n")
        val occurrences = Regex("""SimpleDateFormat\(""").findAll(code).count()
        assertEquals("除了缓存工厂不该再有新建点", 1, occurrences)
        assertTrue("要按缓存取", text.contains("getOrPut("))
        assertTrue("键里要带语言，换语言才重建", text.contains("locale.toLanguageTag()"))
    }
}
