package io.github.hypercopy.data.rules

import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 导入计划：解析并清洗后的规则，以及被跳过的规则说明。 */
data class RuleImportPlan(
    val rules: List<RuleConfig>,
    val skipped: List<String>,
)

/** 导入结果，用于给用户一个明确反馈。 */
data class RuleImportResult(
    val added: Int,
    val updated: Int,
)

/**
 * 规则的批量导入导出。导出格式与应用私有 rules.json 完全一致（version + rules），
 * 因此导出的文件既能发给他处修改，也能原样导回。
 */
object RuleTransfer {
    const val MIME_TYPE = "application/json"

    /** 默认文件名，例如 hypercopy-rules-20261206-1030.json */
    fun defaultFileName(now: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(now))
        return "hypercopy-rules-$stamp.json"
    }

    /** 导出全部规则，附带导出时间便于排查版本。rulesFromJson 会忽略额外字段。 */
    fun exportBundle(rules: List<RuleConfig>, now: Long = System.currentTimeMillis()): String {
        return JSONObject(rulesToJson(rules))
            .put("exportedAt", now)
            .put("exportedBy", "HyperCopy")
            .toString(2)
    }

    /**
     * 解析导入内容并做一次基础清洗：
     * 正则无法编译、名称与目标都为空、同批内 id 重复的规则会被跳过，
     * 避免一条坏规则让整次导入失败。
     */
    fun planImport(text: String): RuleImportPlan {
        val parsed = rulesFromJson(text)
        val accepted = mutableListOf<RuleConfig>()
        val skipped = mutableListOf<String>()
        val seenIds = mutableSetOf<String>()
        for (rule in parsed) {
            val label = rule.name.ifBlank { rule.id.ifBlank { "未命名规则" } }
            val reason = invalidReason(rule)
            if (reason != null) {
                skipped.add("$label：$reason")
                continue
            }
            if (!seenIds.add(rule.id)) {
                skipped.add("$label：同一文件内 id 重复")
                continue
            }
            accepted.add(rule)
        }
        return RuleImportPlan(accepted, skipped)
    }

    private fun invalidReason(rule: RuleConfig): String? {
        if (rule.name.isBlank() && rule.id.isBlank()) return "缺少名称"
        if (rule.target.packageName.isBlank() && rule.target.template.isBlank()) return "既没有目标包名也没有目标模板"
        val patterns = rule.triggerPatterns() + rule.extractionPatterns()
        for (pattern in patterns) {
            if (runCatching { Regex(pattern) }.isFailure) return "正则无法编译：$pattern"
        }
        return null
    }
}