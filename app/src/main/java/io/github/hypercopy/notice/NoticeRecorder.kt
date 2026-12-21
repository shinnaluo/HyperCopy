package io.github.hypercopy.notice

import android.app.Notification
import android.content.Context
import android.service.notification.StatusBarNotification
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.events.EventKind
import io.github.hypercopy.data.events.EventLogRepository
import io.github.hypercopy.data.settings.SettingsRepository

/**
 * 把应用通知记进活动记录。
 *
 * 复用邮箱验证码那条通知监听通道：系统已经给了通知读取权，不必再要一份权限。
 * 只在用户自己打开开关时工作，默认关——记录所有通知比记录短信敏感得多。
 *
 * 记的是「谁发了、标题是什么、正文前 [io.github.hypercopy.data.events.EventEntry.BODY_LIMIT] 字」，
 * 不记图片、不记 extras 里别的字段，也不上传。
 */
object NoticeRecorder {

    /** 同一条通知（同包名 + 同标题 + 同正文）在这个窗口内只记一次。 */
    private const val DEDUP_WINDOW_MILLIS = 60_000L

    /** 最多记着这么多个去重键，超了丢最旧的，免得长跑之后越攒越多。 */
    private const val DEDUP_CAPACITY = 64

    private val recent = object : LinkedHashMap<String, Long>(DEDUP_CAPACITY, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean =
            size > DEDUP_CAPACITY
    }

    /**
     * 处理一条通知。返回 true 表示记下了一条。
     *
     * 出任何异常都吞掉：记通知是旁路，不该影响「验证码能不能提取」这条主路径。
     */
    fun handle(context: Context, posted: StatusBarNotification): Boolean = runCatching {
        val notification = posted.notification ?: return false
        val extras = notification.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
        val body = buildString {
            extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.let { append(it.toString().trim()) }
            if (isEmpty()) extras?.getCharSequence(Notification.EXTRA_TEXT)?.let { append(it.toString().trim()) }
            if (isEmpty()) {
                extras?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
                    ?.joinToString(" ") { it.toString().trim() }
                    ?.let { append(it) }
            }
        }.trim()

        if (!NoticeGate.shouldRecord(
                enabled = SettingsRepository(context).readNoticeRecord(),
                packageName = posted.packageName,
                ownPackage = context.packageName,
                ongoing = notification.flags and Notification.FLAG_ONGOING_EVENT != 0,
                groupSummary = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
                // 标题和正文都空的通知（纯图标、纯进度条）没有记录价值
                hasText = !title.isNullOrEmpty() || body.isNotEmpty(),
            )
        ) {
            return false
        }

        val key = NoticeGate.dedupKey(posted.packageName, title, body)
        val now = System.currentTimeMillis()
        val lastSeenAt = synchronized(recent) { recent[key] }
        if (NoticeGate.isDuplicate(lastSeenAt, now, DEDUP_WINDOW_MILLIS)) return false
        synchronized(recent) { recent[key] = now }

        val label = appLabel(context, posted.packageName)
        EventLogRepository.record(
            context = context,
            kind = EventKind.Notice,
            detail = title?.takeIf { it.isNotEmpty() } ?: label,
            source = label,
            body = body.takeIf { it.isNotEmpty() },
        )
        true
    }.onFailure { HyperLog.d(TAG, "record notification failed", it) }.getOrDefault(false)

    /** 应用名；查不到（被卸载、分身）就退回包名，总比空着强。 */
    private fun appLabel(context: Context, packageName: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault(packageName)

    private const val TAG = HyperLog.TAG
}
