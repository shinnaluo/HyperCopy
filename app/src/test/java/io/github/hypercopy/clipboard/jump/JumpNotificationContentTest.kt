package io.github.hypercopy.clipboard.jump

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JumpNotificationContentTest {

    private fun content(
        appLabel: String = "淘宝",
        jumpTitle: String = "商品页",
        choiceCount: Int = 1,
        collapsed: Boolean = false,
        moreSuffix: String = "",
    ) = jumpNotificationContent(
        appLabel = appLabel,
        jumpTitle = jumpTitle,
        choiceCount = choiceCount,
        collapsed = collapsed,
        fallbackTitle = "跳转",
        fallbackText = "点按跳转到目标应用",
        moreSuffix = moreSuffix,
        expireMillis = 5_000L,
        smallExpireMillis = 5_000L,
        choiceExpireMillis = 8_000L,
    )

    @Test
    fun `取不到应用名时退回通用标题`() {
        assertEquals("跳转", content(appLabel = "").title)
    }

    @Test
    fun `取不到规则标题时退回通用正文`() {
        assertEquals("点按跳转到目标应用", content(jumpTitle = "").content)
    }

    @Test
    fun `有候选时正文接上条数后缀`() {
        val layout = content(choiceCount = 3, moreSuffix = "，共 3 个目标")
        assertEquals("商品页，共 3 个目标", layout.content)
    }

    @Test
    fun `单候选不追加后缀`() {
        assertEquals("商品页", content().content)
    }

    @Test
    fun `收成小岛时不挂按钮`() {
        assertFalse(content(choiceCount = 3, collapsed = true).showActions)
        assertTrue(content(choiceCount = 3).showActions)
    }

    @Test
    fun `超时跟着阶段走并多留一秒余量`() {
        // 单候选：正常 5 秒，不留余量（这条不会再重发）
        assertEquals(5_000L, content().windowMillis)
        // 多候选大岛：8 秒 + 1 秒，避免重发前被系统撤掉闪一下
        assertEquals(9_000L, content(choiceCount = 2).windowMillis)
        // 小岛：5 秒 + 1 秒
        assertEquals(6_000L, content(choiceCount = 2, collapsed = true).windowMillis)
    }
}