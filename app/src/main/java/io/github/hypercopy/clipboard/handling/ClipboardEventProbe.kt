package io.github.hypercopy.clipboard.handling

import android.content.Context
import android.content.SharedPreferences
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.AppTimeText

/**
 * 最近一次从系统进程收到剪贴板文本的时间、来源和长度。
 *
 * 「复制了完全没反应」这种问题，以前只能靠 logcat 分辨是 hook 没把文本送过来、
 * 还是送过来了但规则没命中——而抓 logcat 要连电脑、要开日志级别。
 * 这里用一行数据把这条链路的断点标出来：诊断页上显示的时间如果没变，
 * 就说明这段文本根本没到 App，问题在 hook 侧；时间变了就说明是处理侧的事。
 */
object ClipboardEventProbe {
    private const val PREFS = "hypercopy_clip_probe"
    private const val KEY_AT = "at"
    private const val KEY_SOURCE = "source"
    private const val KEY_LENGTH = "length"

    data class Event(val at: Long, val source: String, val length: Int) {
        /** 长度单位走资源，英文版才不会在阿拉伯数字后面挂一个「字」。 */
        fun display(context: Context): String =
            AppTimeText.stampSeconds(at) + " · " + source + " · " + context.getString(R.string.unit_char_count, length)
    }

    fun record(context: Context, source: String, length: Int) {
        runCatching {
            prefs(context).edit()
                .putLong(KEY_AT, System.currentTimeMillis())
                .putString(KEY_SOURCE, source)
                .putInt(KEY_LENGTH, length)
                .apply()
        }
    }

    fun read(context: Context): Event? = runCatching {
        val prefs = prefs(context)
        val at = prefs.getLong(KEY_AT, 0L)
        if (at <= 0L) {
            null
        } else {
            Event(at, prefs.getString(KEY_SOURCE, "").orEmpty(), prefs.getInt(KEY_LENGTH, 0))
        }
    }.getOrNull()

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}