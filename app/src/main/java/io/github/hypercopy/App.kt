package io.github.hypercopy

import android.app.Application
import io.github.hypercopy.clipboard.monitor.ClipboardMonitorController
import io.github.hypercopy.data.rules.TriggerIndexSync
import io.github.hypercopy.data.settings.AutoBackup
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.util.concurrent.CopyOnWriteArraySet

class App : Application(), XposedServiceHelper.OnServiceListener {
    override fun onCreate() {
        super.onCreate()
        HyperLog.init(this)
        XposedServiceHelper.registerListener(this)
        ClipboardMonitorController.startForCurrentMode(this)
        // 启动时把触发索引同步给 hook（重启后 hook 内存为空，靠这一次补回，避免退化成全量转发）
        Thread({ TriggerIndexSync.sync(this) }, "HyperCopy-TriggerSync").start()
        // 每天一份自动备份，只留最近三份；当天已有就什么都不做
        Thread({ AutoBackup.runIfDue(this) }, "HyperCopy-AutoBackup").start()
    }

    override fun onServiceBind(service: XposedService) {
        xposedService = service
        SettingsRepository(this).syncLogLevelToLsposed(service)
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
