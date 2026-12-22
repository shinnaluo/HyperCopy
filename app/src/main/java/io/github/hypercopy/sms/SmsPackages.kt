package io.github.hypercopy.sms

/**
 * 常见短信应用的包名。
 *
 * 系统能答出「默认短信应用」时以它为准；答不出来的时候（部分定制 ROM 的
 * `Telephony.Sms.getDefaultSmsPackage` 返回 null，尤其是在还没有设置默认短信应用、
 * 只装了系统自带那个的情况下）用这张表兜底。
 *
 * 表里只放「就是短信应用」的包名，不放推送、通讯录这类会被误撤的。
 */
object SmsPackages {

    private val ALL = setOf(
        "com.android.mms",
        "com.android.messaging",
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.oneplus.mms",
        "com.miui.smsextra",
    )

    val known: Set<String> get() = ALL
}
