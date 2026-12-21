package io.github.hypercopy.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.SmsMessage
import android.provider.Telephony
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.settings.SettingsRepository

/**
 * 两条入口都汇到这里，正文解析完交给 [SmsCodeDispatcher]。
 *
 * [SmsCodeReceiver] 吃系统广播（需要 RECEIVE_SMS 权限，且可能被厂商的「通知类短信」限制拦掉）；
 * [SmsCodeBridgeReceiver] 吃 system_server 里 hook 转发过来的同一条短信（不需要权限，也不受厂商限制）。
 * 两条都开着时同一条短信会到两次，[SmsCodeDispatcher] 里按验证码去重。
 */
class SmsCodeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (!SettingsRepository(context).readSmsCodeEnabled()) return
        val pending = goAsync()
        Thread {
            try {
                val extras = intent.extras ?: return@Thread
                val pdus = extras.get("pdus") as? Array<*> ?: return@Thread
                val format = extras.getString("format")
                // 长短信会拆成多段，拼起来才是完整正文
                val body = buildString {
                    for (pdu in pdus) {
                        val bytes = pdu as? ByteArray ?: continue
                        val message = runCatching { SmsMessage.createFromPdu(bytes, format) }.getOrNull()
                        append(message?.displayMessageBody.orEmpty())
                    }
                }
                if (body.isBlank()) return@Thread
                val sender = (pdus.firstOrNull() as? ByteArray)?.let { bytes ->
                    runCatching { SmsMessage.createFromPdu(bytes, format)?.displayOriginatingAddress }.getOrNull()
                }.orEmpty()
                // 先记「收到过这条短信」，再进验证码处理：顺序反过来时，认不出码的短信
                // 在记录里就只剩下一条「未识别」，正文本身看不到
                SmsInboxRecorder.record(context, body, sender)
                SmsCodeDispatcher.dispatch(context, body, sender)
            } catch (throwable: Throwable) {
                HyperLog.d(TAG, "handle sms broadcast failed", throwable)
            } finally {
                pending.finish()
            }
        }.start()
    }

    private companion object {
        const val TAG = HyperLog.TAG
    }
}

/** system_server 侧收到 SMS_RECEIVED 后转发过来，包名显式指定，外部应用发不进来。 */
class SmsCodeBridgeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Config.ACTION_SMS_CODE_DETECTED) return
        val body = intent.getStringExtra(Config.EXTRA_SMS_BODY).orEmpty()
        if (body.isBlank()) return
        val sender = intent.getStringExtra(Config.EXTRA_SMS_SENDER).orEmpty()
        val pending = goAsync()
        Thread {
            try {
                SmsInboxRecorder.record(context, body, sender)
                SmsCodeDispatcher.dispatch(context, body, sender)
            } finally {
                pending.finish()
            }
        }.start()
    }
}