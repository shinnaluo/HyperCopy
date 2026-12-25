package io.github.hypercopy.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.SmsMessage
import android.provider.Telephony
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog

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
        val pending = goAsync()
        Thread {
            try {
                // 拦截和验证码各有自己的总开关，两个都关着才值得直接退出。
                // 这个判断要读拦截配置（一份 JSON 文件 + 解析）和 prefs，必须待在子线程里：
                // 它原来是紧跟在 action 判断后面、goAsync 之前跑的，等于把这条链上唯一的磁盘 IO
                // 留在了广播主线程上，而纯 CPU 的 PDU 解析反倒挪到了子线程——顺序是反的
                if (!SmsIntake.wanted(context)) return@Thread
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
                // 入库时间戳：删短信时靠它定位那一条（同号码同正文的两条时间戳一定不同）
                val timestamp = (pdus.firstOrNull() as? ByteArray)?.let { bytes ->
                    runCatching { SmsMessage.createFromPdu(bytes, format)?.timestampMillis }.getOrNull()
                } ?: 0L
                // 先过拦截闸：命中黑名单且动作是「不处理」时，后面一步都不该发生。
                // 顺序反过来就等于先提取再拦，用户会先收到一条验证码通知再看到「已拦截」
                // 卡槽由系统放在 subscription 里；App 侧没有读订户信息的权限，
                // 转不了就按「不知道」处理——记录里不显示卡号，不瞎猜
                val subId = intent.getIntExtra("subscription", -1)
                val slot = runCatching {
                    if (subId < 0) -1 else android.telephony.SubscriptionManager.getSlotIndex(subId)
                }.getOrDefault(-1)
                if (SmsIntake.handle(context, body, sender)) {
                    SmsCodeDispatcher.dispatch(context, body, sender, timestamp, slot)
                }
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
                if (SmsIntake.handle(context, body, sender)) {
                    SmsCodeDispatcher.dispatch(
                        context,
                        body,
                        sender,
                        intent.getLongExtra(Config.EXTRA_SMS_DATE, 0L),
                        // hook 已经替我们算好卡槽：这一步在 App 侧受权限限制，系统进程里没有
                        intent.getIntExtra(Config.EXTRA_SMS_SLOT, -1),
                    )
                }
            } finally {
                pending.finish()
            }
        }.start()
    }
}