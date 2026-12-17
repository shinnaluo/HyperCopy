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
}
