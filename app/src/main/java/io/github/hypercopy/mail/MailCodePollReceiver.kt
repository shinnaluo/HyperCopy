package io.github.hypercopy.mail

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.hypercopy.data.AppIoScope
import kotlinx.coroutines.launch

/**
 * 闹钟到点后的入口。
 *
 * 广播接收不能在主线程上跑网络，`goAsync()` 拿一张「还没结束」的牌，后台线程跑完再 finish，
 * 否则进程可能在 IMAP 还没读完时被系统回收。
 */
class MailCodePollReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        // 闹钟每次都新起一个线程，IMAP 那一步可能要跑好几秒：交给 AppIoScope 的 IO 池，
        // 免得闹钟密集时线程数跟着涨，也省掉一次建线程的开销。
        AppIoScope.launch {
            try {
                MailCodePoller.pollNow(context)
            } finally {
                runCatching { pending.finish() }
            }
        }
    }
}