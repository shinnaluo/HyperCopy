package io.github.hypercopy.data.rules

/**
 * 判重只有这一套。
 *
 * 规则页的「重复」快筛、行上的「重复」角标、诊断页的规则库体检，三处看的都是同一个判断：
 * 运行时只会有一条真正生效，多出来的那些是噪音。以前这段逻辑写在 `RulesPage` 里，
 * 诊断页想用只能照抄一遍，两边迟早会对不上。
 */
object RuleDuplicates {

    /**
     * 参与判重的三条身份字段：同名同包同正则，运行时无法区分。
     *
     * 这里**不能**掺 id：重复导入的同名规则 id 各不相同，混进 id 等于每条自成一类，
     * 「多余项」永远算不出来——诊断页会显示规则库正常，规则页却在行上打「重复」角标。
     */
    private fun bodyKey(rule: RuleConfig): String =
        "${rule.name}\u0000${rule.target.packageName}\u0000${rule.matchRegex}"

    /** 同一组里留下最早建的那条；没记时间的按「最晚」算，避免老规则抢走保留位。 */
    private fun earliest(group: List<RuleConfig>): RuleConfig? =
        group.minByOrNull { if (it.createdAt > 0) it.createdAt else Long.MAX_VALUE }

    /**
     * 两条规则在运行时是否无法区分（同名同包同正则）。
     *
     * 保存前也要用这把尺子：不然编辑器能造出一条「重复」规则，
     * 用户回到列表才看见角标，却不知道自己刚存的那条就是重复项。
     */
    fun sameBody(a: RuleConfig, b: RuleConfig): Boolean = bodyKey(a) == bodyKey(b)

    /** 落在冲突组里的全部规则 id（含每组保留的那一条）。 */
    fun conflictingIds(rules: List<RuleConfig>): Set<String> {
        val sameId = rules.groupBy { it.id }.filterValues { it.size > 1 }.keys
        val sameBody = rules
            .groupBy { bodyKey(it) }
            .values
            .filter { it.size > 1 }
            .flatMap { group -> group.map { it.id } }
        return sameId.toSet() + sameBody
    }

    /**
     * 每组重复里「多余」的那些 id：只保留最早建的一条，其余都可以清掉。
     * 删规则不可恢复，所以清理动作默认只停用，删除单独给一个红色按钮。
     *
     * 两套分组都要算：内容相同的（同 [bodyKey]）和 id 撞车的（数据异常）。
     * 一条规则可能同时落在两组里，保留位取并集即可——每组都至少留一条。
     */
    fun extras(rules: List<RuleConfig>, conflicting: Set<String> = conflictingIds(rules)): Set<String> {
        if (conflicting.isEmpty()) return emptySet()
        val pool = rules.filter { it.id in conflicting }
        val keep = mutableSetOf<String>()
        // 只有真的撞在一起的组才需要挑一条留下：单条一组的那些本来就是「该留的」
        pool.groupBy { it.id }.values.filter { it.size > 1 }
            .forEach { group -> earliest(group)?.let { keep += it.id } }
        pool.groupBy { bodyKey(it) }.values.filter { it.size > 1 }
            .forEach { group -> earliest(group)?.let { keep += it.id } }
        return conflicting - keep
    }
}
