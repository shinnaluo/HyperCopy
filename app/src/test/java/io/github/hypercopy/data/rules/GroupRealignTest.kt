package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 整包恢复之后把悬空 `groupKey` 重判一次（[realignGroupKey]）。
 *
 * 重判的落点必须是「本地真实存在的组」：内置推断只认内置表，用户那边可能早就把组删了、
 * 或者删了又用别的 id 重建过同名组。往表里写一个不存在的 id，界面上照样是「未分组」，
 * 可那个组日后一旦被重建，这些规则会自己跳回去。
 *
 * 纯逻辑，不需要 Context；真正落盘的 `RuleRepository.realignGroupKeys` 只在这里钉接线。
 */
class GroupRealignTest {

    private fun rule(name: String, packageName: String = "", groupKey: String? = "media.bilibili") = RuleConfig(
        id = name,
        name = name,
        matchRegex = "example\\.com",
        parameterRegex = "",
        target = RuleTarget(
            type = RuleTargetType.Url,
            template = "app://open?url=\${input}",
            packageName = packageName,
        ),
        groupKey = groupKey,
        createdAt = 0L,
    )

    private val bilibili = RuleGroupDef(id = "media.bilibili", name = "B站类", categoryId = "media", sort = 10)

    @Test
    fun `推断出来的组还在表里就挂回去`() {
        assertEquals("media.bilibili", realignGroupKey(rule("B站视频"), listOf(bilibili)))
    }

    @Test
    fun `组被删掉又重建过同名组时按名字认回去`() {
        val rebuilt = RuleGroupDef(id = "g_1719", name = "B站类", categoryId = "media", sort = 40)
        assertEquals("g_1719", realignGroupKey(rule("B站视频"), listOf(rebuilt)))
    }

    @Test
    fun `组名比对不看大小写和首尾空格`() {
        val rebuilt = RuleGroupDef(id = "g_1719", name = "  b站类 ", categoryId = "media", sort = 40)
        assertEquals("g_1719", realignGroupKey(rule("B站视频"), listOf(rebuilt)))
    }

    @Test
    fun `表里没有这个组也没有同名组就留空，不写新的悬空引用`() {
        val onlyNetdisk = listOf(RuleGroupDef(id = "netdisk", name = "网盘", categoryId = "netdisk"))
        assertNull(realignGroupKey(rule("B站视频"), onlyNetdisk))
    }

    @Test
    fun `推断不出平台时也不硬塞别组的 id`() {
        // 名字和包名都对不上任何平台 → 推断是「其他」，而「其他」不是分组表里的组
        val onlyNetdisk = listOf(RuleGroupDef(id = "netdisk", name = "网盘", categoryId = "netdisk"))
        assertNull(realignGroupKey(rule("随便一条"), onlyNetdisk))
    }

    @Test
    fun `表里真有 other 这个组就照常挂上去`() {
        val withOther = listOf(RuleGroupDef(id = "other", name = "其他", categoryId = "other"))
        val target = rule("随便一条").copy(target = RuleTarget(RuleTargetType.Url, "app://x", ""))
        assertEquals("other", realignGroupKey(target, withOther))
    }

    @Test
    fun `重判只走这一条判定，别再直接写推测出来的 id`() {
        val source = java.io.File("src/main/java/io/github/hypercopy/data/rules/RuleRepository.kt")
        assertTrue("找不到 RuleRepository.kt", source.exists())
        val text = source.readText()
        val body = text.substringAfter("fun realignGroupKeys(").substringBefore("fun replaceTargetPackage(")
        assertTrue("重判没走共用的批量重判", body.contains("realignGroupKeysOf(rules, groups)"))
        assertTrue("还把推测出来的 id 直接写盘，会留悬空 key", !text.contains("groupKey = DefaultRuleGroups.inferGroupKey(rule)"))
    }

    @Test
    fun `恢复上次清空快照前先按当前分组表洗一遍`() {
        val text = java.io.File("src/main/java/io/github/hypercopy/data/rules/RuleRepository.kt").readText()
        val body = text.substringAfter("fun restoreClearSnapshot()").substringBefore("fun importRules(")
        assertTrue("快照直接合回去了，删过的组会变成悬空 key", body.contains("importRules(realignGroupKeysOf(restored, groups))"))
    }

    @Test
    fun `批量重判：指向真实组的键原样保留`() {
        val rules = listOf(
            rule("B站视频"),
            rule("随便一条").copy(groupKey = null),
            rule("网盘").copy(groupKey = "netdisk"),
        )
        val groups = listOf(bilibili, RuleGroupDef(id = "netdisk", name = "网盘", categoryId = "netdisk"))
        assertSame("一条都不用动时别重建列表", rules, realignGroupKeysOf(rules, groups))
    }

    @Test
    fun `批量重判：悬空键按名字认回去，认不出就留空`() {
        val rebuilt = RuleGroupDef(id = "g_1719", name = "B站类", categoryId = "media", sort = 40)
        val onlyNetdisk = RuleGroupDef(id = "netdisk", name = "网盘", categoryId = "netdisk")
        val rules = listOf(
            rule("B站视频"),
            rule("某条老规则").copy(id = "old", groupKey = "media.gone"),
        )
        val realigned = realignGroupKeysOf(rules, listOf(rebuilt, onlyNetdisk))
        assertEquals("g_1719", realigned[0].groupKey)
        assertNull("没有同名组就该留空，别写新的悬空引用", realigned[1].groupKey)
    }

    @Test
    fun `批量重判：分组表为空时不动规则`() {
        val rules = listOf(rule("B站视频"))
        assertSame(rules, realignGroupKeysOf(rules, emptyList()))
    }
}
