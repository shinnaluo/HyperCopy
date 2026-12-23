package io.github.hypercopy.data.rules

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `RuleRepository` 的读复用窗口只在「同一次事件里连着读」成立。
 *
 * `statCache` 挂在实例上，写盘却可能发生在另一个实例：剪贴板链路常驻一个仓库，
 * 设置页/规则页各自 remember 一个。以前只看时间戳，A 实例改完规则后 B 实例 500ms
 * 内再读，还会拿到改之前的列表——刚被关掉的规则照样跳一次。这里用写盘代兜住它。
 */
class RuleStatCacheGenerationTest {

    @Test
    fun `同一代且窗口内可以复用`() {
        assertTrue(statCacheReusable(cachedAt = 1_000L, cachedGeneration = 3, currentGeneration = 3, now = 1_200L))
    }

    @Test
    fun `别的实例落过盘就作废`() {
        // 缓存是 100ms 前取的、还在 500ms 窗口内，但期间已经有过一次写入
        assertFalse(statCacheReusable(cachedAt = 1_000L, cachedGeneration = 3, currentGeneration = 4, now = 1_100L))
    }

    @Test
    fun `窗口过期即使没写过也不复用`() {
        assertFalse(statCacheReusable(cachedAt = 1_000L, cachedGeneration = 3, currentGeneration = 3, now = 1_501L))
    }

    @Test
    fun `窗口边界按开区间算`() {
        val ttl = RuleRepository.STAT_CACHE_TTL_MILLIS
        assertTrue(statCacheReusable(0L, 1, 1, ttl - 1))
        assertFalse(statCacheReusable(0L, 1, 1, ttl))
    }
}
