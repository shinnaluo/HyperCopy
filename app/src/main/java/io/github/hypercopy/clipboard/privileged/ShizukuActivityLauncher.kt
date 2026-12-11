package io.github.hypercopy.clipboard.privileged

import android.content.Intent
import io.github.hypercopy.HyperLog
import io.github.hypercopy.clipboard.monitor.ShizukuPermission
import io.github.hypercopy.clipboard.monitor.ShizukuProcess
import java.util.concurrent.TimeUnit

object ShizukuActivityLauncher {
    private const val TAG = "HyperCopy"
    private const val TIMEOUT_SECONDS = 5L

    fun launch(intent: Intent, userId: Int = 0): Boolean {
        if (!ShizukuPermission.isGranted()) return false
        val command = IntentAmStartCommand.build(intent, userId)
        return runCatching {
            HyperLog.d(TAG, "Shizuku start activity")
            val process = ShizukuProcess.start(arrayOf("sh", "-c", command)) ?: return false
            // 阻塞等待子进程退出，不再 50ms 一次轮询：省掉最多 5 秒的空转
            val finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                HyperLog.d(TAG, "Shizuku start activity timeout")
                return false
            }
            val output = process.inputStream.bufferedReader().use { it.readText() }
            // 同 RootActivityLauncher：am 解析失败也退出 0，必须看输出里的 Error 才算失败
            val success = !output.indicatesActivityFailed() &&
                (process.exitValue() == 0 || output.indicatesActivityStarted())
            if (!success) HyperLog.d(TAG, "Shizuku start activity failed: ${output.take(300)}")
            success
        }.getOrElse { throwable ->
            HyperLog.d(TAG, "Shizuku start activity exception", throwable)
            false
        }
    }
}
