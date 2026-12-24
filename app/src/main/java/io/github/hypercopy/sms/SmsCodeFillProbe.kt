package io.github.hypercopy.sms

import android.content.Context
import io.github.hypercopy.Config

/**
 * 记下最近一次「填入」的结果，供诊断页回答「为什么这次没填进去」。
 *
 * 以前这条链路是黑箱：用户说没反应，只能让他去抓 logcat。现在 hook 侧把原因码写在
 * 有序广播的 resultData 上，这里落在独立 prefs 里——不跟设置混在一起，清设置不会误删，
 * 也不占活动记录（那不是用户要看的历史，是排查用的现场）。
 *
 * 只存两样东西：发生时间与原因码。码本身不落盘，这里没有泄露验证码的风险。
 */
object SmsCodeFillProbe {

    private const val PREFS_NAME = "hypercopy_fill_probe"
    private const val KEY_AT = "at"
    private const val KEY_REASON = "reason"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** @param reason hook 侧回传的原因码；空串按「不知道」处理，只记时间。 */
    fun record(context: Context, reason: String) {
        runCatching {
            prefs(context).edit()
                .putLong(KEY_AT, System.currentTimeMillis())
                .putString(KEY_REASON, reason)
                .apply()
        }
    }

    /** 最近一次填入的时间戳（毫秒）；从没填过返回 0。 */
    fun lastAt(context: Context): Long = runCatching {
        prefs(context).getLong(KEY_AT, 0L)
    }.getOrDefault(0L)

    /** 最近一次填入的原因码；从没填过返回空串。 */
    fun lastReason(context: Context): String = runCatching {
        prefs(context).getString(KEY_REASON, "").orEmpty()
    }.getOrDefault("")

    /** 这次填进去了没有。原因码里只有 [Config.INJECT_REASON_OK] 和 `submitted` 算成功。 */
    fun isSuccess(reason: String): Boolean =
        reason == Config.INJECT_REASON_OK || reason == Config.INJECT_REASON_SUBMITTED

    /** 这次是不是连回车一起按了。 */
    fun isSubmitted(reason: String): Boolean = reason == Config.INJECT_REASON_SUBMITTED
}
