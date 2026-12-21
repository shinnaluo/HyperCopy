package io.github.hypercopy.sms

import android.os.SystemClock

/**
 * 刚提取出来的那个码，留一小会儿给「拦掉短信应用自己的通知」用。
 *
 * 短信应用弹通知和我们的提取是两条并行的事：谁先谁后不确定，所以这里只记「最近认出的码」，
 * 通知监听那边看到正文里带着这个码就把那条通知撤掉。过一段时间自动失效——
 * 用户二十分钟后收到的另一条码不该被早先的标记连坐。
 */
object SmsCodeEcho {

    /** 认出的码在多久内算「刚认出的」。短信应用弹通知一般在几秒内。 */
    private const val WINDOW_MILLIS = 20_000L

    private var code: String? = null
    private var at: Long = 0L

    @Synchronized
    fun remember(value: String) {
        if (value.isBlank()) return
        code = value
        at = SystemClock.elapsedRealtime()
    }

    /** [text] 里是否出现了刚认出的那个码。过期或没记过一律 false。 */
    @Synchronized
    fun matches(text: String): Boolean {
        val current = code ?: return false
        if (SystemClock.elapsedRealtime() - at > WINDOW_MILLIS) return false
        return text.contains(current)
    }
}
