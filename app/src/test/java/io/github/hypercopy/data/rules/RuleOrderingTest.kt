package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class RuleOrderingTest {

    private fun rule(
        id: String,
        name: String = "夸克网盘",
        packageName: String = "com.quark.clouddrive",
        groupKey: String? = DefaultRuleGroups.NETDISK_CHAIN,
        priority: Int = 0,
    ) = RuleConfig(
        id = id,
        name = name,
        matchRegex = "pan\\.quark\\.cn",
        parameterRegex = "",
        target = RuleTarget(
            type = RuleTargetType.Url,
            template = "app://open?url=${'$'}{input}",
            packageName = packageName,
        ),
        groupKey = groupKey,
        priority = priority,
    )

    private val yunget = rule("y", name = "云取", packageName = "com.yunget.app", groupKey = "netdisk.quark")
    private val quark = rule("q", name = "夸克网盘", packageName = "com.quark.clouddrive", groupKey = "netdisk.quark")
    private val edge = rule("e", name = "Edge", packageName = "com.microsoft.emmx", groupKey = "netdisk.quark")

    @Test
    fun `旧网盘分组并回网盘链并按云取 官方 浏览器分层`() {
        val merged = mergeNetdiskChain(listOf(edge, quark, yunget))

        // 三条全部归到同一条链上，顺序是 云取 → 官方 → 浏览器
        assertEquals(listOf("y", "q", "e"), merged.map { it.id })
        assertEquals(listOf(DefaultRuleGroups.NETDISK_CHAIN), merged.map { it.groupKey }.distinct())
        // 每层第一条带层号，同层后续为 0（并列候选）
        assertEquals(1, merged[0].priority)
        assertEquals(2, merged[1].priority)
        assertEquals(3, merged[2].priority)
    }

    @Test
    fun `没有旧分组时原样返回，不产生新列表`() {
        // groupKey 已经是链本身（没有 netdisk.xxx 这种旧写法），什么都不用做
        val fresh = rule("f", name = "夸克网盘", groupKey = DefaultRuleGroups.NETDISK_CHAIN)
        val rules = listOf(fresh)
        assertSame(rules, mergeNetdiskChain(rules))
    }

    @Test
    fun `网盘链插回原来的位置，不整体挪到末尾`() {
        val other = rule("o", name = "淘宝", packageName = "com.taobao.taobao", groupKey = "taobao")
        val merged = mergeNetdiskChain(listOf(other, yunget, quark))

        // 第一条网盘规则原来在索引 1，合并结果也应该从 1 开始
        assertEquals(listOf("o", "y", "q"), merged.map { it.id })
    }

    @Test
    fun `手点过的层号不会被内置层覆盖`() {
        val manual = rule("m", name = "夸克网盘", packageName = "com.quark.clouddrive", priority = 1)
        val ordered = applyPackageOrdering(listOf(yunget, manual))

        // yunget 没写过层号 → 按内置层补成 1；manual 自己写了 1，保持不变
        assertEquals(listOf("y", "m"), ordered.map { it.id })
        assertEquals(listOf(1, 1), ordered.map { it.priority })
    }

    @Test
    fun `没有内置层的普通分组只压实层号，不改顺序`() {
        // 淘宝组没有内置层（inferTier 返回 0），顺序照原样，只把「第二层」压回第一层
        val a = rule("a", name = "淘宝", packageName = "com.taobao.taobao", groupKey = "taobao", priority = 2)
        val b = rule("b", name = "闲鱼", packageName = "com.taobao.idlefish", groupKey = "taobao", priority = 3)
        val ordered = applyPackageOrdering(listOf(a, b))

        assertEquals(listOf("a", "b"), ordered.map { it.id })
        assertEquals(listOf(1, 2), ordered.map { it.priority })
    }

    @Test
    fun `压实层号后删掉第一层也不会留下空的第二第三`() {
        // 第一次序被删了，剩两条原来标 2、3 层
        val second = rule("s", groupKey = "g", priority = 2)
        val third = rule("t", groupKey = "g", priority = 3)
        val compacted = compactPriorities(listOf(second, third), listOf("g"))

        // 数组第一条回到第一层，第二条跟着进位到第二层
        assertEquals(listOf(1, 2), compacted.map { it.priority })
    }

    @Test
    fun `同层连续的多条共用一层，不会被拆开`() {
        val a = rule("a", priority = 1)
        val b = rule("b", priority = 1)
        val c = rule("c", priority = 2)
        val compacted = compactPriorities(listOf(a, b, c), listOf(DefaultRuleGroups.NETDISK_CHAIN))

        assertEquals(listOf(1, 1, 2), compacted.map { it.priority })
    }

    @Test
    fun `没写过层号的规则跟着当前层走`() {
        val a = rule("a", priority = 1)
        val b = rule("b", priority = 0)
        val compacted = compactPriorities(listOf(a, b), listOf(DefaultRuleGroups.NETDISK_CHAIN))

        assertEquals(listOf(1, 1), compacted.map { it.priority })
    }

    @Test
    fun `空列表直接返回，不做多余分配`() {
        val empty = emptyList<RuleConfig>()
        assertSame(empty, compactPriorities(empty, listOf("g")))
    }
}