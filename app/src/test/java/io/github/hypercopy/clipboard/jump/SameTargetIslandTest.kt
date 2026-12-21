package io.github.hypercopy.clipboard.jump

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 同一条链接不再连上两次岛。
 *
 * 夸克网盘这类 App 复制分享时会写两次剪贴板：先写纯链接，紧接着写一整段
 * 「我用夸克网盘分享了…链接：https://…」。两次文本不同，上层的文本去重挡不住，
 * 于是同一条链接连弹两次岛。落点相同时按这个判：还挂着就不再弹。
 */
class SameTargetIslandTest {

    @Test
    fun `同一个地址算同一条`() {
        assertTrue(
            PendingJumpCoordinator.sameTarget(
                "https://pan.quark.cn/s/abcdef",
                "https://pan.quark.cn/s/abcdef",
            ),
        )
    }

    @Test
    fun `末尾斜杠不算区别`() {
        assertTrue(
            PendingJumpCoordinator.sameTarget(
                "https://pan.quark.cn/s/abcdef/",
                "https://pan.quark.cn/s/abcdef",
            ),
        )
    }

    @Test
    fun `不同地址各自上岛`() {
        assertFalse(
            PendingJumpCoordinator.sameTarget(
                "https://pan.quark.cn/s/aaaaaaaa",
                "https://pan.quark.cn/s/bbbbbbbb",
            ),
        )
        // 同一路径不同参数：是不同的页面，不能当成一条吞掉
        assertFalse(
            PendingJumpCoordinator.sameTarget(
                "https://example.com/i?id=1",
                "https://example.com/i?id=2",
            ),
        )
    }

    @Test
    fun `带片段和不带片段算同一条`() {
        // 夸克分享链接带 #/list/share 前端路由，两次写入一个有片段、一个没有，仍是同一页
        assertTrue(
            PendingJumpCoordinator.sameTarget(
                "https://pan.quark.cn/s/86e98a1c8c93#/list/share",
                "https://pan.quark.cn/s/86e98a1c8c93",
            ),
        )
    }

    @Test
    fun `scheme 与域名大小写不算区别`() {
        assertTrue(
            PendingJumpCoordinator.sameTarget(
                "HTTPS://Pan.Quark.CN/s/abcdef",
                "https://pan.quark.cn/s/abcdef",
            ),
        )
    }

    @Test
    fun `落点不带地址时退回原文里的链接`() {
        // 云取这类规则只按包名拉起 App，Intent 里没有 data；两次写入文本不同，
        // 只能靠剪贴板原文里那个链接认出是同一件事
        val noUrl: String? = null
        val plain = PendingJumpCoordinator.targetKey(noUrl, "https://pan.quark.cn/s/86e98a1c8c93#/list/share")
        val share = PendingJumpCoordinator.targetKey(
            noUrl,
            "我用夸克网盘分享了「一墨工具」，点击链接即可保存。链接：https://pan.quark.cn/s/86e98a1c8c93#/list/share 复制链接打开",
        )
        assertEquals(plain, share)
        assertTrue(PendingJumpCoordinator.sameTarget(plain, share))
    }

    @Test
    fun `原文里没有链接时说不清`() {
        val noUrl: String? = null
        assertEquals(null, PendingJumpCoordinator.targetKey(noUrl, "只是一段普通文本"))
    }

    @Test
    fun `地址说不清时不吞`() {
        assertFalse(PendingJumpCoordinator.sameTarget(null, "https://example.com/a"))
        assertFalse(PendingJumpCoordinator.sameTarget("https://example.com/a", null))
        assertFalse(PendingJumpCoordinator.sameTarget("", "https://example.com/a"))
        assertFalse(PendingJumpCoordinator.sameTarget("   ", "https://example.com/a"))
    }
}
