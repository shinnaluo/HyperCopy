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
 *
 * 缓冲同时落到 `files/hypercopy_log.txt`，进程重启后由 [init] 读回最近这么多行。
 * 只放内存是不行的：用户发现异常、打开 App 去导日志，进程往往是刚被系统重建过的，
 * 导出来就是「level=… lines=0」这种空文件——明明出了问题，却什么都没留下。
 */
object HyperLog {
    /**
     * 全 App 唯一的日志标签。
     *
     * 以前每个文件自己写一份 `private const val TAG = "HyperCopy"`（33 份），另有十来处
     * 直接把字面量塞进 `HyperLog.d("HyperCopy", ...)`。tag 是拿 logcat 过滤的抓手，真改名时
     * 漏一处就等于那条日志再也搜不到，所以只留这一处。
     */
    const val TAG = "HyperCopy"

    @Volatile
    private var context: Context? = null

    @Volatile
    private var cachedLevel: Int = Config.DEFAULT_LOG_LEVEL

    /** 只保留最近这么多行，够看清一次复现的过程，又不会把内存吃掉。 */
    private const val MAX_LINES = 500

    /** 崩溃栈只留最后这么多字符，够放三五次完整的栈。 */
    private const val MAX_CRASH_CHARS = 24_000

    private const val CRASH_FILE = "hypercopy_crash.txt"

    /** 落盘的那份日志。只留尾部，导出的就是最近这一段，不会无限长。 */
    private const val LOG_FILE = "hypercopy_log.txt"

    /** 文件超过这么多字节就裁一次：中文一个字 3 字节，240 KB 大约 8 万汉字。 */
    private const val TRIM_AT_BYTES = 240_000L

    /** 裁剪后保留的字符数，大约是 [MAX_LINES] 行的三倍余量。 */
    private const val KEEP_CHARS = 60_000

    /** 落盘放在单独的线程上：热路径上同步写文件，复制一次卡一下。 */
    private val writer = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "HyperCopy-LogWriter").apply { isDaemon = true }
    }

    private val buffer = ArrayDeque<String>(MAX_LINES)
    private val bufferLock = Any()

    fun init(context: Context) {
        this.context = context.applicationContext
        refreshLevel()
        // 读回落盘日志排在写队列最前面，不在 Application.onCreate 里同步做：
        // 那份文件最多 240 KB，同步读一遍再按行切，冷启动白等几毫秒，而大多数启动根本不会导出日志。
        // 同一个单线程执行器保证它一定先于之后追加的日志执行。
        runCatching { writer.execute { restoreFromDisk() } }
    }

    /** 把上次运行落盘的那段读回内存缓冲，导出时前后两次运行能接上。 */
    private fun restoreFromDisk() {
        val appContext = context ?: return
        val stored = runCatching {
            val file = java.io.File(appContext.filesDir, LOG_FILE)
            if (file.exists()) tailLines(file.readText(), MAX_LINES) else emptyList()
        }.getOrDefault(emptyList())
        if (stored.isEmpty()) return
        synchronized(bufferLock) {
            // 读回是异步的，这期间可能已经有新行进来：老行在前、新行在后一起裁到上限。
            // 以前这里直接 clear()，那几行会静默消失。
            val merged = mergeRestoredLines(stored, buffer.toList(), MAX_LINES)
            buffer.clear()
            merged.forEach { buffer.addLast(it) }
        }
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
        if (context == null) return
        runCatching { writer.execute { appendToDisk(line) } }
    }

    /** 追加一行；文件超长就从尾部裁一次。异常一律吞掉——日志不该把主流程带崩。 */
    private fun appendToDisk(line: String) {
        val appContext = context ?: return
        runCatching {
            val file = java.io.File(appContext.filesDir, LOG_FILE)
            file.appendText(line + "\n")
            if (file.length() > TRIM_AT_BYTES) {
                file.writeText(trimToTail(file.readText(), KEEP_CHARS))
            }
        }
    }
}

/** 取文本的最后 [maxLines] 个非空行：读回落盘日志时只要最近这一段。 */
internal fun tailLines(text: String, maxLines: Int): List<String> {
    if (maxLines <= 0) return emptyList()
    val all = text.split('\n').filter { it.isNotBlank() }
    return if (all.size <= maxLines) all else all.takeLast(maxLines)
}

/**
 * 读回的旧行和读回期间新产生的行拼成一份缓冲。
 *
 * [stored] 来自磁盘、时间在前，[current] 是这次启动后已经记下的，两者按顺序接起来再裁到上限；
 * 直接取 [stored] 会把启动那几行丢掉，直接取 [current] 又等于没读回。
 */
internal fun mergeRestoredLines(stored: List<String>, current: List<String>, maxLines: Int): List<String> {
    if (maxLines <= 0) return emptyList()
    val merged = stored + current
    return if (merged.size <= maxLines) merged else merged.takeLast(maxLines)
}

/** 从尾部截到 [maxChars] 个字符，并从第一个整行开始，避免把半行留在文件开头。 */
internal fun trimToTail(text: String, maxChars: Int): String {
    if (maxChars <= 0) return ""
    if (text.length <= maxChars) return text
    val tail = text.takeLast(maxChars)
    val cut = tail.indexOf('\n')
    return if (cut >= 0) tail.substring(cut + 1) else tail
}
