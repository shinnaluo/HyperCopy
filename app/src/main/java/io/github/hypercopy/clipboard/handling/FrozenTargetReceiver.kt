package io.github.hypercopy.clipboard.handling

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import io.github.hypercopy.HyperLog
import io.github.hypercopy.HyperLog.TAG
import io.github.hypercopy.R
import io.github.hypercopy.clipboard.privileged.IntentAmStartCommand
import io.github.hypercopy.clipboard.privileged.PrivilegedShell
import io.github.hypercopy.data.AppIoScope
import io.github.hypercopy.data.packageLabel
import io.github.hypercopy.notify.FrozenTargetNotice
import kotlinx.coroutines.launch

/**
 * 「解冻并打开」背后那一步。
 *
 * 冻结的应用不是「没装」：`getApplicationInfo` 照样成功，所以它在候选里算装着，
 * 跳转发出去却什么都不发生。能做的只有一条：把包 `pm enable` 回来再跳一次。
 *
 * 没有 root 时不去硬试：直接把人送到应用详情页，那里的「启用」按钮是系统自己的。
 */
object FrozenTargetActions {

    /** 解冻一个包；成功返回 true。 */
    fun enable(context: Context, packageName: String): Boolean {
        if (packageName.isBlank()) return false
        val command = "pm enable " + IntentAmStartCommand.shellQuote(packageName)
        val result = PrivilegedShell.run(command)
        val output = result.output
        val failed = result.exitCode != 0 ||
            output.contains("Error", ignoreCase = true) ||
            output.contains("Exception", ignoreCase = true) ||
            output.contains("Unknown package", ignoreCase = true)
        HyperLog.d(TAG, "unfreeze $packageName code=${result.exitCode} output=${output.take(200)}")
        if (failed) return false
        // `pm enable` 输出 "new state: enabled" 才是最有力的证据；
        // 拿不到这一行时再问一次 PackageManager（它不一定立刻刷新，所以只当作补充）
        if (output.contains("enabled", ignoreCase = true)) return true
        return runCatching {
            context.packageManager.getApplicationInfo(packageName, 0).enabled
        }.getOrDefault(true)
    }

    /** 打不开就交给系统设置：那里的「启用」按钮不需要任何权限。 */
    fun openAppDetails(context: Context, packageName: String) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.fromParts("package", packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure {
            HyperLog.d(TAG, "open app details failed", it)
        }
    }
}

/**
 * 通知上「解冻并打开」的落点。
 *
 * 不导出：只有本应用自己的 PendingIntent 会进来，别人发不了这个广播。
 * 解冻是 shell 调用（最长 8 秒），所以走 `goAsync` + 后台线程，不在广播回调里阻塞。
 */
class FrozenTargetReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_UNFREEZE = "io.github.hypercopy.action.UNFREEZE_TARGET"
        const val EXTRA_PACKAGE = "io.github.hypercopy.extra.UNFREEZE_PACKAGE"
        const val EXTRA_TEXT = "io.github.hypercopy.extra.UNFREEZE_TEXT"
        const val EXTRA_SOURCE = "io.github.hypercopy.extra.UNFREEZE_SOURCE"
        private val mainHandler = Handler(Looper.getMainLooper())
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_UNFREEZE) return
        val packageName = intent.getStringExtra(EXTRA_PACKAGE).orEmpty()
        if (packageName.isBlank()) return
        val text = intent.getStringExtra(EXTRA_TEXT).orEmpty()
        val source = intent.getStringExtra(EXTRA_SOURCE).orEmpty()
        val appContext = context.applicationContext
        val label = appContext.packageLabel(packageName)
        val pending = goAsync()
        AppIoScope.launch {
            try {
                val enabled = FrozenTargetActions.enable(appContext, packageName)
                if (enabled) {
                    // 解冻成功后那条「已被冻结」的通知必须收掉：状态已经过时，
                    // 而点动作按钮不会像点正文那样触发 autoCancel，它本来会一直挂着
                    runCatching {
                        NotificationManagerCompat.from(appContext)
                            .cancel(FrozenTargetNotice.NOTIFICATION_ID)
                    }
                }
                mainHandler.post {
                    val message = if (enabled) {
                        appContext.getString(R.string.frozen_target_unfreeze_ok, label)
                    } else {
                        appContext.getString(R.string.frozen_target_unfreeze_failed, label)
                    }
                    runCatching { Toast.makeText(appContext, message, Toast.LENGTH_LONG).show() }
                }
                if (enabled) {
                    // 剪贴板里还是那条链接时直接再走一遍；为空就只解冻，不猜用户想打开什么
                    if (text.isNotBlank()) {
                        ClipboardTextHandler.handle(appContext, text, source, userInitiated = true)
                    }
                } else {
                    FrozenTargetActions.openAppDetails(appContext, packageName)
                }
            } catch (throwable: Throwable) {
                HyperLog.d(TAG, "unfreeze receiver failed", throwable)
            } finally {
                pending.finish()
            }
        }
    }
}
