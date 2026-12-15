package io.github.hypercopy.data.rules

/**
 * 同层候选按命中次数从高到低排（次数一样保持原有顺序）。
 *
 * 只重排「同一个分组 + 同一优先级」的连续段：跨组调序会改变用户手调的退让链，
 * 而层内本来就是「谁先试都行」的候选关系，用真实使用频率排更符合直觉。
 *
 * 这个函数单独成文件是有原因的：它跑在**每一次复制**的主链路上，而同一个文件里的
 * 诊断代码带着几条 `Regex` 静态初始化。两者放在一起时，诊断那边任何一点静态初始化
 * 问题都会连带把复制链路拖垮（现场表现就是 `NoClassDefFoundError: <类名>`，
 * 复制后既不弹岛也不留记录）。排序本身只需要一个 List 和一个计数表，
 * 这里保持「零静态状态」，让它在最糟的情况下也一定能跑起来。
 */
fun orderRulesByUsage(rules: List<RuleConfig>, usage: Map<String, Int>): List<RuleConfig> {
    if (rules.size < 2 || usage.isEmpty()) return rules
    if (rules.none { (usage[it.id] ?: 0) > 0 }) return rules
    val result = ArrayList<RuleConfig>(rules.size)
    var index = 0
    while (index < rules.size) {
        val start = index
        val key = rules[index].groupKey to rules[index].priority
        while (index < rules.size && (rules[index].groupKey to rules[index].priority) == key) index++
        val run = rules.subList(start, index)
        result += if (run.size < 2) run else run.sortedByDescending { usage[it.id] ?: 0 }
    }
    return result
}