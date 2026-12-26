package io.github.hypercopy.clipboard.privileged

import android.content.Context
import android.graphics.Rect
import android.view.WindowManager

/**
 * 小窗（freeform）打开时用的落位尺寸。
 *
 * 只给 `windowingMode=5`、不给 bounds 时，尺寸由系统自己记着——HyperOS 上默认只有屏宽
 * 三分之一左右，「添加云下载」这种要看清一长串磁力链接的界面直接被截断，两边还压着底下的
 * 主界面。所以这里按屏幕可用区自己算：够大，但离全屏还留一段，免得系统把它升成全屏。
 *
 * 坐标是 display 坐标：可用区从 `maximumWindowMetrics.bounds` 来，已经扣掉状态栏和导航栏，
 * 原点不一定是 (0,0)，所以居中要相对可用区算。
 */
object FreeformBounds {

    /** 竖屏：可用宽 86%、可用高 74%。 */
    private const val PORTRAIT_WIDTH_RATIO = 0.86f
    private const val PORTRAIT_HEIGHT_RATIO = 0.74f

    /** 横屏：宽度收一点给侧栏留位置，高度给足。 */
    private const val LANDSCAPE_WIDTH_RATIO = 0.66f
    private const val LANDSCAPE_HEIGHT_RATIO = 0.86f

    /** 顶部留白：竖屏一成，横屏半成多一点。 */
    private const val PORTRAIT_TOP_RATIO = 0.10f
    private const val LANDSCAPE_TOP_RATIO = 0.06f

    /** 算好的落位。纯整数，单测里不必碰 `android.graphics.Rect` 的桩实现。 */
    data class Box(val left: Int, val top: Int, val width: Int, val height: Int) {
        val right: Int get() = left + width
        val bottom: Int get() = top + height

        fun toRect(): Rect = Rect(left, top, right, bottom)
    }

    /** 按当前屏幕可用区算一次；拿不到系统尺寸就返回 null，调用方按系统默认尺寸起小窗。 */
    fun forContext(context: Context): Box? {
        val area = usableArea(context) ?: return null
        return compute(area.left, area.top, area.width(), area.height())
    }

    fun compute(areaLeft: Int, areaTop: Int, areaWidth: Int, areaHeight: Int): Box {
        val width0 = areaWidth.coerceAtLeast(1)
        val height0 = areaHeight.coerceAtLeast(1)
        val landscape = width0 > height0
        val widthRatio = if (landscape) LANDSCAPE_WIDTH_RATIO else PORTRAIT_WIDTH_RATIO
        val heightRatio = if (landscape) LANDSCAPE_HEIGHT_RATIO else PORTRAIT_HEIGHT_RATIO
        val topRatio = if (landscape) LANDSCAPE_TOP_RATIO else PORTRAIT_TOP_RATIO

        val width = (width0 * widthRatio).toInt().coerceIn(1, width0)
        val height = (height0 * heightRatio).toInt().coerceIn(1, height0)
        // 水平居中、垂直靠上：键盘弹出来时窗口下半截被盖住，靠上一点才看得到输入框
        val left = areaLeft + (width0 - width) / 2
        val top = areaTop + (height0 * topRatio).toInt()
        val bottom = (top + height).coerceAtMost(areaTop + height0)
        return Box(left = left, top = top, width = width, height = bottom - top)
    }

    /**
     * 屏幕可用区。
     *
     * 用 `getMaximumWindowMetrics()` 而不是 `Display.getRealSize()`：后者含状态栏和导航栏，
     * 按它算出来的窗口底部一截会压在手势条下面。
     */
    private fun usableArea(context: Context): Rect? = runCatching {
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager.maximumWindowMetrics.bounds
    }.getOrNull()
}
