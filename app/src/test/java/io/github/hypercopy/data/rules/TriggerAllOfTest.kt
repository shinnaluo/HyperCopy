package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 触发条件的「组合匹配」：`a && b` 表示两段都出现、顺序不限。
 *
 * 为什么要这个写法：分享文案经常是「链接 + 访问码」两段，顺序还会随 App 变。
 * 写成一条长正则要么照顾不到换序，要么把 `.*` 堆到没法维护。
 *
 * 这里钉住三件事：拆段规则、字面量匹配（段里的 `.` 不当通配）、以及「不含 `&&` 时行为不变」。
 */
class TriggerAllOfTest {

    @Test
    fun `不含双与号时没有组合条件`() {
        assertNull(allOfTerms("115cdn\\.com"))
        assertNull(allOfTerms(""))
    }

    @Test
    fun `拆段忽略空段与首尾通配`() {
        assertEquals(
            listOf("115cdn.com", "访问码"),
            allOfTerms(".*115cdn.com.* && 访问码 && "),
        )
    }

    @Test
    fun `两段都出现才算命中_顺序不限`() {
        val matcher = compileTriggerMatcher("115cdn.com && 访问码")
        assertNotNull(matcher)
        assertTrue(matcher!!.matches("【115cdn.com】分享给你 访问码：ab12 打开即可"))
        assertTrue(matcher.matches("访问码 ab12 链接 https://115cdn.com/s/xyz"))
        assertFalse(matcher.matches("https://115cdn.com/s/xyz"))
        assertFalse(matcher.matches("访问码 ab12"))
    }

    @Test
    fun `组合里的点号是字面量`() {
        val matcher = compileTriggerMatcher("a.b && x")
        assertNotNull(matcher)
        assertTrue(matcher!!.matches("a.b 和 x"))
        // 当正则看的话 `a.b` 会命中 `axb`，这里必须不命中
        assertFalse(matcher.matches("axb 和 x"))
    }

    @Test
    fun `大小写不敏感`() {
        val matcher = compileTriggerMatcher("Pan.Baidu.com && 提取码")
        assertNotNull(matcher)
        assertTrue(matcher!!.matches("pan.baidu.COM/s/1abc 提取码：abc1"))
    }

    @Test
    fun `普通正则那条路没变`() {
        val matcher = compileTriggerMatcher(".*tb\\.cn/.*")
        assertNotNull(matcher)
        assertTrue(matcher!!.matches("https://m.tb.cn/h.abc"))
        assertFalse(matcher.matches("https://example.com/h.abc"))
    }

    @Test
    fun `写坏的正则仍然返回空`() {
        assertNull(compileTriggerMatcher("([a-z"))
    }
}
