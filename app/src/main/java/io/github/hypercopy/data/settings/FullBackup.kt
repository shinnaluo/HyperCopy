package io.github.hypercopy.data.settings

import android.content.Context
import io.github.hypercopy.Config
import io.github.hypercopy.data.FileStamp
import io.github.hypercopy.data.rules.RuleGroupRepository
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.rulesFromJson
import io.github.hypercopy.data.rules.rulesToJson
import org.json.JSONArray
import org.json.JSONObject

/**
 * 换机迁移用的整包备份：设置 + 规则 + 分组一次带走。
 *
 * 之前是两套独立的能力——设置页导出 prefs，规则页导出 rules.json，换台手机要点两次、
 * 存两个文件。这里把三者塞进同一个 JSON，导入时按段处理，缺哪段就跳过哪段。
 *
 * 分组单独成段是因为它存在 `rule_groups.json` 里，不在 prefs 也不在规则数组里：
 * v2 的备份只带了 prefs 和 rules，导入后规则的 groupKey 找不到组，全变成未分组。
 *
 * 格式：
 * ```
 * { "app": ..., "format": 3, "exportedAt": ..., "prefs": {...}, "rules": [...], "groups": {...} }
 * ```
 */
object FullBackup {
    const val FORMAT_VERSION = 3
    const val MIME_TYPE = "application/json"

    /** 内层 prefs 文档自己的格式号，和整包格式分开走，两者版本不联动。 */
    const val PREFS_FORMAT_VERSION = 1

    /**
     * @param groupsRestored 分组配置有没有一起恢复。v3 之前的备份没有这一段，
     *   规则里的 `groupKey` 会指向不存在的组，得让用户知道需要重新分组。
     */
    data class ImportResult(
        val prefsApplied: Int,
        val rulesAdded: Int,
        val rulesUpdated: Int,
        val groupsRestored: Boolean = false,
    ) {
        val total: Int get() = (if (prefsApplied > 0) prefsApplied else 0) + rulesAdded + rulesUpdated
    }

    fun defaultFileName(now: Long = System.currentTimeMillis()): String =
        FileStamp.fileName("hypercopy-backup", "json", now)

    fun export(context: Context): String {
        val settings = runCatching { JSONObject(SettingsRepository(context).exportSettings()) }.getOrNull()
        val rules = runCatching { JSONObject(rulesToJson(RuleRepository(context).readRules())) }.getOrNull()
        val groups = runCatching { JSONObject(RuleGroupRepository(context).exportText()) }.getOrNull()
        return JSONObject()
            .put("app", Config.APPLICATION_ID)
            .put("format", FORMAT_VERSION)
            .put("exportedAt", System.currentTimeMillis())
            .put("prefs", settings?.optJSONObject("prefs") ?: JSONObject())
            .put("rules", rules?.optJSONArray("rules") ?: JSONArray())
            .put("groups", groups ?: JSONObject())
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
                    .put("format", PREFS_FORMAT_VERSION)
                    .put("prefs", prefs)
                    .toString(),
            )
        }

        // 分组要先于规则恢复：规则里的 groupKey 指向分组 id，组不在的话导入完全落成「未分组」
        val groupsRoot = root.optJSONObject("groups")
        val groupsRestored = groupsRoot != null &&
            runCatching { RuleGroupRepository(context).importText(groupsRoot.toString()) }.getOrDefault(false)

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

        // 分组段缺失时（v3 之前的备份），导进来的 groupKey 全是悬空的：界面上像未分组，
        // 但按组改目标、按组排序这些操作都是按 groupKey 精确匹配，悬空就一律失效。
        // 这里按当前分组表重判一次，让它们落到真实存在的组里。
        if (!groupsRestored) {
            runCatching {
                val known = RuleGroupRepository(context).read().groups.map { it.id }.toSet()
                RuleRepository(context).realignGroupKeys(known)
            }
        }

        return ImportResult(
            prefsApplied = applied,
            rulesAdded = result.added,
            rulesUpdated = result.updated,
            groupsRestored = groupsRestored,
        )
    }
}