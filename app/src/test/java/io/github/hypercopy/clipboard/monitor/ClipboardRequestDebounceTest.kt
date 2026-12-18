package io.github.hypercopy.clipboard.monitor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 透明 Activity 的请求防抖。
 *
 * 防抖窗口算的是「隔了多久」，所以必须用单调时钟。以前用墙上时钟：校时或手动改时间往回跳一次，
 * `now - last` 就是负数，负数小于窗口等于「刚请求过」——之后每一次复制都被吞掉，
 * 一直到真实时间追上那个旧值为止。表现就是复制链接后一直没反应。
 */
class ClipboardRequestDebounceTest {

    @Test
    fun `窗口内第二次不请求`() {
        assertFalse(shouldRequestNow(now = 10_000L, lastRequestAt = 9_500L, debounceMillis = 800L))
    }

    @Test
    fun `过了窗口就放行`() {
        assertTrue(shouldRequestNow(now = 10_800L, lastRequestAt = 10_000L, debounceMillis = 800L))
    }

    @Test
    fun `时钟回退不能吞请求`() {
        // 上一次请求记的是 3_600_000，这次换算出来只有 5_000（改过时间 / 刚重启）
        assertTrue(shouldRequestNow(now = 5_000L, lastRequestAt = 3_600_000L, debounceMillis = 800L))
    }

    @Test
    fun `从没请求过就直接放行`() {
        assertTrue(shouldRequestNow(now = 5_000L, lastRequestAt = 0L, debounceMillis = 800L))
    }
}
