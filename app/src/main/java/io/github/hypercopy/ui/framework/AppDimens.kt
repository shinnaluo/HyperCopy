package io.github.hypercopy.ui.framework

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 全 App 统一的间距刻度。
 *
 * 页面左右留白固定 12dp，卡片内容左右固定 14dp，
 * 这样所有页面（首页、规则、云规则、设置、诊断）的文字都落在同一条 26dp 竖线上。
 */
val PagePadding = 12.dp

/**
 * 顶栏（含大标题）与页面第一行之间固定的呼吸间距。
 *
 * 四个主 Tab 和所有二级页都走这一个值：以前有的写 `+ 12.dp`、有的什么都不加，
 * 同一套「从顶栏往下 12dp」在每个页面里各写一遍，改一次要翻四个文件。
 */
val PageTopInset = 12.dp

/**
 * 列表内容底部固定的呼吸留白。
 *
 * 以前这个 16 写在两处：每个页面参数默认值 `bottomContentPadding: Dp = 16.dp`，
 * 以及每个二级页 Activity 里 `paddingValues.calculateBottomPadding() + 16.dp`。
 * 同一页里两个 16 各自独立，改一处另一处不动；规则页还额外再 `+ 12.dp`，
 * 于是同一个「最后一项离底边多远」在五个 Tab 里有两种结果。
 */
val PageBottomInset = 16.dp

/**
 * 页面列表的统一内边距：左右 [PagePadding]，上下由页面给。
 *
 * 这条 `PaddingValues` 原来在十来个页面里各写一遍，只有 `top` / `bottom` 不同——
 * 谁要是把某个页面的 `end` 少写一次，那一页的行就会比别页宽出 16dp，还没人看得出来。
 * 收成一处之后，「页面左右留白是多少」只有一个答案。
 */
fun pageContentPadding(top: Dp, bottom: Dp): PaddingValues =
    PaddingValues(start = PagePadding, top = top, end = PagePadding, bottom = bottom)

/**
 * 页头（搜索框、分类胶囊这类不进列表的区块）的内边距。
 *
 * 和 [pageContentPadding] 共用左右留白与顶部避让，底部固定留一个 [SpacingXs] 与列表隔开；
 * 以前这三行在规则页、云规则页各抄一遍，云规则页那份还比列表多了 4dp 的空。
 */
fun Modifier.pageHeaderPadding(top: Dp): Modifier =
    padding(start = PagePadding, top = top, end = PagePadding, bottom = SpacingXs)

/**
 * 通用间距刻度。
 *
 * `Arrangement.spacedBy(8.dp)` 这种写法以前在五个页面里各写了一遍，同一个「一行间隙」
 * 在规则页是 8、云规则页是 6、诊断页是 12。这里定四档，横竖都用它。
 */
val SpacingXs = 4.dp
val SpacingSm = 8.dp
val SpacingMd = 12.dp
val SpacingLg = 16.dp

/**
 * 比 [SpacingXs] 再紧一档的间隙。
 *
 * 胶囊内图标与文字、徽标与标题之间到处是裸 `2.dp`，同一个「贴身间隙」在十几个文件里
 * 各写一遍，改起来只能全局替换。这里给它一个名字。
 */
val SpacingXxs = 2.dp

/** 1dp 的描边与分隔线：以前裸 `1.dp` 散落在卡片边、输入框下划线里。 */
val HairlineWidth = 1.dp

/** 分类胶囊 / 小圆按钮的固定高度，宽度至少也是这个值，圆角取一半做成胶囊。 */
val ChipHeight = 32.dp

/** 规则列表里三档字号的唯一来源：组标题、规则名、胶囊文字。 */
val RuleGroupTitleSize = 17.sp
val RuleTitleSize = 15.sp
val ChipLabelSize = 14.sp

/** 规则行上下内边距：比设置行紧，一屏才放得下更多规则。 */
val TocRowVerticalPadding = 5.dp

/** 胶囊型标签的圆角，取 [ChipHeight] 的一半，和高度一起决定观感。 */
val ChipCornerRadius = ChipHeight / 2f

/**
 * 行内状态标签（「已停用」「部分停用」「部分选中」）的尺寸。
 *
 * 以前这几个数是 `RuleStateTag` 里的裸 `11.sp` / `6.dp` / `1.dp`，是全 App 唯一一处
 * 不走常量的字号；同一枚标签在规则页两套行里都要用，写死在组件里改一处就得翻两处。
 *
 * 圆角不取 [CapsuleShape]：这枚标签只有 1dp 上下内边距，做成全圆会像一颗药丸，
 * 贴着 15sp 的规则名反而更抢眼。
 */
val StateTagFontSize = 11.sp
val StateTagCornerRadius = 6.dp
val StateTagPaddingHorizontal = 6.dp
val StateTagPaddingVertical = 1.dp

/**
 * 真正的「胶囊」形状：高度不定的小标签（徽标、组内切换按钮）用它。
 *
 * 以前这些位置写的是 `RoundedCornerShape(50)`，靠百分比算半径，
 * 和 [ChipCornerRadius] 是两套算法，同一个界面里能看出差别。
 */
val CapsuleShape = RoundedCornerShape(percent = 50)

/** 列表行被选中/长按时的底色圆角，比卡片小一档，贴在卡片里才不顶边。 */
val RowHighlightRadius = 12.dp

/** 底部浮动 Dock 的圆角；内层标签取同样的半径减掉 Dock 自身内边距，内外才是同心圆。 */
val DockCornerRadius = 26.dp

/** Dock 的高度与内侧留白。以前是 [AppDock] 里的裸 `62.dp` / `7.dp`，内层圆角又单独减一次 7。 */
val DockHeight = 62.dp
val DockVerticalInset = 7.dp
val DockElevation = 12.dp

val DockTabCornerRadius = DockCornerRadius - DockVerticalInset

/**
 * Dock 顶边之上还要留的余量：太阳底下就是这个数，没有对应的设计稿。
 *
 * 单独命名是因为它以前被算进 `96.dp` 里看不出来：上面 8、Dock 62、下面 12，再加这 14 才是 96。
 */
val DockContentGap = 14.dp

/**
 * 底栏浮在内容上方，页面内容底部要留出它的高度，最后一项才不会被挡住。
 *
 * 以前这里是一个裸的 `96.dp`，和 [AppDock] 里的 `padding(top = 8, bottom = 12)` + [DockHeight]
 * 靠一串注释维系：改 Dock 高度时没人会想起这里也要改，表现是最后一行被压住、
 * 或者底部空出一大块。现在按 Dock 实际的占位把它们加出来，改哪一段都会自动跟上。
 */
val DockInset = SpacingSm + DockHeight + SpacingMd + DockContentGap

/** 首页大状态卡的固定行高：状态卡与规则卡并排时都按这个高度排。 */
val StatCardHeight = 112.dp

/**
 * 首页状态卡右下角那个「出界」的复制图标。
 *
 * 一套数只有一个自由变量：图标本身 136dp，锚在卡片右下角后再往右下各推一截，
 * 让它在卡片边缘被裁掉一角，看起来像水印而不是贴图。推出量原本是 34 / 38 两个裸数，
 * 改尺寸时得人肉算出新的两个、还得记住「大约四分之一」这个比例；现在两个偏移都由
 * 实际宽度推出来，改尺寸只动一个数，比例自然保持。
 *
 * 纵向比横向多 [SpacingXs]：右下角要沿对角线推出，正下方只推 34 会让图标底边
 * 沿着卡片下沿露一条直边，看起来像是没对齐的控件而不是被裁掉的水印。
 */
val StatusWatermarkSize = 136.dp

/**
 * 水印宽度占卡片宽度的上限比例。
 *
 * 状态卡和规则卡一左一右各占半屏之后，卡片只有原来一半宽，136dp 的水印会盖住大半个卡、
 * 直接把文字压掉。这里给一条上限：卡够宽就用满 [StatusWatermarkSize]，不够宽就按比例收。
 */
const val StatusWatermarkMaxShare = 0.55f

/** 一张卡上水印的实际宽度：够宽用满尺寸，窄卡按 [StatusWatermarkMaxShare] 收窄。 */
fun statusWatermarkWidth(cardWidth: Dp): Dp =
    minOf(StatusWatermarkSize, cardWidth * StatusWatermarkMaxShare)

/** 横向推出量 = 宽度的四分之一，和水印尺寸同比例缩放。 */
fun statusWatermarkOffsetX(width: Dp): Dp = width / 4

/** 纵向再让 [SpacingXs]，让水印沿对角线出去。 */
fun statusWatermarkOffsetY(width: Dp): Dp = statusWatermarkOffsetX(width) + SpacingXs

/**
 * 列表型弹窗（可滚动的选择列表）的最大高度。
 *
 * 四个弹窗以前各写 260 / 320 / 360 / 420，同一类弹窗在四处的观感完全不同。
 */
val DialogListMaxHeight = 320.dp

/**
 * 弹窗里「列表还没读出来」那块占位的高度。
 *
 * 两个选择器弹窗以前各写一个裸 `200.dp`，同一类占位在两处各有一份数；
 * 现在高度在这里给一次，画法交给 `DialogLoadingPlaceholder`。
 */
val DialogLoadingPlaceholderHeight = 200.dp

/** 应用图标方块的边长：列表用 [AppIconSize]，选择器与紧凑行用 [AppIconSizeSmall]。 */
val AppIconSize = 40.dp
val AppIconSizeSmall = 32.dp

/** 行内小图标的三个档位：尾部箭头 18、状态图标 20、卡片内图标 24。 */
val IconSizeSm = 18.dp
val IconSizeMd = 20.dp
val IconSizeLg = 24.dp

/** Dock 标签文字：底栏是唯一允许用 10sp 的地方，单独列出来免得再出现裸字号。 */
val TabLabelSize = 10.sp
/** 卡片内容区的左右内边距。 */
val CardInnerPadding = 14.dp

/**
 * 列表行统一的纵向内边距。
 *
 * 以前每页各写一个值：设置 14、历史 12、应用列表 12、云规则 14，同一类东西在四个页面
 * 里有三种行高。行内上下留白只认这一个常量。
 */
val ListRowVerticalPadding = 14.dp

/**
 * 状态色只在这里定义一次，页面里不要再写十六进制。
 *
 * 深色下必须换一组更亮的取值：`#E07000` 那种橙色压在半透明暗底上对比度不到 3:1，
 * 首页之前为此单独写了个 `#FFB340` 兜底，其它页面没有，于是同一个"警告"有两种颜色。
 * 现在统一在这里按明暗出值，调用方无感。
 */
object StatusColors {
    private val SuccessLight = Color(0xFF36D167)
    private val WarningLight = Color(0xFFE07000)
    private val DangerLight = Color(0xFFFF5A52)

    private val SuccessDark = Color(0xFF3DDC74)
    private val WarningDark = Color(0xFFFFB340)
    private val DangerDark = Color(0xFFFF6B63)

    /**
     * 中性色：既不是成功也不是警告的记录（比如「收到一条短信」这种纯记事）。
     *
     * 以前只有成功/警告/危险三档，一条普通短信被涂成绿色会被读成「处理成功」，
     * 涂成橙色又像出了问题。这类记录该是不带态度的灰色。
     */
    private val NeutralLight = Color(0xFF6B6B6B)
    private val NeutralDark = Color(0xFFB3B3B3)

    /**
     * 小号文字专用的深一档取值。
     *
     * 浅色下 `#36D167` 当 12sp 正文压在白卡上只有 1.9:1，首页那几行状态字基本看不清；
     * 当图标/底色没问题，当正文就得换这组。
     */
    private val SuccessTextLight = Color(0xFF12813F)
    private val WarningTextLight = Color(0xFFB45600)

    val SuccessText: Color
        @Composable get() = if (isSystemInDarkTheme()) SuccessDark else SuccessTextLight

    val WarningText: Color
        @Composable get() = if (isSystemInDarkTheme()) WarningDark else WarningTextLight

    val Success: Color
        @Composable get() = if (isSystemInDarkTheme()) SuccessDark else SuccessLight

    val Warning: Color
        @Composable get() = if (isSystemInDarkTheme()) WarningDark else WarningLight

    val Danger: Color
        @Composable get() = if (isSystemInDarkTheme()) DangerDark else DangerLight

    val Neutral: Color
        @Composable get() = if (isSystemInDarkTheme()) NeutralDark else NeutralLight
}