package io.github.hypercopy

import io.github.hypercopy.data.systemlink.USERS_CACHE_TTL_MILLIS
import io.github.hypercopy.data.systemlink.usersCacheFresh
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 系统用户列表的缓存窗口。
 *
 * `pm list users` 要走一次 su / app_process，几十到几百毫秒。候选页是在组合里问这件事的，
 * 那一次就是首帧——缓存失效的边界如果写松了（比如永远算失效），页面每次都要等一个 shell 进程。
 */
class SystemLinkUsersCacheTest {

    @Test
    fun `窗口内直接用缓存`() {
        val now = 1_000_000L
        assertTrue(usersCacheFresh(now, now))
        assertTrue(usersCacheFresh(now - USERS_CACHE_TTL_MILLIS + 1, now))
    }

    @Test
    fun `到点就重新问`() {
        val now = 1_000_000L
        assertFalse(usersCacheFresh(now - USERS_CACHE_TTL_MILLIS, now))
        assertFalse(usersCacheFresh(now - USERS_CACHE_TTL_MILLIS - 1, now))
    }

    @Test
    fun `时间倒退不算新鲜`() {
        // 用户改系统时间时 now 可能小于记录时间，这种缓存不可信，重问一次
        assertFalse(usersCacheFresh(1_000_001L, 1_000_000L))
    }

    @Test
    fun `readUsers 先查缓存再 fork`() {
        val source = File("src/main/java/io/github/hypercopy/data/systemlink/SystemLinkRepository.kt").readText()
        val body = source.substringAfter("fun readUsers(")
        val cacheCheck = body.indexOf("usersCacheFresh")
        val shell = body.indexOf("runFirstSuccessful")
        assertTrue("readUsers 里找不到缓存判断", cacheCheck >= 0)
        assertTrue("缓存判断必须在 fork 之前", cacheCheck in 0 until shell)
        assertTrue("窗口不该比装包检查长太多", USERS_CACHE_TTL_MILLIS <= 60_000L)
    }
}
