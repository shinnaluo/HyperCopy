package io.github.hypercopy.ui.pages.diagnostics

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 诊断页「系统链接」那一栏必须读系统链接自己的用户号。
 *
 * 这条读错了界面上完全看不出来：诊断页照样显示「可交 user N」、照样能点，只是测的是另一个
 * 用户空间，和真正复制链接时的行为对不上。`DiagnosticsConfig` 里几个字段都是从仓库里各取一个
 * 键，复制上一行改一半是最容易发生的写法，所以直接对着源码守一句。
 *
 * 读不到源文件时（不在模块目录下跑）直接跳过，不让它变成一条假失败。
 */
class DiagnosticsConfigSourceTest {

    private val file = File("src/main/java/io/github/hypercopy/ui/pages/diagnostics/DiagnosticsCards.kt")

    @Test
    fun systemLinkUserIdReadsSystemLinkSetting() {
        if (!file.exists()) return
        val line = file.readLines().firstOrNull { it.trimStart().startsWith("systemLinkUserId =") }
        assertTrue("DiagnosticsConfig 里没有 systemLinkUserId 字段", line != null)
        val assignment = line.orEmpty()
        assertTrue(
            "系统链接的用户号必须读 readSystemLinkUserId()：$assignment",
            assignment.contains("readSystemLinkUserId()"),
        )
        assertTrue(
            "系统链接的用户号不能读分身检测的键：$assignment",
            !assignment.contains("readClonedAppUserId()"),
        )
    }
}
