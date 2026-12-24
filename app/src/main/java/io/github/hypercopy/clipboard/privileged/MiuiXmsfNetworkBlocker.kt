package io.github.hypercopy.clipboard.privileged

import io.github.hypercopy.HyperLog.TAG
import android.content.Context
import android.os.SystemClock
import io.github.hypercopy.HyperLog

object MiuiXmsfNetworkBlocker {
    private const val XMSF_PACKAGE = "com.xiaomi.xmsf"
    private const val BINDER_COMMAND_CLASS = "io.github.hypercopy.clipboard.privileged.MiuiXmsfFirewallBinderCommand"
    private const val BLOCK_MILLIS = 80L
    private const val TIMEOUT_MILLIS = 1_500L

    fun notifyWithTemporaryBlock(context: Context, notify: () -> Unit) {
        val uid = runCatching { context.packageManager.getPackageUid(XMSF_PACKAGE, 0) }.getOrNull()
        if (uid == null) {
            notify()
            return
        }

        var notified = false
        try {
            withTemporaryBlockSession(context, uid) {
                notify()
                notified = true
                Thread.sleep(BLOCK_MILLIS)
            }
        } catch (throwable: Throwable) {
            HyperLog.d(TAG, "xmsf temporary network block failed", throwable)
            if (!notified) notify()
        }
    }

    private fun withTemporaryBlockSession(context: Context, uid: Int, onBlocked: () -> Unit) {
        val process = startBinderProcess(context, uid, "session")
        val reader = process.inputStream.bufferedReader()
        var ready = false
        var restoreRequested = false
        try {
            ready = waitForReady(process, reader)
            if (!ready) error("xmsf block session did not become ready")
            onBlocked()
            process.outputStream.write('\n'.code)
            process.outputStream.flush()
            restoreRequested = true
            if (!waitForExit(process)) {
                runCatching { process.destroyForcibly() }
                error("timeout")
            }
            val exitCode = runCatching { process.exitValue() }.getOrDefault(-1)
            if (exitCode != 0) error("exit=$exitCode")
        } finally {
            if (ready && !restoreRequested) {
                runCatching {
                    process.outputStream.write('\n'.code)
                    process.outputStream.flush()
                    waitForExit(process)
                }
            }
            runCatching { reader.close() }
            runCatching { process.outputStream.close() }
            if (!hasExited(process)) {
                runCatching { process.destroyForcibly() }
            }
        }
    }

    /**
     * 用 root 起一个 `app_process` 跑 [MiuiXmsfFirewallBinderCommand]。
     *
     * 这条命令要的是 binder 调用（`setUidFirewallRule`），普通 App 进程调不到，
     * 所以只能借特权身份起一个独立进程。以前这条路走 Shizuku，现在只有 root：
     * `su -c` 起来之后 `app_process` 以 root 身份 attach，权限比 shell 还高。
     *
     * stdout 必须干净（要读那一行 READY），所以不用 redirectErrorStream：
     * app_process 的告警都走 stderr，混进来会把握手判断带偏。
     */
    private fun startBinderProcess(context: Context, uid: Int, action: String): Process {
        val apk = context.applicationInfo.sourceDir
        val command = "CLASSPATH=$apk app_process /system/bin $BINDER_COMMAND_CLASS $uid $action"
        return ProcessBuilder("su", "-c", command).start()
    }

    /**
     * 进程结束了没。
     *
     * `Process.exitValue()` 在进程还活着时抛 `IllegalThreadStateException`——这里就是拿它当探针用：
     * 抛了说明还在跑，正常返回说明已经退出。以前这段判断在三个地方各写了一遍，还一正一反
     * （`getOrDefault(false)` 当「退出了」、`getOrDefault(true)` 当「还活着」），读代码得先在脑子里
     * 替它取反。收到这一个函数里，三处都只问「退出了没」。
     */
    private fun hasExited(process: Process): Boolean =
        runCatching {
            process.exitValue()
            true
        }.getOrDefault(false)

    private fun waitForReady(process: Process, reader: java.io.BufferedReader): Boolean {
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MILLIS
        while (SystemClock.elapsedRealtime() < deadline) {
            if (hasExited(process)) return false

            if (reader.ready() && reader.readLine() == "READY") return true
            runCatching { Thread.sleep(20L) }
        }
        return false
    }

    private fun waitForExit(process: Process): Boolean {
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MILLIS
        while (SystemClock.elapsedRealtime() < deadline) {
            if (hasExited(process)) return true
            runCatching { Thread.sleep(20L) }
        }
        return false
    }
}
