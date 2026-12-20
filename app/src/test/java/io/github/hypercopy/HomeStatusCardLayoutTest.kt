package io.github.hypercopy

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
    fun `水印常量定义在 AppDimens 且有比例说明`() {
        assertTrue(dimens.contains("val StatusWatermarkSize = 136.dp"))
        assertTrue(dimens.contains("val StatusWatermarkOffsetX = 34.dp"))
        assertTrue(dimens.contains("val StatusWatermarkOffsetY = 38.dp"))
        // 推出量大约是尺寸的四分之一；比例一散，水印就会变成一块压在字上的色块
        val size = 136f
        assertTrue((34f / size) in 0.20f..0.32f)
        assertTrue((38f / size) in 0.20f..0.32f)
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
