package io.github.hypercopy

import io.github.hypercopy.island.IslandText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 岛上文字的清洗口径。
 *
 * 规则名、跳转标题都是用户自己编辑的，粘贴进来的东西可能带换行、零宽字符、方向覆盖符；
 * 岛只按字面排版，这些都会变成长度错位或整段反显。
 */
class IslandTextTest {

    @Test
    fun 换行和制表折成一个空格且首尾不留() {
        assertEquals("淘宝 商品", IslandText.clean("\n  淘宝 \t 商品  \r\n", 20))
    }

    @Test
    fun 控制符与方向覆盖符被剔除() {
        // RLO 能把后面的字整段反着画；零宽空格会让「看着一样」的两段宽度不同
        val raw = "订单\u202E123\u200B号\u0007"
        assertEquals("订单123号", IslandText.clean(raw, 20))
        assertFalse(IslandText.clean(raw, 20).contains('\u202E'))
        assertFalse(IslandText.clean(raw, 20).contains('\u200B'))
    }

    @Test
    fun `按码点截断不会切碎 emoji`() {
        val raw = "😀😀😀"
        val cut = IslandText.clean(raw, 2)
        assertEquals(2, cut.codePointCount(0, cut.length))
        assertEquals("😀😀", cut)
        // 两个完整代理对：高/低位各两个，没有被切成半个
        assertEquals(2, cut.count { Character.isHighSurrogate(it) })
        assertEquals(2, cut.count { Character.isLowSurrogate(it) })
    }

    @Test
    fun 空值与零上限都返回空串() {
        assertEquals("", IslandText.clean(null, 20))
        assertEquals("", IslandText.clean("内容", 0))
        assertEquals("", IslandText.clean("   ", 20))
    }

    @Test
    fun 中文与常见标点原样保留() {
        assertEquals("验证码：4821，5 分钟内有效", IslandText.clean("验证码：4821，5 分钟内有效", 40))
    }

    @Test
    fun 正文上限比标题长() {
        assertTrue(IslandText.CONTENT_MAX > IslandText.TITLE_MAX)
        val long = "一".repeat(IslandText.TITLE_MAX + 10)
        assertEquals(IslandText.TITLE_MAX, IslandText.title(long).codePointCount(0, IslandText.TITLE_MAX))
    }
}
