package io.github.hypercopy

import io.github.hypercopy.data.update.compareVersionStrings
import io.github.hypercopy.data.update.isSameVersion
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「这一版是不是同一版」只能有一把尺子。
 *
 * 更新检查判「有没有新版本」是比数字段（`v1.252` 和 `1.252` 一样），而弹窗前判「是不是跳过过的
 * 那一版」以前是直接比字符串。tag 少个 `v`、或者补成 `v1.252.0`，同一版就会被当成新版又弹一次——
 * 用户明明已经点过「跳过此版本」。这里钉住两边共用 [compareVersionStrings]。
 */
class UpdateVersionCompareTest {

    private fun source(path: String): String? = File(path).takeIf { it.exists() }?.readText()

    @Test
    fun `同一版的不同写法算同一版`() {
        assertTrue(isSameVersion("v1.252", "1.252"))
        assertTrue(isSameVersion("1.252", "v1.252"))
        assertTrue(isSameVersion("v1.252", "v1.252.0"))
        assertTrue(isSameVersion(" v1.252 ", "v1.252"))
    }

    @Test
    fun `不同版本不算同一版`() {
        assertFalse(isSameVersion("v1.253", "v1.252"))
        assertFalse(isSameVersion("v1.252.1", "v1.252"))
        assertFalse(isSameVersion("v2.0", "v1.999"))
    }

    @Test
    fun `没跳过时不等于任何版本`() {
        assertFalse(isSameVersion("v1.252", ""))
        assertFalse(isSameVersion("", "v1.252"))
        assertFalse(isSameVersion("", ""))
    }

    @Test
    fun `比较方向仍然正确`() {
        assertTrue(compareVersionStrings("v1.253", "v1.252") > 0)
        assertTrue(compareVersionStrings("v1.252", "v1.253") < 0)
        assertEquals(0, compareVersionStrings("v1.252", "1.252"))
    }

    @Test
    fun `两处判断都走同一个函数`() {
        val repository = source("src/main/java/io/github/hypercopy/data/update/UpdateRepository.kt") ?: return
        assertTrue(
            "判有没有新版本要调共享的比较函数",
            repository.contains("compareVersionStrings(release.version, currentVersion) > 0"),
        )
        assertFalse(
            "比较实现只该留一份，别在仓库里再写一个私有版本",
            repository.contains("private fun compareVersions("),
        )

        val screen = source("src/main/java/io/github/hypercopy/ui/framework/AppScreen.kt") ?: return
        assertTrue(
            "弹窗前判「跳过过的版本」也要走同一个函数",
            screen.contains("isSameVersion(result.release.version, skipped)"),
        )
        assertFalse(
            "别再直接比字符串：tag 换个写法就会把跳过过的版本又弹一次",
            screen.contains("result.release.version != skipped"),
        )
    }
}
