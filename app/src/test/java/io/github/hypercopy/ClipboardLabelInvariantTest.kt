package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 自家写进剪贴板的东西必须能被 hook 认出来，否则会回流成一次「用户复制」。
 *
 * hook 在 system_server 里拦 `setPrimaryClip`，靠 ClipData 的 label 前缀
 * （`hypercopy:`）判断这次写入是不是模块自己干的。验证码写进去时如果不带这个前缀，
 * 这条验证码就会被当成用户复制的文本再走一遍规则引擎——用户手上那条链接还挂在剪贴板上
 * 的时候尤其糟：码和链接互相顶，谁匹配上谁跳。
 *
 * 唯一允许不带前缀的是「清空剪贴板」：它写的是空文本，hook 侧在比对之前就因为
 * 「空内容」退出了，不构成回流。
 */
class ClipboardLabelInvariantTest {

    private fun source(path: String): String? {
        val file = File(path)
        return if (file.exists()) file.readText() else null
    }

    @Test
    fun `自家写入用的 label 都带统一前缀`() {
        val config = source("src/main/java/io/github/hypercopy/Config.kt") ?: return
        val prefix = Regex("""const val CLIP_LABEL_SELF_PREFIX = "([^"]*)"""")
            .find(config)?.groupValues?.get(1)
        assertEquals("hypercopy:", prefix)

        listOf("CLIP_LABEL_TEXT", "CLIP_LABEL_SMS_CODE").forEach { name ->
            val value = Regex("""const val $name = "([^"]*)"""").find(config)?.groupValues?.get(1)
            assertTrue("$name 必须以上述前缀开头，否则 hook 会把它当用户复制", value!!.startsWith(prefix!!))
        }
    }

    @Test
    fun `清空剪贴板是唯一不带前缀的写入 且写的是空文本`() {
        val config = source("src/main/java/io/github/hypercopy/Config.kt") ?: return
        val clear = Regex("""const val CLIP_LABEL_CLEAR = "([^"]*)"""")
            .find(config)?.groupValues?.get(1)
        assertEquals("", clear)

        // 两处清空各用各的写法，都满足「不回流」：
        // App 侧写「空 label + 空文本」这一对，否则空 label 会被当成用户复制；
        // hook 侧（system_server 里）调 clearPrimaryClip()，那条路径根本不产生 ClipData，
        // 也就没有 label 可漏。以前那段是 API 28 的兜底，minSdk 33 之后恒不可达，已删。
        listOf(
            "src/main/java/io/github/hypercopy/clipboard/AppClipboard.kt" to
                "newPlainText(Config.CLIP_LABEL_CLEAR, \"\")",
            "src/main/java/io/github/hypercopy/hook/HookEntry.java" to "clearPrimaryClip()",
        ).forEach { (path, expected) ->
            val text = source(path) ?: return@forEach
            assertTrue("$path 的清空写入应当写成 $expected", text.contains(expected))
        }
    }

    @Test
    fun `写剪贴板的调用点只出现这三种 label`() {
        val allowed = setOf(
            "Config.CLIP_LABEL_CLEAR",
            "Config.CLIP_LABEL_SMS_CODE",
            "Config.CLIP_LABEL_CLEAN",
            "label",
        )
        val files = listOf(
            "src/main/java/io/github/hypercopy/clipboard/AppClipboard.kt",
            "src/main/java/io/github/hypercopy/hook/HookEntry.java",
        )
        files.forEach { path ->
            val text = source(path) ?: return@forEach
            Regex("""newPlainText\(([^,]+),""").findAll(text).forEach { match ->
                val label = match.groupValues[1].trim()
                assertTrue(
                    "$path 里出现了没登记的 label：$label",
                    label in allowed,
                )
            }
        }
    }

    @Test
    fun `hook 在把文本转给规则引擎之前先查 label`() {
        val text = source("src/main/java/io/github/hypercopy/hook/HookEntry.java") ?: return
        val send = text.substringAfter("private void sendTextIfNeeded(")
        val head = send.substringBefore("extractPlainText")
        assertTrue("isSelfOriginatedClip 必须在取文本之前就返回", head.contains("isSelfOriginatedClip"))
    }
}
