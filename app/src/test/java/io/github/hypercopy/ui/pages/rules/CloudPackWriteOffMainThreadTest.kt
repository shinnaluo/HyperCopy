package io.github.hypercopy.ui.pages.rules

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 短信包落盘必须在 IO 上做。
 *
 * 这两条是源码接线检查：`mergeSmsKeywords` / `mergeRule` 都要读一遍本地账、`SmsPackStore.save`
 * 还要读整份 JSON 再原子重写，跑在 `rememberCoroutineScope`（主线程）上就是一次白给的卡帧。
 * 单条短信包这条路以前漏了 `withContext(Dispatchers.IO)`，普通规则那条路有。
 */
class CloudPackWriteOffMainThreadTest {

    private val source: String by lazy {
        File("src/main/java/io/github/hypercopy/ui/pages/rules/CloudRulesDownloadFlow.kt")
            .readText()
            .replace(Regex("""/\*.*?\*/"""), "")
            .replace(Regex("""//[^\n]*"""), "")
    }

    private fun body(name: String): String {
        val start = source.indexOf("fun $name(")
        assertTrue("找不到函数 $name", start >= 0)
        val open = source.indexOf('{', start)
        var depth = 0
        for (index in open until source.length) {
            when (source[index]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return source.substring(open, index + 1)
                }
            }
        }
        throw AssertionError("函数 $name 的花括号没闭合")
    }

    @Test
    fun 单条短信包的落盘在IO块里() {
        val body = body("downloadSmsPack")
        val io = body.indexOf("withContext(Dispatchers.IO)")
        val save = body.indexOf("packStore.save(")
        val merge = body.indexOf("mergeSmsKeywords(")
        assertTrue("downloadSmsPack 里没有 IO 块", io >= 0)
        assertTrue("packStore.save 没被 IO 块包住", save > io)
        assertTrue("mergeSmsKeywords 没被 IO 块包住", merge > io)
    }

    @Test
    fun 批量装一条也在IO块里跑() {
        val body = body("downloadBatch")
        assertTrue(
            "installOne 不在 IO 块里",
            body.contains("withContext(Dispatchers.IO) { installOne("),
        )
    }
}
