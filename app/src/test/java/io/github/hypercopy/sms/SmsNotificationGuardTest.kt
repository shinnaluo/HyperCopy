package io.github.hypercopy.sms

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 拦短信应用通知的三个条件：开关、默认短信应用、正文带刚认出的码，缺一个都不能撤。 */
class SmsNotificationGuardTest {

    @Test
    fun `suppresses when all three hold`() {
        assertTrue(
            SmsNotificationGuard.shouldSuppress(
                enabled = true,
                defaultSmsPackage = "com.android.mms",
                packageName = "com.android.mms",
                hasRecentCode = true,
            ),
        )
    }

    @Test
    fun `switch off never suppresses`() {
        assertFalse(
            SmsNotificationGuard.shouldSuppress(
                enabled = false,
                defaultSmsPackage = "com.android.mms",
                packageName = "com.android.mms",
                hasRecentCode = true,
            ),
        )
    }

    @Test
    fun `other apps are left alone`() {
        assertFalse(
            SmsNotificationGuard.shouldSuppress(
                enabled = true,
                defaultSmsPackage = "com.android.mms",
                packageName = "com.tencent.mm",
                hasRecentCode = true,
            ),
        )
    }

    @Test
    fun `unknown default sms package suppresses nothing`() {
        assertFalse(
            SmsNotificationGuard.shouldSuppress(
                enabled = true,
                defaultSmsPackage = null,
                packageName = "com.android.mms",
                hasRecentCode = true,
            ),
        )
        assertFalse(
            SmsNotificationGuard.shouldSuppress(
                enabled = true,
                defaultSmsPackage = "",
                packageName = "com.android.mms",
                hasRecentCode = true,
            ),
        )
    }

    @Test
    fun `notification without the code stays`() {
        assertFalse(
            SmsNotificationGuard.shouldSuppress(
                enabled = true,
                defaultSmsPackage = "com.android.mms",
                packageName = "com.android.mms",
                hasRecentCode = false,
            ),
        )
    }
}
