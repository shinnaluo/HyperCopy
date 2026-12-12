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
 * 一次不成会放大再认一次：邮件里的码图常常只有几十像素高，直接喂给识别器时数字糊成一团，
 * 但把它放大两倍就清楚了。只在「认出了字、却没有一个数字」时才重试——什么都没认出来
 * 说明图里大概率根本没有文字（logo、横幅），放大也白花时间。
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
     * 识别一张图，必要时放大重试一次。
     *
     * 返回的是「有数字那次」的结果：两次都没数字就返回第一次的，交给上层按关键词挑码，
     * 至少日志和「未识别」记录里能看到识别到了什么。
     */
    private fun recognizeWithRetry(bitmap: Bitmap, allowRetry: Boolean = true): String? {
        if (bitmap.width <= 0 || bitmap.height <= 0) return null
        val first = shrinkAndRead(bitmap) ?: return null
        if (first.any { it.isDigit() }) return first
        // 一个字都没认出来，说明图里大概率没有文字（logo、横幅），放大只会白花时间
        if (first.isBlank()) return first
        if (!allowRetry) return first
        // 认出字了但没有数字：多半是码太小或糊了，放大一倍再来一次
        val bigger = scaleTo(bitmap, RETRY_SCALE, RETRY_MAX_WIDTH) ?: return first
        val owned = bigger !== bitmap
        return try {
            val second = read(bigger, Config.MAIL_OCR_RETRY_TIMEOUT_MS)
            if (second != null && second.any { it.isDigit() }) second else first
        } finally {
            if (owned) runCatching { bigger.recycle() }
        }
    }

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