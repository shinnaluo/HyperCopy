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

    /** 生效中的规则：内置（去掉被关的）+ 自定义。顺序是「自定义在前、内置在后」，同优先级时先试自定义。 */
    fun rules(): List<SmsCodeRule> {
        val settings = SettingsRepository(context)
        val disabled = settings.readSmsCodeRuleDisabled()
        val custom = readCustom()
        return custom + BuiltinSmsCodeRules.rules.filterNot { it.id in disabled }
    }

    fun setEnabled(ruleId: String, enabled: Boolean) {
        val settings = SettingsRepository(context)
        val current = settings.readSmsCodeRuleDisabled().toMutableSet()
        if (enabled) current.remove(ruleId) else current.add(ruleId)
        settings.persistSmsCodeRuleDisabled(current)
    }

    fun isEnabled(rule: SmsCodeRule): Boolean =
        rule.enabled && rule.id !in SettingsRepository(context).readSmsCodeRuleDisabled()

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
