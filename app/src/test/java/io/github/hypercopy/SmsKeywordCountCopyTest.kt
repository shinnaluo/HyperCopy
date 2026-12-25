package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 设置页「内置 N 个」的 N 必须等于提取器里真实的通用关键词条数。
 *
 * 用户补的关键词是往 [io.github.hypercopy.sms.SmsCodeExtractor] 那份通用词表后面追加的，
 * 所以那句话里的「内置 N 个」说的就是那份表的长度。表被改过若干次（加繁体、加 `登入码`
 * `上网密码` 这类说法），文案里的数字停在 41 没跟着走——用户照着「超出 41 个」去理解，
 * 实际上是 51 个，属于界面在报一个假数。
 *
 * 这条断言把两边钉在一起：表变了，文案不跟着改就会红。
 */
class SmsKeywordCountCopyTest {

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    /** 提取器那份内置词表：`private val KEYWORDS: List<String> = listOf(...)` 里引号中的词。 */
    private fun builtinKeywordCount(): Int {
        val source = read("src/main/java/io/github/hypercopy/sms/SmsCodeExtractor.kt")
        if (source.isEmpty()) return 0
        val block = source.substringAfter("private val KEYWORDS: List<String> = listOf(", "")
            .substringBefore("\n    )", "")
        if (block.isEmpty()) return 0
        return Regex("\"([^\"]*)\"").findAll(block).map { it.groupValues[1] }.toSet().size
    }

    @Test
    fun `设置页写的内置数量与词表一致`() {
        val count = builtinKeywordCount()
        assertTrue("没解析到内置词表", count > 0)

        val zh = read("src/main/res/values/strings.xml")
        val en = read("src/main/res/values-en/strings.xml")
        assertTrue("中文文案的内置数量不是 $count", zh.contains("内置 $count 个"))
        assertTrue("英文文案的内置数量不是 $count", en.contains("built-in $count,"))
    }

    @Test
    fun `这份词表就是用户关键词追加的那份`() {
        // 前提：用户补的词是拼在 KEYWORDS 前面参与匹配的。这一条变了，「内置 N 个」指的就不是它了
        val source = read("src/main/java/io/github/hypercopy/sms/SmsCodeExtractor.kt")
        if (source.isEmpty()) return
        assertTrue(
            "用户关键词应追加到 KEYWORDS 之前",
            source.contains("extraKeywords.sortedByDescending { it.length } + KEYWORDS")
                || source.contains("extraKeywords + KEYWORDS"),
        )
    }
}
