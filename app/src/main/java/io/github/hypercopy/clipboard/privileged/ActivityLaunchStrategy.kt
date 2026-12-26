package io.github.hypercopy.clipboard.privileged

import io.github.hypercopy.HyperLog.TAG
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.toast

object ActivityLaunchStrategy {

    /** `WindowConfiguration.WINDOWING_MODE_FREEFORM`，@hide 常量，数值稳定为 5。 */
    private const val WINDOWING_MODE_FREEFORM = 5

    /**
     * 目标应用是否注册了能接住这个 Intent 的入口。
     *
     * 以前只查「包装了没」：云取这类只靠剪贴板识别、不注册 https 入口的 App
     * 会被判成可跳转，点下去 Resolve 失败，既没反应也没有任何提示。
     */
    fun canHandle(context: Context, intent: Intent): Boolean {
        return runCatching { intent.resolveActivity(context.packageManager) != null }.getOrDefault(true)
    }

    /** 只把目标 App 拉到前台、不投递链接，给「目标不接这类链接」时兜底。 */
    fun openApp(context: Context, packageName: String, userId: Int? = null): Boolean {
        if (packageName.isBlank()) return false
        val launcher = runCatching { context.packageManager.getLaunchIntentForPackage(packageName) }.getOrNull()
            ?: return false
        return launch(context, launcher.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), userId)
    }

    /**
     * 启动目标。
     *
     * [smallWindow] 是规则里配的「用小窗打开」：root 那条路给 `am start` 加
     * `--windowingMode 5`，普通 startActivity 那条路带 freeform 的 ActivityOptions。
     * 两条都不成就**退回全屏**——小窗只是打开方式的偏好，不该因为它没被系统接受，
     * 让用户点了没反应。
     */
    fun launch(
        context: Context,
        intent: Intent,
        userId: Int? = null,
        smallWindow: Boolean = false,
    ): Boolean {
        val resolvedIntent = intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).withResolvedActivity(context.packageManager)
        // 小窗的落位在两条路上都要带上：只给窗口模式时系统会拿自己记着的尺寸
        // （HyperOS 默认约屏宽三分之一，磁力链接这种长内容直接被截断）
        val bounds = if (smallWindow) FreeformBounds.forContext(context) else null
        if (userId != null) {
            if (RootActivityLauncher.launch(resolvedIntent, userId, smallWindow, bounds)) return true
            if (smallWindow && launchFullScreen(context, resolvedIntent, userId)) {
                HyperLog.d(TAG, "small window launch rejected on user $userId, fell back to full screen")
                return true
            }
            context.toast(R.string.toast_open_target_failed)
            return false
        }
        // 先走 root 的 `am start`：跨用户、跨工作资料启动只有它能带上正确的 user，
        // 拉起失败再退回普通 startActivity（root 没授权时这条路至少还能用）
        if (RootActivityLauncher.launch(resolvedIntent, 0, smallWindow, bounds)) return true
        if (launchNormally(context, resolvedIntent, smallWindow, bounds)) return true
        if (smallWindow) {
            HyperLog.d(TAG, "small window launch rejected, fell back to full screen")
            if (RootActivityLauncher.launch(resolvedIntent) || launchNormally(context, resolvedIntent, false)) {
                return true
            }
        }
        context.toast(R.string.toast_open_target_failed)
        return false
    }

    /** 小窗那一路被系统拒了之后的兜底：同一件事按全屏再来一次。 */
    private fun launchFullScreen(context: Context, intent: Intent, userId: Int): Boolean =
        RootActivityLauncher.launch(intent, userId) || launchNormally(context, intent, false)

    private fun launchNormally(
        context: Context,
        intent: Intent,
        smallWindow: Boolean,
        bounds: FreeformBounds.Box? = null,
    ): Boolean {
        return runCatching {
            val options = if (smallWindow) freeformOptions(bounds) else null
            if (options != null) {
                context.startActivity(intent, options)
            } else {
                if (smallWindow) HyperLog.d(TAG, "freeform options unavailable, started in full screen")
                context.startActivity(intent)
            }
            true
        }.getOrElse { throwable ->
            HyperLog.w(TAG, "Failed to start activity", throwable)
            false
        }
    }

    /**
     * freeform 的 ActivityOptions。
     *
     * `setLaunchWindowingMode`、`setLaunchBounds` 和 `WINDOWING_MODE_FREEFORM` 都是 @hide，
     * 编译期拿不到，只能反射：系统没有这个方法或方法被拒就返回 null，交给调用方按全屏打开。
     *
     * 这两个反射要分开兜底：尺寸拿不到时仍然要保留窗口模式，否则会因为一个 @hide 参数
     * 把整条小窗路走丢，退化成全屏。
     *
     * 后台进程直接 `startActivity` 带这套参数时，Android 10+ 的后台启动限制也可能直接拒绝，
     * 所以它只当 root 那条路失败后的第二选择；再失败还有全屏兜底。
     */
    private fun freeformOptions(bounds: FreeformBounds.Box?): Bundle? = runCatching {
        val options = ActivityOptions.makeBasic()
        ActivityOptions::class.java
            .getMethod("setLaunchWindowingMode", Integer.TYPE)
            .invoke(options, WINDOWING_MODE_FREEFORM)
        if (bounds != null) {
            runCatching {
                ActivityOptions::class.java
                    .getMethod("setLaunchBounds", Rect::class.java)
                    .invoke(options, bounds.toRect())
            }.onFailure { HyperLog.d(TAG, "setLaunchBounds unavailable, keep system default size", it) }
        }
        options.toBundle()
    }.getOrNull()
}
