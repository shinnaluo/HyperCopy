package io.github.hypercopy

import androidx.compose.ui.unit.dp
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.StatCardHeight
import io.github.hypercopy.ui.framework.StatusWatermarkMaxShare
import io.github.hypercopy.ui.framework.StatusWatermarkSize
import io.github.hypercopy.ui.framework.statusWatermarkOffsetX
import io.github.hypercopy.ui.framework.statusWatermarkOffsetY
import io.github.hypercopy.ui.framework.statusWatermarkWidth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 首页两张卡（状态卡 + 规则卡）的布局守卫。
 *
 * 两件事在这里钉住：
 *
 * 1. **左右对称**：两张卡一直是同一行、等宽并排。以前窄屏是各占整行上下排，
 *    规则卡只有两行字却和状态卡一样高，看着像空了一大块；
 * 2. **水印会跟着卡宽收**：并排之后卡只有半屏宽，136dp 的水印会盖住大半个卡，
 *    所以宽度按卡宽的上限比例算，推出量再由宽度推出来。
 */
class HomeStatusCardLayoutTest {

    private val home = File("src/main/java/io/github/hypercopy/ui/pages/home/HomeCards.kt").readText()
    private val dimens = File("src/main/java/io/github/hypercopy/ui/framework/AppDimens.kt").readText()

    @Test
    fun `状态卡水印尺寸只从 AppDimens 取`() {
        assertTrue("不再裸写 offset(34.dp, 38.dp)", !home.contains("offset(34.dp, 38.dp)"))
        assertTrue("不再裸写 size(136.dp)", !home.contains("size(136.dp)"))
        assertTrue(home.contains("statusWatermarkWidth("))
        assertTrue(home.contains("statusWatermarkOffsetX("))
        assertTrue(home.contains("statusWatermarkOffsetY("))
    }

    @Test
    fun `水印只有一个自由变量，偏移由实际宽度推出来`() {
        // 以前 136 / 34 / 38 是三个独立的裸数，改尺寸得人肉算新的两个、还容易忘了比例。
        // 现在只留「最大尺寸 + 占卡宽比例」，另两个是表达式；比例一变水印就成压在字上的色块
        assertTrue(dimens.contains("val StatusWatermarkSize = 136.dp"))
        assertTrue(dimens.contains("const val StatusWatermarkMaxShare = 0.55f"))
        assertTrue(dimens.contains("fun statusWatermarkOffsetX(width: Dp): Dp = width / 4"))
        assertTrue(
            "纵向推出量应由横向偏移 + SpacingXs 推出来",
            dimens.contains("fun statusWatermarkOffsetY(width: Dp): Dp = statusWatermarkOffsetX(width) + SpacingXs"),
        )
    }

    @Test
    fun `卡够宽用满尺寸，窄卡按比例收`() {
        assertEquals(136f, StatusWatermarkSize.value, 0.001f)
        // 360dp 宽的单卡：360 * 0.55 = 198，仍以 136 封顶
        assertEquals(StatusWatermarkSize, statusWatermarkWidth(360.dp))
        // 半屏卡（首页两张并排）：175 * 0.55 = 96.25，否则 136 会盖住整张卡
        assertEquals(96.25f, statusWatermarkWidth(175.dp).value, 0.01f)
        assertTrue(StatusWatermarkMaxShare in 0.3f..0.8f)
    }

    @Test
    fun `偏移仍沿对角线推出`() {
        val width = 96.dp
        assertEquals(24f, statusWatermarkOffsetX(width).value, 0.001f)
        assertEquals(SpacingXs, statusWatermarkOffsetY(width) - statusWatermarkOffsetX(width))
        // 纵向推出量必须大于横向：两者相等时图标底边会沿着卡片下沿露出一条直边
        assertTrue(statusWatermarkOffsetY(width) > statusWatermarkOffsetX(width))
        assertEquals(112f, StatCardHeight.value, 0.001f)
    }

    @Test
    fun `水印高度显式等于卡片行高，不再靠父约束夹`() {
        assertTrue(home.contains(".size(width = watermarkWidth, height = StatCardHeight)"))
        assertTrue("不该再写单参数 size(", !home.contains(".size(StatusWatermarkSize)"))
    }

    @Test
    fun `水印只锚右下角一次`() {
        assertTrue(home.contains(".align(Alignment.BottomEnd)"))
        assertTrue("不应再有 fillMaxSize().offset(", !home.contains("fillMaxSize().offset("))
    }

    @Test
    fun `两张卡各定义一次，一左一右等宽并排`() {
        // 以前宽屏/窄屏两个分支各把参数抄一遍：给状态卡加一个参数要改两处，
        // 漏一处就是同一个首页在平板和手机上长得不一样
        assertEquals("MainStatusCard 只应被调用一次", 2, home.split("MainStatusCard(").size - 1)
        listOf("statusCard(", "ruleCountCard(").forEach { call ->
            assertEquals("$call 应只出现一次", 1, home.split(call).size - 1)
        }
        assertTrue(home.contains("statusCard(Modifier.weight(1f))"))
        assertTrue(home.contains("ruleCountCard(Modifier.weight(1f))"))
    }

    @Test
    fun `卡片行高由卡片自己带，调用方不再各传一遍`() {
        val heights = home.split(".height(StatCardHeight)").size - 1
        assertEquals("行高应只在两张卡内部各出现一次", 2, heights)
        assertTrue("调用方不该再传行高", !home.contains("Modifier.weight(1f).height("))
    }
}
