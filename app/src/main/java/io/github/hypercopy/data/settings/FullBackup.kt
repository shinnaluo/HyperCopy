package io.github.hypercopy.data.settings

import android.content.Context
import io.github.hypercopy.Config
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.rulesFromJson
import io.github.hypercopy.data.rules.rulesToJson
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 换机迁移用的整包备份：设置 + 规则一次带走。
 *
 * 之前是两套独立的能力——设置页导出 prefs，规则页导出 rules.json，换台手机要点两次、
 * 存两个文件。这里把两者塞进同一个 JSON，导入时按段处理，缺哪段就跳过哪段。
 *
 * 格式：
 * ```
 * { "app": ..., "format": 2, "exportedAt": ..., "prefs": {...}, "rules": [...] }
 * ```
 */
object FullBackup {
    const val FORMAT_VERSION = 2
    const val MIME_TYPE = "application/json"

    data class ImportResult(val prefsApplied: Int, val rulesAdded: Int, val rulesUpdated: Int) {
        val total: Int get() = (if (prefsApplied > 0) prefsApplied else 0) + rulesAdded + rulesUpdated
    }

    fun defaultFileName(now: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(now))
        return "hypercopy-backup-$stamp.json"
    }

    fun export(context: Context): String {
        val settings = runCatching { JSONObject(SettingsRepository(context).exportSettings()) }.getOrNull()
        val rules = runCatching { JSONObject(rulesToJson(RuleRepository(context).readRules())) }.getOrNull()
        return JSONObject()
            .put("app", Config.APPLICATION_ID)
            .put("format", FORMAT_VERSION)
            .put("exportedAt", System.currentTimeMillis())
            .put("prefs", settings?.optJSONObject("prefs") ?: JSONObject())
            .put("rules", rules?.optJSONArray("rules") ?: JSONArray())
            .toString(2)
    }

    /**
     * 导入整包。返回实际写入的数量；文件根本认不出来时 [ImportResult.prefsApplied] 为 -1。
     *
     * 规则走 [RuleRepository.importRules]，同 id 覆盖、按名称+目标再去一次重，
     * 所以反复导入同一份备份不会把规则翻倍。
     */
    fun import(context: Context, text: String): ImportResult {
        val root = runCatching { JSONObject(text) }.getOrNull()
            ?: return ImportResult(prefsApplied = -1, rulesAdded = 0, rulesUpdated = 0)

        val prefs = root.optJSONObject("prefs")
        val applied = if (prefs == null) {
            0
        } else {
            SettingsRepository(context).importSettings(
                JSONObject()
                    .put("app", Config.APPLICATION_ID)
                    .put("format", SettingsBackup.FORMAT_VERSION)
                    .put("prefs", prefs)
                    .toString(),
            )
        }

        val rulesArray = root.optJSONArray("rules")
        val rules = if (rulesArray == null) {
            emptyList()
        } else {
            runCatching {
                rulesFromJson(JSONObject().put("rules", rulesArray).toString())
            }.getOrDefault(emptyList())
        }
        val result = if (rules.isEmpty()) {
            io.github.hypercopy.data.rules.RuleImportResult(added = 0, updated = 0)
        } else {
            RuleRepository(context).importRules(rules)
        }

        return ImportResult(
            prefsApplied = applied,
            rulesAdded = result.added,
            rulesUpdated = result.updated,
        )
    }
}