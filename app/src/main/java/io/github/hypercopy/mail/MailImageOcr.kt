package io.github.hypercopy.mail

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import java.util.concurrent.TimeUnit

/**
 * 邮件里的图片验证码识别。
 *
 * 用的是随包分发的 ML Kit 中文识别器（bundled，不依赖 Google Play 服务，国内 ROM 也能跑），
 * 中文模型本身覆盖拉丁字母，所以 `123456` 和 `AB12CD` 都能认。
 *
 * 只在「正文一个数字都没有、但邮件里有图片」时才调用。这是刻意的：OCR 比正则慢两个数量级，
 * 而且会认错字（`0` 认成 `O`、`1` 认成 `l`），**给错码比给不出更糟**。所以能用正则在
 * 正文里取到的，绝不走这条路。
 *
 * 识别结果原样拼进正文交给 [io.github.hypercopy.sms.SmsCodeExtractor]，由它按同一套规则挑码；
 * 认错字导致的乱码通常连关键词都匹配不上，会被自然地丢弃。
 *
 * 一次不成会重认一次，两条路按成本排队：
 *
 * 1. **灰度 + 对比度拉伸**（首选）。浅灰码印在白底上时识别器最缺的是对比度，拉伸一次往往就够了，
 *    而且不像放大那样只是把糊掉的边缘放大。
 * 2. **放大两倍**（兜底）。图本身没层次、或者系统拿不到像素缓冲区时退回老办法。
 *
 * 只在「认出了字、却没有一个数字」时才重试——什么都没认出来说明图里大概率没有文字
 * （logo、横幅），重试也白花时间。
 */
object MailImageOcr {
    private const val TAG = "HyperCopy"

    /** 识别器是个重对象，懒加载一次复用；首次调用会加载模型，约几百毫秒。 */
    private val recognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    /**
     * 依次识别几张图，把文字拼起来。
     *
     * @return 全部识别失败时返回 null，调用方据此保持原文不变。
     */
    fun recognizeAll(images: List<ByteArray>): String? {
        if (images.isEmpty()) return null
        val builder = StringBuilder()
        // 只给第一张放大重试的机会：一封邮件塞三张图的情况，码基本在第一张，
        // 每张都重试会把一轮轮询从十几秒拖到半分钟
        images.forEachIndexed { index, bytes ->
            val text = recognize(bytes, allowRetry = index == 0) ?: return@forEachIndexed
            if (text.isNotBlank()) builder.append('\n').append(text)
        }
        return builder.toString().trim().ifBlank { null }
    }

    /**
     * 直接识别一张已经解好的图（通知里的大图就是这种形态）。
     *
     * 不在这里 recycle 传入的位图：它属于通知对象，别的地方可能还在用，结束后交给 GC。
     * 自己缩放出来的副本则一定回收。
     */
    fun recognize(bitmap: Bitmap): String? = recognizeWithRetry(bitmap)

    /**
     * 识别一张图，必要时重认一次。
     *
     * 返回的是「有数字那次」的结果：两次都没数字就返回第一次的，交给上层按关键词挑码，
     * 至少日志和「未识别」记录里能看到识别到了什么。
     */
    private fun recognizeWithRetry(bitmap: Bitmap, allowRetry: Boolean = true): String? {
        if (bitmap.width <= 0 || bitmap.height <= 0) return null
        val first = shrinkAndRead(bitmap) ?: return null
        if (first.any { it.isDigit() }) return first
        // 一个字都没认出来，说明图里大概率没有文字（logo、横幅），重试只会白花时间
        if (first.isBlank()) return first
        if (!allowRetry) return first
        // 认出字了但没有数字：先拉对比度，拉不动（图本身没层次 / 拿不到像素）再放大兜底
        val second = readEnhanced(bitmap) ?: readUpscaled(bitmap)
        return if (second != null && second.any { it.isDigit() }) second else first
    }

    /**
     * 增强后重认：转灰度 + 按 2%/98% 分位拉伸对比度。
     *
     * 码图最典型的失败形态是「浅灰字 + 白底 + 压缩噪点」，识别器看到一片灰就什么都不认。
     * 线性拉伸把有效层次铺满 0–255，字和底的差距被拉开，比单纯放大有用得多——放大只是把
     * 已经糊掉的边缘按比例放大，没有增加任何信息。
     *
     * @return 增强不可用（图太扁没有层次、内存拿不到）时返回 null，让调用方退回放大
     */
    private fun readEnhanced(bitmap: Bitmap): String? {
        val base = if (bitmap.width > MAX_WIDTH) {
            scaleTo(bitmap, null, MAX_WIDTH) ?: return null
        } else {
            bitmap
        }
        val ownsBase = base !== bitmap
        try {
            // copy 出来的是可写副本：原图可能来自通知对象，不能就地改
            val canvas = runCatching { base.copy(Bitmap.Config.ARGB_8888, true) }
                .getOrNull() ?: return null
            try {
                if (!stretchContrast(canvas)) return null
                return read(canvas, Config.MAIL_OCR_RETRY_TIMEOUT_MS)
            } finally {
                runCatching { canvas.recycle() }
            }
        } finally {
            if (ownsBase) runCatching { base.recycle() }
        }
    }

    /** 放大两倍重认；放大后仍超过 [RETRY_MAX_WIDTH] 就不做，白花时间。 */
    private fun readUpscaled(bitmap: Bitmap): String? {
        val bigger = scaleTo(bitmap, RETRY_SCALE, RETRY_MAX_WIDTH) ?: return null
        val owned = bigger !== bitmap
        return try {
            read(bigger, Config.MAIL_OCR_RETRY_TIMEOUT_MS)
        } finally {
            if (owned) runCatching { bigger.recycle() }
        }
    }

    /**
     * 就地做灰度 + 对比度拉伸，逐行处理，内存只占一行。
     *
     * @return 图本身层次太少（拉伸只会放大噪点）时返回 false，调用方据此放弃这次增强
     */
    private fun stretchContrast(bitmap: Bitmap): Boolean {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return false
        val row = IntArray(width)
        val histogram = IntArray(256)
        for (y in 0 until height) {
            if (!readRow(bitmap, row, y)) return false
            row.forEach { histogram[luminanceOf(it)]++ }
        }
        val window = contrastWindow(
            histogram,
            width * height,
            CONTRAST_TRIM_PERCENT,
            MIN_CONTRAST_SPAN,
        ) ?: return false
        for (y in 0 until height) {
            if (!readRow(bitmap, row, y)) return false
            for (x in 0 until width) {
                val gray = stretchLuminance(luminanceOf(row[x]), window)
                row[x] = (0xFF shl 24) or (gray shl 16) or (gray shl 8) or gray
            }
            runCatching { bitmap.setPixels(row, 0, width, 0, y, width, 1) }.getOrElse { return false }
        }
        return true
    }

    private fun readRow(bitmap: Bitmap, row: IntArray, y: Int): Boolean =
        runCatching { bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1) }.isSuccess

    /** 太宽的图先缩到 [MAX_WIDTH]：整屏截图原尺寸处理又慢又没必要。 */
    private fun shrinkAndRead(bitmap: Bitmap): String? {
        if (bitmap.width <= MAX_WIDTH) return read(bitmap, Config.MAIL_OCR_TIMEOUT_MS)
        val shrunk = scaleTo(bitmap, null, MAX_WIDTH) ?: return read(bitmap, Config.MAIL_OCR_TIMEOUT_MS)
        val owned = shrunk !== bitmap
        return try {
            read(shrunk, Config.MAIL_OCR_TIMEOUT_MS)
        } finally {
            if (owned) runCatching { shrunk.recycle() }
        }
    }

    /**
     * 等比缩放到目标宽度。
     *
     * @param factor 放大倍数，null 时按 [maxWidth] 缩小
     * @return 缩放后的位图；不需要缩放或缩放失败时返回 null（调用方回落到原图）
     */
    private fun scaleTo(bitmap: Bitmap, factor: Float?, maxWidth: Int): Bitmap? {
        val targetWidth = if (factor != null) {
            (bitmap.width * factor).toInt()
        } else {
            maxWidth
        }
        if (targetWidth <= 0 || targetWidth == bitmap.width) return null
        if (factor != null && targetWidth > maxWidth) {
            // 已经很大的图不再放大：放大只会更慢，识别率也不会更好
            return null
        }
        val ratio = targetWidth.toFloat() / bitmap.width
        val targetHeight = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return runCatching {
            Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
        }.getOrNull()
    }

    private fun read(bitmap: Bitmap, timeoutMillis: Long): String? {
        return try {
            // Tasks.await 会阻塞当前线程，调用方必须已经在后台线程上
            val task = recognizer.process(InputImage.fromBitmap(bitmap, 0))
            val result = Tasks.await(task, timeoutMillis, TimeUnit.MILLISECONDS)
            result.text
        } catch (error: Throwable) {
            HyperLog.d(TAG, "mail image ocr failed", error)
            null
        }
    }

    /** 正常识别的宽度上限：再大对认字没帮助。 */
    private const val MAX_WIDTH = 1600

    /** 放大重试的倍数与宽度上限。 */
    private const val RETRY_SCALE = 2f
    private const val RETRY_MAX_WIDTH = 2400

    /** 对比度拉伸两端各切掉这么多比例：掐掉纯白底和个别噪点，剩下的层次铺满 0–255。 */
    private const val CONTRAST_TRIM_PERCENT = 2

    /** 有效层次少于这么多级就不拉伸：本来就没对比度的图，拉完只会更糊。 */
    private const val MIN_CONTRAST_SPAN = 24

    private fun recognize(bytes: ByteArray, allowRetry: Boolean): String? {
        if (bytes.size < Config.MAIL_OCR_MIN_IMAGE_BYTES) return null
        if (bytes.size > Config.MAIL_OCR_MAX_IMAGE_BYTES) return null
        val bitmap = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
            ?: return null
        return try {
            recognizeWithRetry(bitmap, allowRetry)
        } finally {
            runCatching { bitmap.recycle() }
        }
    }
}

/** 像素的感知亮度（0.299R + 0.587G + 0.114B，用整数算，够快也够准）。 */
internal fun luminanceOf(pixel: Int): Int {
    val r = (pixel shr 16) and 0xFF
    val g = (pixel shr 8) and 0xFF
    val b = pixel and 0xFF
    return (r * 299 + g * 587 + b * 114) / 1000
}

/**
 * 从亮度直方图里算出要保留的亮度区间。
 *
 * 两端各按 [trimPercent] 切掉尾巴：纯白底占了图的大半，不切的话拉伸等于没做；
 * 切完剩的跨度小于 [minSpan] 就返回 null——图本身没有层次，硬拉只会把噪点放大成黑斑。
 */
internal fun contrastWindow(
    histogram: IntArray,
    total: Int,
    trimPercent: Int = 2,
    minSpan: Int = 24,
): IntRange? {
    if (total <= 0 || histogram.size != 256) return null
    val trim = (total.toLong() * trimPercent / 100).toInt()
    var low = 0
    var acc = 0
    while (low < 255 && acc + histogram[low] <= trim) {
        acc += histogram[low]
        low++
    }
    var high = 255
    acc = 0
    while (high > 0 && acc + histogram[high] <= trim) {
        acc += histogram[high]
        high--
    }
    if (high - low < minSpan) return null
    return low..high
}

/** 把亮度按 [window] 线性铺到 0–255；超出区间的直接夹住。 */
internal fun stretchLuminance(value: Int, window: IntRange): Int {
    val span = window.last - window.first
    if (span <= 0) return value.coerceIn(0, 255)
    val mapped = (value - window.first) * 255 / span
    return mapped.coerceIn(0, 255)
}