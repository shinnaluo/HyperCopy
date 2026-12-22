package io.github.hypercopy.sms

import android.content.Context
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.settings.SettingsRepository

/**
 * 提取到码以后，把短信应用已经弹出来的那条通知撤掉。
 *
 * 为什么不能只靠 [io.github.hypercopy.mail.MailCodeNotificationListener] 的
 * `onNotificationPosted` 回调：那个回调只在通知**刚发出来**的时候来一次。实际时序是
 * 「短信到了 → 短信应用立刻弹通知（百来毫秒）→ 我们的进程可能还在启动 → 提取出码」，
 * 通知几乎总是先到。回调来的那一刻 [SmsCodeEcho] 里还没有码，判不出该不该撤，
 * 而且这条通知再也不会回调第二次——所以按老写法，这个开关在真机上基本等于没开。
 *
 * 这里补的是反方向：码出来之后主动扫一遍当前挂着的通知，谁带着这个码就撤谁。
 * 两个方向都覆盖，先到后到都能撤掉。
 */
object SmsNotificationSuppressor {

    /** 已连接的通知监听服务；没连上（用户没给通知使用权）时为 null。 */
    @Volatile
    private var service: NotificationListenerService? = null

    fun attach(listener: NotificationListenerService) {
        service = listener
    }

    fun detach(listener: NotificationListenerService) {
        if (service === listener) service = null
    }

    /** 通知使用权有没有给。没给的话「拦掉短信应用通知」必然无效，界面上要说清楚。 */
    fun isConnected(): Boolean = service != null

    /**
     * 扫一遍当前挂着的通知，把带着 [code] 的短信应用通知撤掉。
     *
     * @return 撤掉的条数；没开开关、没连上监听、没有匹配项都返回 0
     */
    fun sweep(context: Context, code: String): Int {
        if (code.isBlank()) return 0
        return sweepMatching(context) { notification ->
            SmsNotificationText.containsCode(notification, code)
        }
    }

    /**
     * 短信被拦截规则判成「不处理」时，把短信应用弹出来的那条通知也撤掉。
     *
     * 只说「不处理」却不撤通知，用户看到的效果就是「拦了个寂寞」：记录页里有这条拦截记录，
     * 通知栏里照旧躺着同一条短信。通知正文常被截断，所以用正文开头一段做匹配，
     * 不用整条正文比。
     *
     * @return 撤掉的条数
     */
    fun sweepBlocked(context: Context, body: String): Int {
        val snippet = body.trim().take(BLOCK_MATCH_CHARS)
        if (SmsNotificationText.squash(snippet).length < MIN_BLOCK_MATCH_CHARS) return 0
        return sweepMatching(context) { notification ->
            SmsNotificationText.containsSnippet(notification, snippet)
        }
    }

    private fun sweepMatching(
        context: Context,
        matches: (android.app.Notification) -> Boolean,
    ): Int {
        val settings = SettingsRepository(context)
        if (!settings.readSmsSuppressNotification()) return 0
        val listener = service ?: run {
            HyperLog.d(TAG, "sms notification sweep skipped: listener not connected")
            return 0
        }
        val defaultSms = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
        val active = runCatching { listener.activeNotifications }.getOrNull() ?: return 0
        var cancelled = 0
        active.forEach { posted ->
            val notification = posted.notification ?: return@forEach
            val suppress = SmsNotificationGuard.shouldSuppress(
                enabled = true,
                defaultSmsPackage = defaultSms,
                packageName = posted.packageName,
                matchesMessage = matches(notification),
            )
            if (!suppress) return@forEach
            val ok = runCatching { listener.cancelNotification(posted.key) }.isSuccess
            if (ok) cancelled++
            HyperLog.d(TAG, "sms notification swept key=${posted.key} ok=$ok")
        }
        return cancelled
    }

    /** 取正文开头这么多字做匹配：通知里的正文本来就会被截断。 */
    private const val BLOCK_MATCH_CHARS = 24

    /** 少于这么多字就不做了：太短容易匹配到别的通知。 */
    private const val MIN_BLOCK_MATCH_CHARS = 6

    private const val TAG = HyperLog.TAG
}
