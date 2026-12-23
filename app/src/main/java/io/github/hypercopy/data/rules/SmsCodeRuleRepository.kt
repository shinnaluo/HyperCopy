package io.github.hypercopy.data.rules

import android.content.Context
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.settings.SettingsRepository
import org.json.JSONArray
import org.json.JSONObject

/**
 * 验证码规则的读写。
 *
 * 内置规则写在 [BuiltinSmsCodeRules] 里（只读），用户能做两件事：关掉某条内置规则、加自己的规则。
 * 所以存储只需要两份数据——「被关掉的内置规则 id」和「自定义规则数组」，
 * 不必把内置规则整份抄进文件（抄进去以后升级就再也合不进新规则了）。
 */
class SmsCodeRuleRepository(private val context: Context) {

    /**
     * 全部规则：内置（带着启停状态）+ 自定义，顺序是「自定义在前、内置在后」。
     *
     * 以前这里是 `filterNot { it.id in disabled }`，被关掉的规则直接从列表里消失——
     * 规则页读的也是这个方法，于是用户在界面上误关一条就再也找不回来，
     * 只能清数据。现在停用的规则留在列表里、`enabled = false`，
     * 真正参与匹配的过滤由 [SmsCodeRuleEngine] 按 `enabled` 做。
     */
    fun rules(): List<SmsCodeRule> =
        mergeRuleStates(readCustom(), BuiltinSmsCodeRules.rules, SettingsRepository(context).readSmsCodeRuleDisabled())

    /**
     * 开关一条规则，返回是否真的写进去了。
     *
     * 以前把两次落盘的结果都丢掉、返回 `Unit`，界面那边只能靠 `runCatching{…}.isSuccess` 判成功——
     * 而这两条路（`persistSmsCodeRuleDisabled` 用 apply、`saveCustom` 把 commit 的结果吞掉）
     * 都不会抛异常，于是「落盘失败就把开关拨回去」那段成了永远不会走到的死代码。
     */
    fun setEnabled(ruleId: String, enabled: Boolean): Boolean {
        val settings = SettingsRepository(context)
        val current = settings.readSmsCodeRuleDisabled()
        val disabledSaved = settings.persistSmsCodeRuleDisabled(updatedDisabledIds(current, ruleId, enabled))
        // 自定义规则的开关状态跟规则本身一起存：它没有「内置 id 停用表」这条路可走
        val custom = readCustom()
        if (custom.none { it.id == ruleId }) return disabledSaved
        val customSaved = saveCustom(custom.map { if (it.id == ruleId) it.copy(enabled = enabled) else it })
        return disabledSaved && customSaved
    }

    fun saveCustom(rules: List<SmsCodeRule>): Boolean {
        val array = JSONArray()
        rules.forEach { rule ->
            array.put(
                JSONObject().apply {
                    put("id", rule.id)
                    put("name", rule.name)
                    put("keywords", JSONArray(rule.keywords))
                    put("shapes", JSONArray(rule.shapes.map { it.name }))
                    put("min", rule.minLength)
                    put("max", rule.maxLength)
                    rule.regex?.let { put("regex", it) }
                    put("priority", rule.priority)
                    put("example", rule.example)
                    put("enabled", rule.enabled)
                },
            )
        }
        return SettingsRepository(context).persistSmsCodeRuleCustom(array.toString())
    }

    /** 自定义规则读失败了就当没有：一条坏规则不该让整个规则库空掉。 */
    fun readCustom(): List<SmsCodeRule> {
        val raw = SettingsRepository(context).readSmsCodeRuleCustom()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    add(
                        SmsCodeRule(
                            id = item.optString("id"),
                            name = item.optString("name"),
                            keywords = item.optJSONArray("keywords").toStringList(),
                            shapes = item.optJSONArray("shapes").toStringList()
                                .mapNotNull { shape -> CodeShape.entries.firstOrNull { it.name == shape } }
                                .toSet()
                                .ifEmpty { setOf(CodeShape.Digits) },
                            minLength = item.optInt("min", 4).coerceIn(1, 32),
                            maxLength = item.optInt("max", 8).coerceIn(1, 32),
                            regex = item.optString("regex").takeIf { it.isNotEmpty() },
                            priority = item.optInt("priority", 30),
                            builtin = false,
                            enabled = item.optBoolean("enabled", true),
                            example = item.optString("example"),
                        ),
                    )
                }
            }
        }.getOrElse {
            HyperLog.w(HyperLog.TAG, "read custom sms rules failed: ${it.message}")
            emptyList()
        }
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (index in 0 until length()) {
                optString(index).takeIf { it.isNotBlank() }?.let { add(it) }
            }
        }
    }
}

/**
 * 把「自定义规则 / 内置规则 / 停用的内置 id」合成一份带启停状态的完整列表。
 *
 * 抽成纯函数是为了能单测：仓库本身要 Context，跑不起来，而这段「谁在前、谁被关掉」
 * 恰恰是最容易改错、改错了又最难在界面上看出来的地方。
 */
internal fun mergeRuleStates(
    custom: List<SmsCodeRule>,
    builtin: List<SmsCodeRule>,
    disabledBuiltinIds: Set<String>,
): List<SmsCodeRule> = custom + builtin.map { rule ->
    rule.copy(enabled = rule.id !in disabledBuiltinIds)
}

/**
 * 开关一条规则之后，「停用的内置 id」这张表该长什么样。
 *
 * 抽出来单测：这是开关动作里唯一有分支的一步，其余两行都是落盘。
 */
internal fun updatedDisabledIds(current: Set<String>, ruleId: String, enabled: Boolean): Set<String> =
    if (enabled) current - ruleId else current + ruleId
