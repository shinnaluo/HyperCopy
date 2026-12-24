package io.github.hypercopy

import android.app.Application
import io.github.hypercopy.clipboard.monitor.ClipboardMonitorController
import io.github.hypercopy.data.AppIoScope
import io.github.hypercopy.data.rules.BootstrapRules
import io.github.hypercopy.data.rules.TriggerIndexSync
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.link.LinkInterceptSync
import io.github.hypercopy.mail.MailCodePoller
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.coroutines.launch

class App : Application(), XposedServiceHelper.OnServiceListener {
    override fun onCreate() {
        super.onCreate()
        HyperLog.init(this)
        installCrashLogger()
        XposedServiceHelper.registerListener(this)
        ClipboardMonitorController.startForCurrentMode(this)
        AppIoScope.launch {
            // 首次安装铺一份内置规则：装完就能用，不必先联网去规则仓库一条条点。
            // 放在最前面：后面两步都要读规则，先把底子铺好，同步出去的索引才是全的。
            BootstrapRules.ensureSeeded(this@App)
            // 邮箱验证码的 IMAP 兜底闹钟：进程一起来就重排一次（重启、升级后系统闹钟会被清掉）。
            // 读配置是现成的，但 `setAndAllowWhileIdle` 是一次到 AlarmManagerService 的 binder 调用，
            // 冷启动主线程上没有理由等它 —— 排晚几十毫秒对「下一次检查」毫无影响。
            runCatching { MailCodePoller.schedule(this@App) }
                .onFailure { HyperLog.d(HyperLog.TAG, "schedule mail poll at startup failed", it) }
            // 启动时把触发索引同步给 hook（重启后 hook 内存为空，靠这一次补回，避免退化成全量转发）
            TriggerIndexSync.sync(this@App)
            // 点链接拦截的开关与名单同样存在 hook 的内存里，重启后要靠这一次补回去
            LinkInterceptSync.sync(this@App)
        }
    }

    /**
     * 未捕获异常先落一份栈再交给系统。
     *
     * 只记录、不吞：原来的处理链照旧执行，用户看到的还是正常闪退，但「导出日志」里能带上崩在哪。
     */
    private fun installCrashLogger() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { HyperLog.recordCrash(thread, throwable) }
            previous?.uncaughtException(thread, throwable)
        }
    }

    override fun onServiceBind(service: XposedService) {
        xposedService = service
        // 远程 prefs 那一下是两次 binder 往返（取 remote prefs + commit 落盘），而这个回调
        // 就落在主线程上——冷启动时它正好压在最敏感的那段路径上。日志级别晚几十毫秒同步给
        // hook 侧没有任何影响（下一次打日志前写到就够了），挪到 IO 去等。
        AppIoScope.launch {
            runCatching { SettingsRepository(this@App).syncLogLevelToLsposed(service) }
                .onFailure { HyperLog.d(HyperLog.TAG, "sync log level to lsposed failed", it) }
        }
        listeners.forEach { it(service) }
    }

    override fun onServiceDied(service: XposedService) {
        if (xposedService == service) {
            xposedService = null
            listeners.forEach { it(null) }
        }
    }

    companion object {
        @Volatile
        var xposedService: XposedService? = null
            private set

        private val listeners = CopyOnWriteArraySet<(XposedService?) -> Unit>()

        fun addServiceListener(listener: (XposedService?) -> Unit) {
            listeners.add(listener)
            listener(xposedService)
        }

        fun removeServiceListener(listener: (XposedService?) -> Unit) {
            listeners.remove(listener)
        }
    }
}
