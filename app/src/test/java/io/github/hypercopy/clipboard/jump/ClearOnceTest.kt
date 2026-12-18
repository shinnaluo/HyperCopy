package io.github.hypercopy.clipboard.jump

import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Shizuku 那条路上「回执」和「超时」是两条独立来源，一次跳只能落地一回。
 */
class ClearOnceTest {

    @Test
    fun `只有第一个能拿到`() {
        val once = ClearOnce()
        assertTrue(once.claim())
        assertFalse(once.claim())
        assertFalse(once.claim())
    }

    @Test
    fun `并发抢也只有一条成功`() {
        val once = ClearOnce()
        val winners = AtomicInteger(0)
        val start = CountDownLatch(1)
        val threads = (1..8).map {
            Thread {
                start.await()
                if (once.claim()) winners.incrementAndGet()
            }.apply { start() }
        }
        start.countDown()
        threads.forEach { it.join() }
        assertEquals(1, winners.get())
    }
}
