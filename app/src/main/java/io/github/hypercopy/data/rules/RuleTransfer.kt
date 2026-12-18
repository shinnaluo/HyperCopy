package io.github.hypercopy.data.rules

import android.content.Context
import io.github.hypercopy.R
import io.github.hypercopy.data.FileStamp
import org.json.JSONObject

/** 导入计划：解析并清洗后的规则，以及被跳过的规则说明。 */
data class RuleImportPlan(
    val rules: List<RuleConfig>,
    val skipped: List<String>,
)

/**
 * 导入结果，用于给用户一个明确反馈。
 *
 * [unchanged] 是「文件里有、本地也一模一样」的条数：导入是增量合并，这些条目既不会被覆盖也不会被删掉。
 */
data class RuleImportResult(
    val added: Int,
    val updated: Int,
    val unchanged: Int = 0,
)

/**
 * 规则的批量导入导出。导出格式与应用私有 rules.json 完全一致（version + rules），
 * 因此导出的文件既能发给他处修改，也能原样导回。
 */
/** 确认框里最多摆几条被跳过的条目：再多就把按钮挤出屏幕。 */
const val RULE_IMPORT_SKIP_PREVIEW = 5

/** 跳过条目的预览：前面几条原样给出，剩下的只报个数。 */
data class RuleSkipPreview(val lines: List<String>, val rest: Int)

/**
 * 被跳过的条目该怎么摆。
 *
 * 以前确认框只说「会跳过 N 条」，用户看不到是哪几条、为什么——真出问题（比如某条正则写坏）
 * 只能靠事后翻记录。这里把「摆几条、还剩几条」收成纯函数，两处导入弹窗共用。
 */
fun ruleSkipPreview(skipped: List<String>, limit: Int = RULE_IMPORT_SKIP_PREVIEW): RuleSkipPreview =
    RuleSkipPreview(
        lines = skipped.take(limit),
        rest = (skipped.size - limit).coerceAtLeast(0),
    )

object RuleTransfer {
    const val MIME_TYPE = "application/json"

    /** 默认文件名，例如 hypercopy-rules-20261206-1030.json */
    fun defaultFileName(now: Long = System.currentTimeMillis()): String =
        FileStamp.fileName("hypercopy-rules", "json", now)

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
    fun planImport(text: String, context: Context): RuleImportPlan {
        val parsed = rulesFromJson(text)
        val accepted = mutableListOf<RuleConfig>()
        val skipped = mutableListOf<String>()
        val seenIds = mutableSetOf<String>()
        for (rule in parsed) {
            val label = rule.name.ifBlank {
                rule.id.ifBlank { context.getString(R.string.rule_import_unnamed) }
            }
            val reason = invalidReason(rule, context)
            if (reason != null) {
                skipped.add("$label：$reason")
                continue
            }
            if (!seenIds.add(rule.id)) {
                skipped.add(context.getString(R.string.rule_import_duplicate_id, label))
                continue
            }
            accepted.add(rule)
        }
        return RuleImportPlan(accepted, skipped)
    }

    /**
     * 导入前先算一遍：这批规则里有多少会新增、多少会覆盖本地旧条目、多少本地已经有且完全一样。
     *
     * 判定顺序和 [RuleRepository.importRules] 完全一致（同 id 优先，其次「名称 + 目标包名 + 匹配正则」），
     * 所以确认框里给出的数字就是点下去之后真实发生的结果。
     */
    fun countImport(plan: RuleImportPlan, existing: List<RuleConfig>): RuleImportResult {
        val pool = existing.toMutableList()
        var added = 0
        var updated = 0
        var unchanged = 0
        for (rule in plan.rules) {
            val index = indexOfSameRule(pool, rule)
            when {
                index < 0 -> {
                    pool.add(rule)
                    added++
                }
                else -> {
                    // 覆盖时要保留本地的开关状态，计数也得按同一份结果算，
                    // 否则确认框说「覆盖 1 条」、点下去却什么也没变
                    val merged = keepLocalEnabled(rule, pool[index])
                    if (merged == pool[index]) {
                        unchanged++
                    } else {
                        pool[index] = merged
                        updated++
                    }
                }
            }
        }
        return RuleImportResult(added = added, updated = updated, unchanged = unchanged)
    }

    /**
     * 覆盖一条已有规则时，开关状态沿用本地那份。
     *
     * `enabled` 是唯一纯属「用户意愿」的字段：他把某条规则手动关掉（跳错了、不想用），
     * 之后导入一份新的规则包/下载一条云端规则，本意是拿新内容，不是让被关掉的规则自己复活。
     * 内容（正则、模板、目标）仍然按新的那份覆盖。
     */
    internal fun keepLocalEnabled(incoming: RuleConfig, existing: RuleConfig): RuleConfig =
        if (existing.enabled == incoming.enabled) incoming else incoming.copy(enabled = existing.enabled)

    /**
     * 规则名的比对主干：包名 + 去掉「（云取）」「(云下载)」这类括号备注的名字。
     *
     * 云端规则叫「115分享链接」，从规则包导入的同一条常带括号备注，全名必然对不上。
     * 云端列表的「已安装」判定与这里的写入判重必须共用这一套口径，否则一边说「已装」、
     * 另一边当成新规则再插一份。
     */
    internal fun ruleNameKey(name: String, packageName: String): String =
        packageName + "|" + name.substringBefore('（').substringBefore('(').trim().lowercase()

    /**
     * 同一条规则的三条判定路径：先比 id，再比「名称 + 目标包名 + 匹配正则」，
     * 最后比「包名 + 名字主干 + 匹配正则」。
     *
     * 云端规则页下载的规则 id 是 `cloud_link_文件名`，导入包里是规则原始 id，
     * 同一条规则走两条路径会变成两份，所以 id 对不上时还要按内容再认一次；
     * 而两边名字带不带括号备注又不一样，所以全名之外再兜一层名字主干。
     */
    internal fun indexOfSameRule(existing: List<RuleConfig>, rule: RuleConfig): Int {
        val byId = existing.indexOfFirst { it.id == rule.id }
        if (byId >= 0) return byId
        val byFullName = existing.indexOfFirst {
            it.name == rule.name &&
                it.target.packageName == rule.target.packageName &&
                it.matchRegex == rule.matchRegex
        }
        if (byFullName >= 0) return byFullName
        // 正则也要一起比：只按名字主干认，会把「同名不同正则」的两条规则错并成一条
        val key = ruleNameKey(rule.name, rule.target.packageName)
        return existing.indexOfFirst {
            ruleNameKey(it.name, it.target.packageName) == key && it.matchRegex == rule.matchRegex
        }
    }

    private fun invalidReason(rule: RuleConfig, context: Context): String? {
        if (rule.name.isBlank() && rule.id.isBlank()) return context.getString(R.string.rule_import_missing_name)
        if (rule.target.packageName.isBlank() && rule.target.template.isBlank()) {
            return context.getString(R.string.rule_import_missing_target)
        }
        val patterns = rule.triggerPatterns() + rule.extractionPatterns()
        for (pattern in patterns) {
            if (runCatching { Regex(pattern) }.isFailure) {
                return context.getString(R.string.rule_import_bad_regex, pattern)
            }
        }
        return null
    }
}