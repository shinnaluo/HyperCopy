package io.github.hypercopy.clipboard.monitor

import io.github.hypercopy.HyperLog.TAG
import io.github.hypercopy.withinWindow

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import io.github.hypercopy.HyperLog
import io.github.hypercopy.clipboard.handling.ClipboardFloatingActivity
import io.github.hypercopy.clipboard.privileged.IntentAmStartCommand
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

object ClipboardFocusRequester {
    private const val REQUEST_DEBOUNCE_MILLIS = 800L
    private const val SHIZUKU_COMMAND_TIMEOUT_MILLIS = 3_000L

    /**
     * 前台包缓存：连续复制多半来自同一个 App。
     * 命中缓存的那一次就不用再跑 dumpsys window（它会让 WMS 做一次全量 dump，比 am start 贵得多）。
     */
    private const val FOREGROUND_CACHE_TTL_MILLIS = 1_500L

    private var lastRequestAt = 0L

    /** 写在拉起线程、读在透明 Activity 的线程上，要 volatile。 */
    @Volatile
    private var pendingToken: String? = null
    private var pendingClearToken: String? = null
    private var pendingClearCallback: ((Boolean) -> Unit)? = null

    @Volatile
    private var lastForegroundPackage = ""
    @Volatile
    private var lastForegroundAt = 0L

    /**
     * 拉起透明 Activity 的那条 shell 要 fork 一个进程（Shizuku 模式下还可能先跑一次
     * dumpsys window），耗时几百毫秒到一秒多很正常，超时上限 3 秒。
     *
     * 这个调用以前卡在 Shizuku 监听唯一的 logcat 读取线程上：那一次 fork 没返回，后面的
     * 剪贴板日志就一条都读不到。用户连着复制两条链接时，第二条要等第一条的 fork 结束才被
     * 发现，再叠上它自己那一次 fork——表现就是「第二条复制了半天没弹」。
     *
     * 所以只有「要不要发」这个判断留在事件发生的线程上（它只读一次单调时钟），真正的
     * 拉起挪到这条单线程队列：读取线程立刻回去读下一行，多次请求也仍然按顺序执行。
     */
    private val launchExecutor by lazy {
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "HyperCopy-ClipboardLaunch").apply { isDaemon = true }
        }
    }

    fun request(context: Context) {
        // 单调时钟：这段差值算的是「隔了多久」，墙上时钟被改过（校时、手动改、时区脚本）
        // 会算出负数，负数小于窗口就等于把所有复制事件无限期吞掉，直到真实时间追上那个旧值。
        val now = SystemClock.elapsedRealtime()
        if (!shouldRequestNow(now, lastRequestAt, REQUEST_DEBOUNCE_MILLIS)) return
        lastRequestAt = now
        val appContext = context.applicationContext
        launchExecutor.execute { startFloatingActivity(appContext) }
    }

    /** 真正拉起透明 Activity：fork shell（或直接 startActivity），会阻塞到 fork 结束。 */
    private fun startFloatingActivity(context: Context) {
        val token = UUID.randomUUID().toString()
        pendingToken = token
        if (ShizukuPermission.isGranted() && startByShizuku(context, token, ACTION_READ_CLIPBOARD, needSource = true)) return
        runCatching { context.startActivity(floatingActivityIntent(context, token, "")) }
            .onFailure { HyperLog.d(TAG, "start clipboard floating activity failed", it) }
    }

    fun consumeToken(token: String?): Boolean {
        val expected = pendingToken ?: return false
        if (token != expected) return false
        pendingToken = null
        return true
    }

    @Volatile
    private var pendingClearExpectedText = ""

    /**
     * 让前台 Activity 清剪贴板。
     *
     * [expectedText] 是这次触发跳转的原文：Activity 在前台能读到当前剪贴板，内容对不上
     * （中间来了一条验证码）就不清。走静态字段而不是 Intent 附加项，是因为这段文本可能
     * 带引号换行，塞进 `am start --es` 的 shell 命令里迟早被转义弄坏。
     */
    fun requestClear(context: Context, expectedText: String = "", onComplete: (Boolean) -> Unit): String? {
        if (!ShizukuPermission.isGranted()) return null
        val token = UUID.randomUUID().toString()
        pendingClearToken = token
        pendingClearCallback = onComplete
        pendingClearExpectedText = expectedText
        return if (startByShizuku(context, token, ACTION_CLEAR_CLIPBOARD, needSource = false)) {
            token
        } else {
            cancelClearToken(token)
            null
        }
    }

    /** 这次清空要比对的原文；Activity 拿它和当前剪贴板比。 */
    fun pendingClearExpectedText(): String = pendingClearExpectedText

    fun consumeClearToken(token: String?, cleared: Boolean): Boolean {
        val expected = pendingClearToken ?: return false
        if (token != expected) return false
        pendingClearToken = null
        pendingClearExpectedText = ""
        pendingClearCallback?.invoke(cleared)
        pendingClearCallback = null
        return true
    }

    fun cancelClearToken(token: String?) {
        if (token == null || token != pendingClearToken) return
        pendingClearToken = null
        pendingClearExpectedText = ""
        pendingClearCallback = null
    }

    fun isPendingClearToken(token: String?): Boolean {
        return token != null && token == pendingClearToken
    }

    /** 透明 Activity 拿到前台包就回填一份，下一次复制可以直接省掉一次 dumpsys。 */
    fun rememberForegroundPackage(packageName: String) {
        if (packageName.isBlank()) return
        lastForegroundPackage = packageName
        lastForegroundAt = SystemClock.elapsedRealtime()
    }

    private fun cachedForegroundPackage(): String {
        if (lastForegroundPackage.isEmpty()) return ""
        val fresh = withinWindow(SystemClock.elapsedRealtime(), lastForegroundAt, FOREGROUND_CACHE_TTL_MILLIS)
        return if (fresh) lastForegroundPackage else ""
    }

    /**
     * 一条 shell 里同时取前台包 + 拉起透明 Activity。
     * 以前是两次 fork（dumpsys 一次、am start 一次），现在合成一次：少一个进程、少一次 dumpsys；
     * 前台包有缓存时直接只跑 am start。
     */
    private fun startByShizuku(
        context: Context,
        token: String,
        action: String,
        needSource: Boolean,
    ): Boolean {
        val component = ComponentName(context.packageName, ClipboardFloatingActivity::class.java.name).flattenToString()
        val amStart = buildString {
            append("am start --user 0 -n ").append(IntentAmStartCommand.shellQuote(component))
            append(" --es ").append(EXTRA_START_TOKEN).append(' ').append(IntentAmStartCommand.shellQuote(token))
            append(" --es ").append(EXTRA_ACTION).append(' ').append(IntentAmStartCommand.shellQuote(action))
        }
        val flags = " -f " + Intent.FLAG_ACTIVITY_NEW_TASK
        val cachedSource = if (needSource) cachedForegroundPackage() else ""
        val command = when {
            !needSource -> amStart + " --es " + EXTRA_SOURCE_PACKAGE + " \"\"" + flags
            cachedSource.isNotEmpty() ->
                amStart + " --es " + EXTRA_SOURCE_PACKAGE + " " +
                    IntentAmStartCommand.shellQuote(cachedSource) + flags
            else -> foregroundSnippet(context.packageName) + amStart +
                " --es " + EXTRA_SOURCE_PACKAGE + " \"\$pkg\"" + flags
        }
        return runCatching {
            HyperLog.d(TAG, "Shizuku start clipboard floating activity")
            val process = ShizukuProcess.start(arrayOf("sh", "-c", command)) ?: return false
            if (!process.waitFor(SHIZUKU_COMMAND_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)) {
                process.destroyForcibly()
                HyperLog.d(TAG, "Shizuku start clipboard floating activity timeout")
                return false
            }
            val exitCode = process.exitValue()
            if (exitCode != 0) {
                val output = process.inputStream.bufferedReader().use { it.readText() }
                HyperLog.d(TAG, "Shizuku start clipboard floating activity failed: ${output.take(300)}")
            }
            exitCode == 0
        }.getOrElse { throwable ->
            HyperLog.d(TAG, "Shizuku start clipboard floating activity exception", throwable)
            false
        }
    }

    /** 在 shell 里取一次前台包名，单独结果写进 $pkg 供后面的 am start 直接用。 */
    private fun foregroundSnippet(selfPackage: String): String =
        "pkg=\$(dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'" +
            " | grep -oE '[a-zA-Z0-9_]+(\\.[a-zA-Z0-9_]+)+'" +
            " | grep -vF " + IntentAmStartCommand.shellQuote(selfPackage) +
            " | head -n 1); "

    private fun floatingActivityIntent(context: Context, token: String, sourcePackage: String): Intent {
        return Intent(context, ClipboardFloatingActivity::class.java)
            .putExtra(EXTRA_START_TOKEN, token)
            .putExtra(EXTRA_SOURCE_PACKAGE, sourcePackage)
            .putExtra(EXTRA_ACTION, ACTION_READ_CLIPBOARD)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    const val EXTRA_START_TOKEN = "io.github.hypercopy.extra.FLOATING_START_TOKEN"
    const val EXTRA_SOURCE_PACKAGE = "io.github.hypercopy.extra.CLIPBOARD_SOURCE_PACKAGE"
    const val EXTRA_ACTION = "io.github.hypercopy.extra.FLOATING_ACTION"
    const val ACTION_READ_CLIPBOARD = "read_clipboard"
    const val ACTION_CLEAR_CLIPBOARD = "clear_clipboard"
}
/**
 * 这次要不要真去拉一次透明 Activity。
 *
 * 用单调时钟算差值：墙上时钟往回跳一次（校时、用户改时间、时区脚本）会让 `now - last` 变成负数，
 * 负数小于防抖窗口就等于「刚请求过」，于是后面每一次复制都被吞掉，直到真实时间追上那个旧值——
 * 表现是复制链接后一直没反应，重启 App 才好。同理，重启后单调时钟归零，`now` 比记下的值小，
 * 也必须放行，否则开机后的第一次复制会被吞掉。
 */
internal fun shouldRequestNow(now: Long, lastRequestAt: Long, debounceMillis: Long): Boolean {
    if (lastRequestAt <= 0L) return true
    if (now < lastRequestAt) return true
    return now - lastRequestAt >= debounceMillis
}
