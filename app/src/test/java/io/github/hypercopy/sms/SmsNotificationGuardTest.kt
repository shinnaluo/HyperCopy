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
                matchesMessage = true,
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
                matchesMessage = true,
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
                matchesMessage = true,
            ),
        )
    }

    @Test
    fun `known sms package is suppressed when system cannot name the default`() {
        // 部分定制 ROM 的 getDefaultSmsPackage 返回 null：此时按已知短信应用包名兜底，
        // 否则这个开关在那些机器上永远不生效
        assertTrue(
            SmsNotificationGuard.shouldSuppress(
                enabled = true,
                defaultSmsPackage = null,
                packageName = "com.android.mms",
                matchesMessage = true,
            ),
        )
        assertTrue(
            SmsNotificationGuard.shouldSuppress(
                enabled = true,
                defaultSmsPackage = "",
                packageName = "com.miui.smsextra",
                matchesMessage = true,
            ),
        )
    }

    @Test
    fun `unknown package stays when system cannot name the default`() {
        assertFalse(
            SmsNotificationGuard.shouldSuppress(
                enabled = true,
                defaultSmsPackage = null,
                packageName = "com.tencent.mm",
                matchesMessage = true,
            ),
        )
    }

    @Test
    fun `explicit default sms package wins over the known list`() {
        // 系统答得出默认短信应用时，以它为准：装了两个短信应用也不会把非默认那个的通知撤掉
        assertFalse(
            SmsNotificationGuard.shouldSuppress(
                enabled = true,
                defaultSmsPackage = "com.google.android.apps.messaging",
                packageName = "com.android.mms",
                matchesMessage = true,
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
                matchesMessage = false,
            ),
        )
    }
}
