package io.github.hypercopy.mail

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 闹钟到点后的入口。
 *
 * 广播接收不能在主线程上跑网络，`goAsync()` 拿一张「还没结束」的牌，后台线程跑完再 finish，
 * 否则进程可能在 IMAP 还没读完时被系统回收。
 */
class MailCodePollReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        Thread({
            try {
                MailCodePoller.pollNow(context)
            } finally {
                runCatching { pending.finish() }
            }
        }, "HyperCopy-MailPollAlarm").start()
    }
}