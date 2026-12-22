package io.github.hypercopy.sms

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.settings.SettingsRepository

/**
 * 提取成功后把这条短信删掉。
 *
 * 权限不在我们这边：普通应用没有写短信库的权限（`WRITE_SMS` 只发给默认短信应用），
 * 所以这里只是「发个请求」，真正执行的是 system_server 侧的 [Config.ACTION_DELETE_SMS] 接收器。
 *
 * 定位用「号码 + 入库时间戳」。不用正文：正文里可能有不可见字符、长短信被拼接过，
 * 而时间戳取自同一条 PDU 的 `getTimestampMillis()`，两边天然一致。
 */
object SmsDeleter {

    /**
     * @param timestampMillis 这条短信的时间，来自 `SmsMessage.getTimestampMillis()`
     * @param body 短信正文。短信库里的 `date` 是「入库时间」，和 PDU 里的时间戳常常差几秒，
     *        只靠号码+时间戳定位会一条都删不掉；正文是同一份 PDU 拼出来的，用来做首选判据。
     * @return 是否真的删掉了一行。hook 没装、没重启、或者系统拒绝时都会是 false——
     *         调用方只用来记日志，不该在界面上弹失败提示：删不掉不代表验证码没收到。
     */
    fun requestDelete(
        context: Context,
        address: String,
        timestampMillis: Long,
        body: String = "",
    ): Boolean {
        if (address.isBlank() || timestampMillis <= 0L) return false
        if (!SettingsRepository(context).readSmsDeleteAfterCode()) return false

        var deleted = false
        val resultReceiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context, intent: Intent) {
                deleted = resultCode == Activity.RESULT_OK
            }
        }
        val sent = runCatching {
            context.applicationContext.sendOrderedBroadcast(
                Intent(Config.ACTION_DELETE_SMS)
                    // 接收器注册在 system_server 的 Context 上，包名就是 android
                    .setPackage("android")
                    .putExtra(Config.EXTRA_SMS_ADDRESS, address)
                    .putExtra(Config.EXTRA_SMS_DATE, timestampMillis)
                    .putExtra(Config.EXTRA_SMS_BODY, body)
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
                null,
                resultReceiver,
                null,
                Activity.RESULT_CANCELED,
                null,
                null,
            )
        }.onFailure { HyperLog.d(TAG, "request delete sms failed", it) }.isSuccess
        if (!sent) return false
        HyperLog.d(TAG, "delete sms requested, deleted=$deleted")
        return deleted
    }

    private const val TAG = HyperLog.TAG
}
