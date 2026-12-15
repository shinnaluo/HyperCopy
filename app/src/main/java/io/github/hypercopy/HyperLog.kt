package io.github.hypercopy

import android.content.Context
import android.util.Log
import io.github.hypercopy.data.FileStamp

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

    /** 崩溃栈只留最后这么多字符，够放三五次完整的栈。 */
    private const val MAX_CRASH_CHARS = 24_000

    private const val CRASH_FILE = "hypercopy_crash.txt"

    private val buffer = ArrayDeque<String>(MAX_LINES)
    private val bufferLock = Any()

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
            // 缓冲里只留 message 时，`NoClassDefFoundError: zp1` 这种就只剩下一个类名，
            // 导出日志也看不出根因；这里换成「类型 + cause 链 + 头几帧」
            record("D", tag, "$message: ${ErrorSummary.brief(throwable)}")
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
            record("W", tag, "$message: ${ErrorSummary.brief(throwable)}")
        }
    }

    fun e(tag: String, message: String, throwable: Throwable) {
        if (cachedLevel >= Config.LOG_LEVEL_BASIC) {
            Log.e(tag, message, throwable)
            record("E", tag, "$message: ${ErrorSummary.brief(throwable)}")
        }
    }

    /** 最近这段日志的纯文本，给「导出日志」用。 */
    fun dump(): String {
        val lines = synchronized(bufferLock) { buffer.toList() }
        return buildString {
            appendLine("# HyperCopy log")
            appendLine("# level=${cachedLevel} lines=${lines.size}")
            // 闪退后内存缓冲跟着进程一起没了，落盘的崩溃栈必须接在后面，否则导出的日志永远缺最关键那段
            readCrashLog()?.let {
                appendLine()
                appendLine("# crash")
                appendLine(it)
            }
            lines.forEach { appendLine(it) }
        }
    }

    /**
     * 记一条崩溃栈到磁盘。
     *
     * 闪退发生在内存缓冲里写什么都没用——进程立刻没了，用户回来只能看到「闪退」两个字。
     * 这里落一个文件，导出日志时接在正文后面，下一次一眼就能看到崩在哪一行。
     */
    fun recordCrash(thread: Thread, throwable: Throwable) {
        val appContext = context ?: return
        runCatching {
            val file = java.io.File(appContext.filesDir, CRASH_FILE)
            val stamp = FileStamp.logTimestamp()
            val body = buildString {
                appendLine("==== $stamp thread=${thread.name} ====")
                appendLine(throwable.stackTraceToString())
            }
            // 只留最近几段：反复闪退也不该把应用私有目录撑爆
            val kept = (readCrashLog().orEmpty() + body)
            val trimmed = if (kept.length > MAX_CRASH_CHARS) {
                kept.takeLast(MAX_CRASH_CHARS)
            } else {
                kept
            }
            file.writeText(trimmed)
        }
    }

    fun readCrashLog(): String? {
        val appContext = context ?: return null
        return runCatching {
            val file = java.io.File(appContext.filesDir, CRASH_FILE)
            if (file.exists()) file.readText().takeIf { it.isNotBlank() } else null
        }.getOrNull()
    }

    private fun record(level: String, tag: String, message: String) {
        val line = "${FileStamp.logTimestamp()} $level/$tag $message"
        synchronized(bufferLock) {
            if (buffer.size >= MAX_LINES) buffer.removeFirst()
            buffer.addLast(line)
        }
    }
}