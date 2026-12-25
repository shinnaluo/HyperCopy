package io.github.hypercopy.hook

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 触发索引：把几十条触发正则压成「一条合并正则 + 几条带锚的」，并按是否「指向具体 App」分两份。
 *
 * 这份索引错了不会崩，只是行为安静地歪掉：该拦的没拦、或者微信里每个网页都被弹去浏览器。
 * 所以两类边界都单独钉住。
 */
class HookTriggerIndexTest {

    @Test
    fun `合并正则命中任意一条`() {
        val index = HookTriggerIndex.compile(listOf("github\\.com\\/.*", "m\\.tb\\.cn"))
        assertTrue(index.matches("https://github.com/hosizoraru/KeiOS"))
        assertTrue(index.matches("https://m.tb.cn/h.abc"))
        assertFalse(index.matches("https://mp.weixin.qq.com/s/abc"))
    }

    @Test
    fun `规则包里那层点星包裹会被削掉`() {
        // `.*github\.com.*` 是导入的规则包里最常见的写法：那层 `.*` 对 find() 没意义，
        // 留着会让这条正则没法并进 alternation（每条都要单独扫一遍）
        val index = HookTriggerIndex.compile(listOf(".*github\\.com.*"))
        assertTrue(index.matches("https://github.com/hosizoraru/KeiOS"))
        assertTrue(index.matches("见 https://gist.github.com/abc 这段"))
    }

    @Test
    fun `带锚的正则单独保留也照样命中`() {
        val index = HookTriggerIndex.compile(listOf("^https://github\\.com/.*"))
        assertTrue(index.matches("https://github.com/hosizoraru/KeiOS"))
        assertFalse(index.matches("前缀 https://github.com/x"))
    }

    @Test
    fun `坏正则不拖垮整份索引`() {
        val index = HookTriggerIndex.compile(listOf("[unclosed", "github\\.com"))
        assertTrue("其余规则仍应生效", index.matches("https://github.com/x"))
    }

    @Test
    fun `全空索引一律不命中`() {
        // 空索引在 hook 侧由 triggerMatchAll 兜底走「全放行」；这里只保证 matches 自己不抛、不乱命中
        assertFalse(HookTriggerIndex.EMPTY.matches("https://github.com/x"))
        assertFalse(HookTriggerIndex.compile(emptyList()).matches("https://github.com/x"))
        assertFalse(HookTriggerIndex.compile(listOf("   ")).matches("https://github.com/x"))
        assertFalse(HookTriggerIndex.compile(listOf("github\\.com")).matches(""))
    }

    @Test
    fun `只有具体 App 那份索引认得，才算接管理由`() {
        // 两份索引的分工：全量那份给「扔给系统」的跳转，具体 App 那份给「应用自己的网页容器」。
        // 浏览器兜底那条 `https?://` 只会出现在前者里。
        val all = HookTriggerIndex.compile(listOf("https?://.*", "github\\.com"))
        val specific = HookTriggerIndex.compile(listOf("github\\.com"))
        val page = "https://mp.weixin.qq.com/s/abc"
        assertTrue(all.matches(page))
        assertFalse(specific.matches(page))
        assertTrue(specific.matches("https://github.com/hosizoraru/KeiOS"))
    }

    @Test
    fun `组合条件要几段都在才算命中`() {
        // App 侧按 `&&` 判「都出现」，hook 侧粗筛必须同口径：否则 App 里测试能命中、
        // 实际复制却因为粗筛没放过而不跳
        val index = HookTriggerIndex.compile(listOf("115cdn.com && 访问码", "m\\.tb\\.cn"))
        assertTrue(index.matches("【115cdn.com】分享，访问码 ab12"))
        assertTrue(index.matches("访问码 ab12 https://115cdn.com/s/x"))
        assertFalse(index.matches("https://115cdn.com/s/x"))
        assertTrue(index.matches("https://m.tb.cn/h.abc"))
    }
}
