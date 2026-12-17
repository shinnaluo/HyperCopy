package io.github.hypercopy.ui.pages.rules

import org.junit.Assert.assertEquals
import org.junit.Test

class CloudBatchMessageTest {
    @Test
    fun `全部写进去就说已添加`() {
        assertEquals(
            CloudBatchMessage.AllChanged,
            cloudBatchMessage(CloudBatchTally(changed = 3), sms = false),
        )
    }

    @Test
    fun `全是已是最新就别报已添加零条`() {
        assertEquals(
            CloudBatchMessage.AllLatest,
            cloudBatchMessage(CloudBatchTally(unchanged = 4), sms = false),
        )
    }

    @Test
    fun `有装上的也有没装上的要报失败数`() {
        assertEquals(
            CloudBatchMessage.Partial,
            cloudBatchMessage(CloudBatchTally(changed = 2, failed = 1), sms = false),
        )
        assertEquals(
            CloudBatchMessage.Partial,
            cloudBatchMessage(CloudBatchTally(changed = 1, unchanged = 2, failed = 3), sms = false),
        )
    }

    @Test
    fun `整批失败要有独立说法`() {
        assertEquals(
            CloudBatchMessage.AllFailed,
            cloudBatchMessage(CloudBatchTally(failed = 5), sms = false),
        )
    }

    @Test
    fun `短信包只看有没有包没装上`() {
        assertEquals(CloudBatchMessage.SmsDone, cloudBatchMessage(CloudBatchTally(changed = 2, keywords = 9), sms = true))
        assertEquals(
            CloudBatchMessage.SmsPartial,
            cloudBatchMessage(CloudBatchTally(changed = 1, keywords = 4, failed = 1), sms = true),
        )
    }
}
