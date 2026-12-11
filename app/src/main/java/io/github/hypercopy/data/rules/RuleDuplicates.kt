package io.github.hypercopy.data.rules

/**
 * 判重只有这一套。
 *
 * 规则页的「重复」快筛、行上的「重复」角标、诊断页的规则库体检，三处看的都是同一个判断：
 * 运行时只会有一条真正生效，多出来的那些是噪音。以前这段逻辑写在 `RulesPage` 里，
 * 诊断页想用只能照抄一遍，两边迟早会对不上。
 */
object RuleDuplicates {

    /** 参与判重的三条身份字段：同名同包同正则，运行时无法区分。 */
    private fun identity(rule: RuleConfig): String =
        "${rule.id}\u0000${rule.target.packageName}\u0000${rule.matchRegex}"

    /** 落在冲突组里的全部规则 id（含每组保留的那一条）。 */
    fun conflictingIds(rules: List<RuleConfig>): Set<String> {
        val sameId = rules.groupBy { it.id }.filterValues { it.size > 1 }.keys
        val sameBody = rules
            .groupBy { "${it.name}\u0000${it.target.packageName}\u0000${it.matchRegex}" }
            .values
            .filter { it.size > 1 }
            .flatMap { group -> group.map { it.id } }
        return sameId.toSet() + sameBody
    }

    /**
     * 每组重复里「多余」的那些 id：只保留最早建的一条，其余都可以清掉。
     * 删规则不可恢复，所以清理动作默认只停用，删除单独给一个红色按钮。
     */
    fun extras(rules: List<RuleConfig>, conflicting: Set<String> = conflictingIds(rules)): Set<String> {
        if (conflicting.isEmpty()) return emptySet()
        val keep = rules
            .filter { it.id in conflicting }
            .groupBy { identity(it) }
            .values
            .mapNotNull { group -> group.minByOrNull { if (it.createdAt > 0) it.createdAt else Long.MAX_VALUE } }
            .map { it.id }
            .toSet()
        return conflicting - keep
    }
}