package io.github.hypercopy.sms

import android.app.Notification
import android.os.Bundle

/**
 * 从一条通知里把「能看见的文字」全捞出来。
 *
 * 短信应用的通知有两种写法，正文放的地方不一样：
 * - 普通通知 / BigTextStyle：正文在 `EXTRA_TEXT`、`EXTRA_BIG_TEXT`；
 * - 会话式（MessagingStyle）：正文在 `EXTRA_MESSAGES` 里，每个 Bundle 的 `text` 字段，
 *   而 `EXTRA_TEXT` 是空的。
 *
 * 以前只读前两种，碰上 MessagingStyle 的通知就直接当成「没文字」跳过了——
 * 于是「拦掉短信应用通知」在那些 ROM 上从来没生效过。
 */
object SmsNotificationText {

    fun of(notification: Notification?): String? {
        val extras = notification?.extras ?: return null
        return buildList {
            extras.getCharSequence(Notification.EXTRA_TITLE)?.let { add(it.toString()) }
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.let { add(it.toString()) }
            extras.getCharSequence(Notification.EXTRA_TEXT)?.let { add(it.toString()) }
            extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach { add(it.toString()) }
            addAll(messages(extras))
            extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.let { add(it.toString()) }
        }.joinToString(" ").trim().takeIf { it.isNotEmpty() }
    }

    /** 通知里是否出现了 [code]。码是纯 ASCII 数字，直接子串判断就够。 */
    fun containsCode(notification: Notification?, code: String): Boolean {
        if (code.isBlank()) return false
        val text = of(notification) ?: return false
        return text.contains(code)
    }

    /** 通知里是否出现了 [snippet]（忽略空白）。通知正文常被截断，所以只拿开头一段去比。 */
    fun containsSnippet(notification: Notification?, snippet: String): Boolean {
        val needle = squash(snippet)
        if (needle.isEmpty()) return false
        val text = squash(of(notification) ?: return false)
        return text.contains(needle)
    }

    /** 去掉所有空白：通知里的换行、拼接用的空格不该影响「是不是同一条」。 */
    fun squash(value: String): String = value.filterNot { it.isWhitespace() }

    private fun messages(extras: Bundle): List<String> {
        val raw = runCatching { extras.getParcelableArray(Notification.EXTRA_MESSAGES) }.getOrNull()
            ?: return emptyList()
        return raw.mapNotNull { item ->
            val bundle = item as? Bundle ?: return@mapNotNull null
            bundle.getCharSequence("text")?.toString()?.takeIf { it.isNotBlank() }
        }
    }
}
