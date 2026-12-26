package io.github.hypercopy.clipboard.privileged

import io.github.hypercopy.HyperLog.TAG
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import io.github.hypercopy.HyperLog
import java.util.concurrent.TimeUnit

object RootActivityLauncher {
    private const val TIMEOUT_SECONDS = 5L

    fun launch(
        intent: Intent,
        userId: Int = 0,
        smallWindow: Boolean = false,
        bounds: FreeformBounds.Box? = null,
    ): Boolean {
        if (smallWindow && bounds != null) {
            // 带尺寸先试；个别 ROM 的 am 不认 --bounds，会当场报错，
            // 这时退回「只带窗口模式」——小窗还是小窗，只是尺寸回到系统默认，
            // 总比因为一个尺寸参数把整条小窗路走丢好
            if (start(intent, userId, smallWindow = true, bounds = bounds)) return true
            HyperLog.d(TAG, "am --bounds rejected, retry without bounds")
        }
        return start(intent, userId, smallWindow, bounds = null)
    }

    private fun start(
        intent: Intent,
        userId: Int,
        smallWindow: Boolean,
        bounds: FreeformBounds.Box?,
    ): Boolean {
        val command = IntentAmStartCommand.build(intent, userId, smallWindow, bounds)
        return runCatching {
            HyperLog.d(TAG, "root start activity")
            val process = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
            val finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                process.destroyForcibly()
                HyperLog.d(TAG, "root start activity timeout")
                return false
            }
            val output = process.inputStream.bufferedReader().use { it.readText() }
            // am start 解析不出目标时照样退出 0，只能在输出里看错误；以前把
            // 「Error: Activity not started, unable to resolve Intent」当成已启动，
            // 于是跳转失败被静默吞掉，用户只看到「点了没反应」。
            val success = !output.indicatesActivityFailed() &&
                (process.exitValue() == 0 || output.indicatesActivityStarted())
            if (!success) HyperLog.d(TAG, "root start activity failed: ${output.take(300)}")
            success
        }.getOrElse { throwable ->
            HyperLog.d(TAG, "root start activity exception", throwable)
            false
        }
    }

}

fun Intent.withResolvedActivity(packageManager: android.content.pm.PackageManager): Intent {
    if (component != null) return this
    val resolved = resolveActivity(packageManager) ?: return this
    return Intent(this).setComponent(ComponentName(resolved.packageName, resolved.className))
}

fun String.toViewIntent(packageName: String = ""): Intent {
    return Intent(Intent.ACTION_VIEW, Uri.parse(this)).apply {
        if (packageName.isNotBlank()) setPackage(packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

internal fun String.indicatesActivityStarted(): Boolean {
    return contains("Starting:", ignoreCase = true) || contains("Warning: Activity not started", ignoreCase = true)
}

/** am 的失败输出：解析不出 Activity、权限拒绝、组件不存在。 */
internal fun String.indicatesActivityFailed(): Boolean {
    if (contains("unable to resolve", ignoreCase = true)) return true
    if (contains("Permission Denial", ignoreCase = true)) return true
    if (contains("does not exist", ignoreCase = true)) return true
    if (contains("Error:", ignoreCase = true)) return true
    if (contains("Error type", ignoreCase = true)) return true
    return false
}
