package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 内置分组的推断。
 *
 * 云规则下载、导入包都靠这一层给规则找组，推断错了规则就散在「其他」里。
 * 这里钉两类容易撞车的名字：带「浏览器」「百度」「QQ」的规则到底归谁，
 * 以及新补的国际网盘是不是也进了网盘链。
 */
class RuleGroupInferenceTest {

    private fun rule(name: String, packageName: String = "") = RuleConfig(
        id = name,
        name = name,
        matchRegex = "example\\.com",
        parameterRegex = "",
        target = RuleTarget(
            type = RuleTargetType.Url,
            template = "app://open?url=${'$'}{input}",
            packageName = packageName,
        ),
    )

    @Test
    fun `音乐与阅读类各归各的组`() {
        assertEquals("media.qqmusic", DefaultRuleGroups.inferGroupKey(rule("QQ音乐分享")))
        assertEquals("media.kugou", DefaultRuleGroups.inferGroupKey(rule("酷狗音乐分享")))
        assertEquals("media.ximalaya", DefaultRuleGroups.inferGroupKey(rule("喜马拉雅专辑")))
        assertEquals("media.fanqie", DefaultRuleGroups.inferGroupKey(rule("番茄小说章节")))
    }

    @Test
    fun `QQ音乐不会被社交的 QQ 抢走`() {
        // 两条规则名都含 QQ，靠列表顺序区分的，反过来就会把音乐归到社交
        assertEquals("media.qqmusic", DefaultRuleGroups.inferGroupKey(rule("QQ音乐")))
        assertEquals("social.qq", DefaultRuleGroups.inferGroupKey(rule("QQ群邀请")))
    }

    @Test
    fun `UC 浏览器不会被通用浏览器抢走`() {
        assertEquals("tool.uc", DefaultRuleGroups.inferGroupKey(rule("UC浏览器网页")))
        assertEquals("tool.browser", DefaultRuleGroups.inferGroupKey(rule("浏览器打开")))
    }

    @Test
    fun `百度贴吧与百度网盘都不归到百度`() {
        assertEquals("social.tieba", DefaultRuleGroups.inferGroupKey(rule("百度贴吧帖子")))
        assertEquals(DefaultRuleGroups.NETDISK_CHAIN, DefaultRuleGroups.inferGroupKey(rule("百度网盘分享")))
        assertEquals("tool.baidu", DefaultRuleGroups.inferGroupKey(rule("百度APP搜索")))
    }

    @Test
    fun `补进来的国际网盘也走网盘链`() {
        assertEquals(DefaultRuleGroups.NETDISK_CHAIN, DefaultRuleGroups.inferGroupKey(rule("OneDrive 文件")))
        assertEquals(DefaultRuleGroups.NETDISK_CHAIN, DefaultRuleGroups.inferGroupKey(rule("Google Drive 文档")))
        assertEquals(DefaultRuleGroups.NETDISK_CHAIN, DefaultRuleGroups.inferGroupKey(rule("Dropbox 分享")))
        assertEquals(DefaultRuleGroups.NETDISK_CHAIN, DefaultRuleGroups.inferGroupKey(rule("MEGA 链接")))
    }

    @Test
    fun `出行与购物类按名字归组`() {
        assertEquals("shopping.dingdong", DefaultRuleGroups.inferGroupKey(rule("叮咚买菜商品")))
        assertEquals("shopping.vipshop", DefaultRuleGroups.inferGroupKey(rule("唯品会商品")))
        assertEquals("tool.railway", DefaultRuleGroups.inferGroupKey(rule("12306 车次")))
    }

    @Test
    fun `名字认不出时用包名兜底`() {
        assertEquals("media.qqmusic", DefaultRuleGroups.inferGroupKey(rule("某条规则", "com.tencent.qqmusic")))
        assertEquals("tool.qunar", DefaultRuleGroups.inferGroupKey(rule("某条规则", "com.Qunar")))
    }
}
