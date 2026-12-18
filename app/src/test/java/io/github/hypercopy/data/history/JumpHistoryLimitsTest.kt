package io.github.hypercopy.data.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 跳转历史里链接的存储长度。
 *
 * 历史页点一条记录会把 `link` 复制到剪贴板。以前上限 180 字，淘宝/京东那种带一长串跟踪参数的
 * 分享链接经常正好切在半截参数上，复制出去的是一个打不开的地址。
 */
class JumpHistoryLimitsTest {

    private fun longUrl(length: Int): String {
        val prefix = "https://item.taobao.com/item.htm?id=42&ut_sk="
        return prefix + "a".repeat((length - prefix.length).coerceAtLeast(0))
    }

    @Test
    fun `两百字的分享链接不该被切`() {
        val url = longUrl(220)
        assertEquals(url, clipJumpLink(url))
    }

    @Test
    fun `超过上限才裁到上限`() {
        val url = longUrl(JUMP_LINK_MAX_LENGTH + 500)
        val clipped = clipJumpLink(url)
        assertEquals(JUMP_LINK_MAX_LENGTH, clipped.length)
        assertTrue(clipped.startsWith("https://item.taobao.com/item.htm?id=42"))
    }

    @Test
    fun `上限要明显大于老的 180`() {
        assertTrue(JUMP_LINK_MAX_LENGTH >= 1024)
    }
}
