package io.github.hypercopy.ui.glass

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 应用内点链接时弹出的液态玻璃菜单。
 *
 * 用传统 View 而不是 Compose：这东西是在别人的进程、别人的 Activity 上弹一个 Dialog，
 * 越轻越好——Compose 首次组合动辄几十毫秒，正好落在「点了没反应」的体感窗口里。
 *
 * 玻璃的做法是从宿主窗口当前画面里，把菜单将要盖住的那一块用 RenderNode 重绘一遍
 * 并加高斯模糊，铺在菜单底下；不是系统窗口模糊，也就不需要任何额外权限。
 * 宿主画面在这一刻是静止的（链接刚点下去），所以看起来就是真的透过去了。
 *
 * 结构上分两层，别混：窗口是全屏透明的（点空白处要能关），玻璃卡片是贴底的一张
 * 圆角浮层，模糊层被裁剪在卡片轮廓里——要是把圆角和模糊直接设在窗口那一层，
 * 就变成「整块屏幕罩上一层毛玻璃」了。
 *
 * 对外只有一个 [show]：传几列字符串 + 一个按下标回调，Java 侧调起来不用碰 Kotlin 的
 * 函数类型；下标由调用方自己排——末尾补「原样打开」「复制链接」两行也归调用方。
 */
object GlassMenu {

    private const val DIM_AMOUNT = 0.22f
    private const val CARD_MAX_WIDTH_DP = 400
    private const val CARD_SIDE_MARGIN_DP = 20
    private const val CARD_BOTTOM_MARGIN_DP = 36
    private const val CORNER_RADIUS_DP = 26

    /** 按下标回调。取消（点外面/返回）不回调，由 [OnCancel] 通知。 */
    fun interface Picker {
        fun onPick(index: Int)
    }

    /**
     * @param titles     每行主文案
     * @param subtitles  每行副文案，允许 null / 空
     * @param iconPkgs   每行取图标的包名，null 表示固定项（原样打开 / 复制链接），不画图标
     * @return true 表示菜单已经弹出来了；false 表示这个 Activity 已经不适合弹窗，调用方按原样放行
     */
    @JvmStatic
    @JvmOverloads
    fun show(
        activity: Activity,
        urlHost: String,
        titles: List<String>,
        subtitles: List<String?>,
        iconPkgs: List<String?>,
        picker: Picker,
        onCancel: Runnable? = null,
    ): Boolean {
        if (activity.isFinishing) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1 && activity.isDestroyed) return false
        val dialog = Dialog(activity, android.R.style.Theme_Material_Light_NoActionBar)
        runCatching { dialog.requestWindowFeature(Window.FEATURE_NO_TITLE) }
        val dark = isDark(activity)
        val density = activity.resources.displayMetrics.density
        val root = FrameLayout(activity)
        val card = GlassCard(activity, dark)
        card.render(urlHost, titles, subtitles, iconPkgs) { index ->
            dialog.dismiss()
            picker.onPick(index)
        }
        val screenWidth = activity.resources.displayMetrics.widthPixels
        val side = (CARD_SIDE_MARGIN_DP * density).toInt()
        val width = minOf(screenWidth - side * 2, (CARD_MAX_WIDTH_DP * density).toInt())
        val cardParams = FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = (CARD_BOTTOM_MARGIN_DP * density).toInt()
        }
        root.addView(card, cardParams)
        // 窗口是全屏透明的，落在卡片外面的点击算「取消」
        root.setOnClickListener { runCatching { dialog.dismiss() } }
        dialog.setContentView(root)
        val window = dialog.window ?: return false
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(DIM_AMOUNT)
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        if (onCancel != null) dialog.setOnCancelListener { onCancel.run() }
        if (runCatching { dialog.show() }.isFailure) return false
        card.play()
        return true
    }

    private fun isDark(context: Context): Boolean {
        val mask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mask == Configuration.UI_MODE_NIGHT_YES
    }

    /** 玻璃卡片本体：模糊底 + 玻璃描边 + 一排选项。 */
    private class GlassCard(private val host: Activity, private val dark: Boolean) : FrameLayout(host) {

        private val density = resources.displayMetrics.density
        private val radius = CORNER_RADIUS_DP * density
        private val body = LinearLayout(host)
        private val highlight = Highlight(host)
        private var label: TextView? = null
        private var frost: Frost? = null
        private var captured = false

        init {
            // 卡片自身可点，别让点击穿透到下面那层「点外面关闭」
            isClickable = true
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radius
                setColor(if (dark) 0xC4242A33.toInt() else 0xC7FFFFFF.toInt())
                setStroke((0.7f * density).toInt().coerceAtLeast(1), if (dark) 0x33FFFFFF else 0x66FFFFFF)
            }
            // 圆角裁剪：模糊层必须跟着圆角走，否则四角会露出方形的毛玻璃
            clipToOutline = true
            body.orientation = LinearLayout.VERTICAL
            body.setPadding(0, (10 * density).toInt(), 0, (12 * density).toInt())
            addView(body, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            addView(highlight, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }

        fun render(
            urlHost: String,
            titles: List<String>,
            subtitles: List<String?>,
            iconPkgs: List<String?>,
            onPick: (Int) -> Unit,
        ) {
            // 标题行：只写域名，不写整条链接——链接一长就成两行糊字
            label = TextView(host).apply {
                text = urlHost
                textSize = 12f
                alpha = 0.62f
                setTextColor(if (dark) Color.WHITE else Color.BLACK)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
                setPadding((20 * density).toInt(), (8 * density).toInt(), (20 * density).toInt(), (6 * density).toInt())
            }
            body.addView(label)
            titles.forEachIndexed { index, title ->
                body.addView(
                    row(
                        title = title,
                        subtitle = subtitles.getOrNull(index),
                        iconPkg = iconPkgs.getOrNull(index),
                    ) { onPick(index) },
                )
            }
        }

        private fun row(title: String, subtitle: String?, iconPkg: String?, onClick: () -> Unit): View {
            val row = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding((18 * density).toInt(), 0, (18 * density).toInt(), 0)
                isClickable = true
                isFocusable = true
                background = selectable()
                setOnClickListener { onClick() }
            }
            row.addView(icon(iconPkg), LinearLayout.LayoutParams((34 * density).toInt(), (34 * density).toInt()).apply {
                marginEnd = (14 * density).toInt()
            })
            val texts = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(TextView(host).apply {
                text = title
                textSize = 15f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(if (dark) Color.WHITE else 0xF2000000.toInt())
            })
            subtitle?.takeIf { it.isNotBlank() }?.let { sub ->
                texts.addView(TextView(host).apply {
                    text = sub
                    textSize = 11.5f
                    alpha = 0.55f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTextColor(if (dark) Color.WHITE else Color.BLACK)
                })
            }
            row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (52 * density).toInt(),
            )
            return row
        }

        private fun icon(pkg: String?): View {
            val size = (34 * density).toInt()
            val drawable: Drawable? = pkg?.let {
                // 宿主进程里查别的包图标可能被包可见性挡住，失败就当没有，别让菜单起不来
                runCatching { host.packageManager.getApplicationIcon(it) }.getOrNull()
            }
            val view: View = if (drawable != null) {
                ImageView(host).apply { setImageDrawable(drawable) }
            } else {
                View(host).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(if (dark) 0x2EFFFFFF else 0x14000000)
                    }
                }
            }
            view.layoutParams = LinearLayout.LayoutParams(size, size)
            return view
        }

        private fun selectable() = StateListDrawable().apply {
            addState(
                intArrayOf(android.R.attr.state_pressed),
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 14f * density
                    setColor(if (dark) 0x22FFFFFF else 0x12000000)
                },
            )
            addState(intArrayOf(), ColorDrawable(Color.TRANSPARENT))
        }

        fun play() {
            alpha = 0f
            translationY = 18f * density
            scaleX = 0.96f
            scaleY = 0.96f
            animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                .setDuration(190L)
                .setInterpolator(PathInterpolator(0.2f, 0.9f, 0.2f, 1f))
                .start()
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            // 必须等自己在屏幕上有了确定位置，才知道要采样宿主画面的哪一块
            post {
                if (!captured) {
                    captured = true
                    attachFrost()
                }
            }
        }

        private fun attachFrost() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
            if (width <= 0 || height <= 0) return
            val location = IntArray(2)
            getLocationOnScreen(location)
            val frostView = runCatching {
                Frost(host, location[0], location[1], width, height)
            }.getOrNull() ?: return
            frost = frostView
            addView(frostView, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }

        override fun onDetachedFromWindow() {
            frost?.release()
            frost = null
            super.onDetachedFromWindow()
        }
    }

    /** 一条极细的顶部高光：玻璃感主要来自这道边，没有它就是一坨半透明色块。 */
    private class Highlight(context: Context) : View(context) {
        private val density = resources.displayMetrics.density
        private val radius = CORNER_RADIUS_DP * density
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = density * 0.9f
            shader = LinearGradient(
                0f, 0f, 0f, 240f * density,
                intArrayOf(0x66FFFFFF, 0x14FFFFFF, 0x00FFFFFF),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        private val rect = Rect()

        override fun onDraw(canvas: Canvas) {
            rect.set(1, 1, width - 1, height - 1)
            canvas.drawRoundRect(
                rect.left.toFloat(), rect.top.toFloat(), rect.right.toFloat(), rect.bottom.toFloat(),
                radius, radius, paint,
            )
        }
    }

    /** 把宿主窗口里「卡片正下方」那一块画面重绘一份并模糊，当作卡片的底。 */
    private class Frost(
        private val source: Activity,
        private val left: Int,
        private val top: Int,
        private val width: Int,
        private val height: Int,
    ) : View(source) {

        private val node = RenderNode("hypercopy.glass.backdrop")
        private var recorded = false

        init {
            isClickable = false
            isFocusable = false
            record()
        }

        private fun record() {
            val decor = source.window?.decorView ?: return
            if (width <= 0 || height <= 0) return
            // 1/3 分辨率足够：反正要模糊，全分辨率只是白烧显存
            val w = (width + 2) / 3
            val h = (height + 2) / 3
            val hostLocation = IntArray(2)
            decor.getLocationOnScreen(hostLocation)
            val dx = (hostLocation[0] - left).toFloat()
            val dy = (hostLocation[1] - top).toFloat()
            runCatching {
                node.setPosition(0, 0, w, h)
                node.setRenderEffect(
                    RenderEffect.createBlurEffect(
                        9f * resources.displayMetrics.density,
                        9f * resources.displayMetrics.density,
                        Shader.TileMode.CLAMP,
                    ),
                )
                val canvas = node.beginRecording()
                try {
                    canvas.scale(w / width.toFloat(), h / height.toFloat())
                    // 平移后坐标系 = 宿主窗口坐标；裁出「屏幕上卡片那一块」
                    canvas.translate(dx, dy)
                    canvas.clipRect(-dx, -dy, -dx + width.toFloat(), -dy + height.toFloat())
                    decor.draw(canvas)
                } finally {
                    node.endRecording()
                }
                recorded = node.hasDisplayList()
            }
        }

        override fun onDraw(canvas: Canvas) {
            if (!recorded || !canvas.isHardwareAccelerated) return
            val count = canvas.save()
            canvas.scale(width / node.width.toFloat(), height / node.height.toFloat())
            canvas.drawRenderNode(node)
            canvas.restoreToCount(count)
        }

        fun release() {
            recorded = false
            runCatching { node.discardDisplayList() }
        }
    }
}