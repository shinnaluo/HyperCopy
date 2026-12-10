package io.github.hypercopy.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 记录时效的单测。这一层只操作列表，不碰文件也不碰 Context，所以能在纯 JVM 单测里跑。
 */
class SmsCodeRecordRetentionTest {

    private val now = 1_700_000_000_000L

    private fun record(time: Long, code: String = "123456") = SmsCodeRecord(
        time = time,
        sender = "106900",
        company = "某平台",
        code = code,
        copied = true,
        filled = false,
    )

    @Test
    fun recordWithinWindowIsKept() {
        val fresh = record(now - 60_000)
        assertEquals(listOf(fresh), retainFresh(listOf(fresh), now))
    }

    @Test
    fun recordOlderThanADayIsDropped() {
        val stale = record(now - SmsCodeRecordStore.keepMillis() - 1)
        assertTrue(retainFresh(listOf(stale), now).isEmpty())
    }

    @Test
    fun edgeOfWindowIsKept() {
        val edge = record(now - SmsCodeRecordStore.keepMillis())
        assertEquals(1, retainFresh(listOf(edge), now).size)
    }

    @Test
    fun futureTimestampIsDropped() {
        // 用户把系统时间往前调过，留下的记录时间戳会比现在晚，这种脏数据要丢掉
        val future = record(now + 5_000)
        assertTrue(retainFresh(listOf(future), now).isEmpty())
    }

    @Test
    fun orderIsPreserved() {
        val newest = record(now - 1_000, "111111")
        val older = record(now - 2_000, "222222")
        val stale = record(now - SmsCodeRecordStore.keepMillis() - 1, "333333")
        assertEquals(listOf(newest, older), retainFresh(listOf(newest, older, stale), now))
    }
}