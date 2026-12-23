package io.github.hypercopy.ui.pages.rules

import org.junit.Assert.assertEquals
import org.junit.Test

class CloudBatchTallyRecordTest {
    @Test
    fun `按三档分别累加`() {
        var tally = CloudBatchTally()
        tally = tally.record(CloudInstallOutcome.Changed).record(CloudInstallOutcome.Changed)
        tally = tally.record(CloudInstallOutcome.Unchanged)
        tally = tally.record(CloudInstallOutcome.Failed)
        assertEquals(2, tally.changed)
        assertEquals(1, tally.unchanged)
        assertEquals(1, tally.failed)
    }

    @Test
    fun `失败不算进已是最新`() {
        val tally = CloudBatchTally().record(CloudInstallOutcome.Failed)
        assertEquals(0, tally.unchanged)
        assertEquals(CloudBatchMessage.AllFailed, cloudBatchMessage(tally, sms = false))
    }

    @Test
    fun `累加不动包数与关键词`() {
        val tally = CloudBatchTally(packs = 2, keywords = 7).record(CloudInstallOutcome.Changed)
        assertEquals(2, tally.packs)
        assertEquals(7, tally.keywords)
        assertEquals(1, tally.changed)
    }

    @Test
    fun `带词数的结果把词数一起记进账`() {
        var tally = CloudBatchTally()
        tally = tally.record(CloudInstallResult(CloudInstallOutcome.Changed, keywords = 3))
        tally = tally.record(CloudInstallResult(CloudInstallOutcome.Changed, keywords = 2))
        assertEquals(2, tally.changed)
        assertEquals(5, tally.keywords)
    }

    @Test
    fun `失败那条的词数不进账`() {
        // 装失败时 installOne 只报 Failed、不带词数；真失败却记上词数会让「新增 N 个词」虚高
        val tally = CloudBatchTally().record(CloudInstallResult(CloudInstallOutcome.Failed))
        assertEquals(1, tally.failed)
        assertEquals(0, tally.keywords)
    }
}
