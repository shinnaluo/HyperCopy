package io.github.hypercopy.clipboard.monitor

import io.github.hypercopy.HyperLog
import java.util.concurrent.TimeUnit

/**
 * root 权限探测。
 *
 * 探一次要 fork 一个 `su -c id` 子进程再等它退出（KernelSU / Magisk 下通常几百毫秒，
 * 卡在授权框上还能拖到 5 秒超时）。首页每次 ON_RESUME 都要显示这一格状态，
 * 所以「读状态」和「要授权」必须分开：
 *
 * - [isGranted] 读结论，结论最多 [CACHE_MILLIS] 旧；命中缓存时一个进程都不起。
 * - [request] 无视缓存真的问一次，只在用户点「授权」或切换监控模式时用。
 *
 * 以前 `isGranted()` 直接 `= request()`，等于每次从别的页面回到首页都 fork 一次 su，
 * 而默认的 LSPosed 模式走的正是这条分支。
 */
object RootPermission {
    private const val TAG = "HyperCopy"
    private const val TIMEOUT_SECONDS = 5L

    /** 结论缓存时长：够挡住来回切页面的重复探测，又不至于授权被吊销了还在骗自己。 */
    private const val CACHE_MILLIS = 60_000L

    @Volatile
    private var cachedAt = 0L

    @Volatile
    private var cachedGranted = false

    /** 只读状态：缓存新鲜就直接返回，过期才真的探一次。 */
    fun isGranted(): Boolean {
        val age = System.currentTimeMillis() - cachedAt
        if (age in 0 until CACHE_MILLIS) return cachedGranted
        return probe()
    }

    /** 主动请求：忽略缓存，真的起一次 `su`。用户点授权、或切换监控模式时走这里。 */
    fun request(): Boolean = probe()

    /** 已知结论变了（比如用户在 KernelSU 里撤销了授权）时让缓存立刻失效。 */
    fun invalidate() {
        cachedAt = 0L
        cachedGranted = false
    }

    private fun probe(): Boolean {
        val granted = runCatching {
            val process = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
            val finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                HyperLog.d(TAG, "root permission check timeout")
                return@runCatching false
            }
            val output = process.inputStream.bufferedReader().use { it.readText() }
            val success = process.exitValue() == 0
            if (!success) HyperLog.d(TAG, "root permission check failed: $output")
            success
        }.getOrElse { throwable ->
            HyperLog.d(TAG, "root permission check exception", throwable)
            false
        }
        cachedGranted = granted
        cachedAt = System.currentTimeMillis()
        return granted
    }
}