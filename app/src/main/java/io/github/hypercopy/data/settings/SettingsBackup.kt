package io.github.hypercopy.data.settings

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 设置备份的格式约定。
 *
 * 规则早就有 `RuleTransfer` 导出导入，设置却只能手抄——换机等于重新配一遍。
 * 这里只放格式常量与文件名，真正的序列化在 [SettingsRepository.exportSettings] /
 * [SettingsRepository.importSettings]，因为它们才拿得到 SharedPreferences。
 */
object SettingsBackup {
    const val MIME_TYPE = "application/json"
    const val FORMAT_VERSION = 1

    fun defaultFileName(): String {
        val stamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        return "hypercopy-settings-$stamp.json"
    }
}