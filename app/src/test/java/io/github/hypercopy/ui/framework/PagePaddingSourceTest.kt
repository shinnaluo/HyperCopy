package io.github.hypercopy.ui.framework

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 页面左右留白只能有一处定义。
 *
 * `PaddingValues(start = PagePadding, …, end = PagePadding, …)` 原来在十来个页面里各写一遍，
 * 只有 top / bottom 不同。谁少写一个 `end`，那一页的行就比别页宽 16dp，肉眼很难发现；
 * 改页面留白时也得翻遍所有页面才敢动手。现在全部走 [pageContentPadding] / [pageHeaderPadding]。
 */
class PagePaddingSourceTest {

    private val uiRoot = File("src/main/java/io/github/hypercopy/ui")

    private fun sources(): List<File> {
        assertTrue("找不到 ui 源码目录", uiRoot.isDirectory)
        return uiRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    @Test
    fun 页面内外边距只在框架里定义一次() {
        val offenders = sources().filter { file ->
            file.name != "AppDimens.kt" && file.readText().contains("start = PagePadding, top = ")
        }
        assertEquals("这些页面又自己拼了一遍页面内边距：$offenders", 0, offenders.size)
    }

    @Test
    fun 收口之后各页面都在用同一套内边距() {
        val users = sources().count { it.readText().contains("pageContentPadding(") }
        // 首页、规则、云规则列表、云规则页、设置、诊断、记录、候选、应用列表、主题设置 —— 少一个就说明有人漏迁
        assertTrue("只有 $users 个文件在用统一内边距", users >= 10)
    }

    @Test
    fun 页头与列表共用同一套左右留白() {
        val pad = File("src/main/java/io/github/hypercopy/ui/framework/AppDimens.kt").readText()
        assertTrue(pad.contains("fun pageContentPadding("))
        assertTrue(pad.contains("fun Modifier.pageHeaderPadding("))
        // 页头那份的左右留白必须来自 PagePadding，不能另写一个数
        val header = pad.substringAfter("fun Modifier.pageHeaderPadding")
        assertTrue(header.contains("start = PagePadding") && header.contains("end = PagePadding"))
    }
}
