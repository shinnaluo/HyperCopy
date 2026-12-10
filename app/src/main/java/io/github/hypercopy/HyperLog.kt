package io.github.hypercopy

import android.content.Context
import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 日志开关。
 *
 * 级别存在 SharedPreferences 里，以前每次打日志都要取一次 prefs 再 getInt；
 * 复制这条热路径上一次事件会打 2~3 条，等于白读好几次配置。现在级别缓存在内存，
 * 只有设置页真的改了级别才刷新（[invalidateLevel]）。
 *
 * 另外在内存里留最近 [MAX_LINES] 行：用户报「没跳转」时 logcat 早就滚掉了，
 * 而抓 logcat 需要连电脑，所以诊断页可以直接把这段缓冲导出成文件。
 */
object HyperLog {
    @Volatile
    private var context: Context? = null

    @Volatile
    private var cachedLevel: Int = Config.DEFAULT_LOG_LEVEL

    /** 只保留最近这么多行，够看清一次复现的过程，又不会把内存吃掉。 */
    private const val MAX_LINES = 500

    private val buffer = ArrayDeque<String>(MAX_LINES)
    private val bufferLock = Any()
    private val timeFormat = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)

    fun init(context: Context) {
        this.context = context.applicationContext
        refreshLevel()
    }

    /** 设置里的日志级别变了之后调用一次。 */
    fun invalidateLevel() {
        refreshLevel()
    }

    private fun refreshLevel() {
        val appContext = context ?: return
        cachedLevel = runCatching {
            appContext.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(Config.KEY_LOG_LEVEL, Config.DEFAULT_LOG_LEVEL)
        }.getOrDefault(Config.DEFAULT_LOG_LEVEL)
    }

    fun d(tag: String, message: String) {
        if (cachedLevel >= Config.LOG_LEVEL_DEBUG) {
            Log.d(tag, message)
            record("D", tag, message)
        }
    }

    fun d(tag: String, message: String, throwable: Throwable) {
        if (cachedLevel >= Config.LOG_LEVEL_DEBUG) {
            Log.d(tag, message, throwable)
            record("D", tag, "$message: ${throwable.message}")
        }
    }

    fun w(tag: String, message: String) {
        if (cachedLevel >= Config.LOG_LEVEL_BASIC) {
            Log.w(tag, message)
            record("W", tag, message)
        }
    }

    fun w(tag: String, message: String, throwable: Throwable) {
        if (cachedLevel >= Config.LOG_LEVEL_BASIC) {
            Log.w(tag, message, throwable)
            record("W", tag, "$message: ${throwable.message}")
        }
    }

    fun e(tag: String, message: String, throwable: Throwable) {
        if (cachedLevel >= Config.LOG_LEVEL_BASIC) {
            Log.e(tag, message, throwable)
            record("E", tag, "$message: ${throwable.message}")
        }
    }

    /** 最近这段日志的纯文本，给「导出日志」用。 */
    fun dump(): String {
        val lines = synchronized(bufferLock) { buffer.toList() }
        return buildString {
            appendLine("# HyperCopy log")
            appendLine("# level=${cachedLevel} lines=${lines.size}")
            lines.forEach { appendLine(it) }
        }
    }

    /** 清空缓冲，顺带在导出后收一下内存。 */
    fun clearBuffer() {
        synchronized(bufferLock) { buffer.clear() }
    }

    private fun record(level: String, tag: String, message: String) {
        val line = "${timeFormat.format(Date())} $level/$tag $message"
        synchronized(bufferLock) {
            if (buffer.size >= MAX_LINES) buffer.removeFirst()
            buffer.addLast(line)
        }
    }
}