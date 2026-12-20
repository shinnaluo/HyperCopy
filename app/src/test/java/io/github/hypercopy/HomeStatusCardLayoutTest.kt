package io.github.hypercopy

import androidx.compose.ui.unit.dp
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.StatCardHeight
import io.github.hypercopy.ui.framework.StatusWatermarkOffsetX
import io.github.hypercopy.ui.framework.StatusWatermarkOffsetY
import io.github.hypercopy.ui.framework.StatusWatermarkSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 首页状态卡右下角那个「出界水印」的守卫。
 *
 * 三个数值原本是裸写在布局里的 `offset(34.dp, 38.dp)` + `size(136.dp)`：改图标大小时不知道该动哪个，
 * 也没人说得清 34/38 是怎么来的。收进 AppDimens 之后，这里守住两件事——布局里不许再出现裸数字，
 * 常量本身也不许被改成互相打架的比例。
 */
class HomeStatusCardLayoutTest {

    private val home = File("src/main/java/io/github/hypercopy/ui/pages/home/HomeCards.kt").readText()
    private val dimens = File("src/main/java/io/github/hypercopy/ui/framework/AppDimens.kt").readText()

    @Test
    fun `状态卡水印尺寸只从 AppDimens 取`() {
        assertTrue("不再裸写 offset(34.dp, 38.dp)", !home.contains("offset(34.dp, 38.dp)"))
        assertTrue("不再裸写 size(136.dp)", !home.contains("size(136.dp)"))
        assertTrue(home.contains("StatusWatermarkSize"))
        assertTrue(home.contains("StatusWatermarkOffsetX"))
        assertTrue(home.contains("StatusWatermarkOffsetY"))
    }

    @Test
    fun `水印只有一个自由变量，两个偏移由它推出来`() {
        // 以前 136 / 34 / 38 是三个独立的裸数，改尺寸得人肉算新的两个、还容易忘了比例。
        // 现在只留 StatusWatermarkSize，另两个是表达式；比例一变水印就成压在字上的色块
        assertTrue(dimens.contains("val StatusWatermarkSize = 136.dp"))
        assertTrue(
            "横向推出量应由尺寸推出来",
            dimens.contains("val StatusWatermarkOffsetX = StatusWatermarkSize / 4"),
        )
        assertTrue(
            "纵向推出量应由横向偏移 + SpacingXs 推出来",
            dimens.contains("val StatusWatermarkOffsetY = StatusWatermarkOffsetX + SpacingXs"),
        )
    }

    @Test
    fun `推导出来的数仍是 34 和 38，不带视觉变化`() {
        assertEquals(136f, StatusWatermarkSize.value, 0.001f)
        assertEquals(34f, StatusWatermarkOffsetX.value, 0.001f)
        assertEquals(38f, StatusWatermarkOffsetY.value, 0.001f)
        assertEquals(StatusWatermarkSize / 4, StatusWatermarkOffsetX)
        assertEquals(StatusWatermarkOffsetX + SpacingXs, StatusWatermarkOffsetY)
        assertEquals(4f, SpacingXs.value, 0.001f)
        assertEquals(112f, StatCardHeight.value, 0.001f)
    }

    @Test
    fun `纵向比横向多让一个 SpacingXs，沿对角线推出`() {
        assertEquals(SpacingXs, StatusWatermarkOffsetY - StatusWatermarkOffsetX)
        // 纵向推出量必须大于横向：两者相等时图标底边会沿着卡片下沿露出一条直边
        assertTrue(StatusWatermarkOffsetY > StatusWatermarkOffsetX)
    }

    @Test
    fun `水印高度显式等于卡片行高，不再靠父约束夹`() {
        // 以前 size(136.dp) 是被父约束把 136 夹成 112 才刚好铺满卡片高，
        // 代码里看不出这是有意的；现在写成 width = 尺寸上限、height = 卡片行高
        assertTrue(home.contains(".size(width = StatusWatermarkSize, height = StatCardHeight)"))
        assertTrue("不该再写单参数 size(StatusWatermarkSize)", !home.contains(".size(StatusWatermarkSize)"))
    }

    @Test
    fun `水印只锚右下角一次`() {
        // 原来套了两层：外层 fillMaxSize 再整体 offset，里层 bottomEnd 对齐。
        // 现在应当只有一层 align(BottomEnd) + offset，别再有人补回中间那层
        assertTrue(home.contains(".align(Alignment.BottomEnd)"))
        assertTrue("不应再有 fillMaxSize().offset(", !home.contains("fillMaxSize().offset("))
    }

    @Test
    fun `三张首页卡各定义一次，两个分支只决定排列`() {
        // 宽屏/窄屏两个分支以前各把三张卡的参数抄一遍：给状态卡加一个参数要改两处，
        // 漏一处就是同一个首页在平板和手机上长得不一样，而且这种差异不会报错
        assertEquals("MainStatusCard 只应被调用一次", 2, home.split("MainStatusCard(").size - 1)
        listOf("statusCard(", "workModeCard(", "ruleCountCard(").forEach { call ->
            assertEquals("$call 应在两个分支各出现一次", 2, home.split(call).size - 1)
        }
    }

    @Test
    fun `卡片行高由卡片自己带，调用方不再各传一遍`() {
        // 原来六处调用各自追加 .height(StatCardHeight)，新增一张卡忘了传就比旁边矮一截。
        // 现在只有 MainStatusCard 和 StatCard 各自内部带一次
        val heights = home.split(".height(StatCardHeight)").size - 1
        assertEquals("行高应只在两张卡内部各出现一次", 2, heights)
        assertTrue("调用方不该再传行高", !home.contains("Modifier.weight(1f).height("))
    }
}
