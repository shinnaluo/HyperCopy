package io.github.hypercopy.clipboard.jump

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
    fun `地址说不清时不吞`() {
        assertFalse(PendingJumpCoordinator.sameTarget(null, "https://example.com/a"))
        assertFalse(PendingJumpCoordinator.sameTarget("https://example.com/a", null))
        assertFalse(PendingJumpCoordinator.sameTarget("", "https://example.com/a"))
        assertFalse(PendingJumpCoordinator.sameTarget("   ", "https://example.com/a"))
    }
}
