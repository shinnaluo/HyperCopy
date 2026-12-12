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
        images.forEach { bytes ->
            val text = recognize(bytes) ?: return@forEach
            if (text.isNotBlank()) builder.append('\n').append(text)
        }
        return builder.toString().trim().ifBlank { null }
    }

    /**
     * 直接识别一张已经解好的图（通知里的大图就是这种形态）。
     *
     * 不在这里 recycle：位图属于通知对象，别的地方可能还在用；识别期间它一直被引用着，结束后交给 GC。
     * 宽度超过 [MAX_WIDTH] 先缩一次——通知大图常常是整屏截图，原尺寸处理既慢又没必要。
     */
    fun recognize(bitmap: Bitmap): String? {
        if (bitmap.width <= 0 || bitmap.height <= 0) return null
        val scaled = if (bitmap.width > MAX_WIDTH) {
            val ratio = MAX_WIDTH.toFloat() / bitmap.width
            runCatching {
                Bitmap.createScaledBitmap(
                    bitmap,
                    MAX_WIDTH,
                    (bitmap.height * ratio).toInt().coerceAtLeast(1),
                    true,
                )
            }.getOrNull() ?: bitmap
        } else {
            bitmap
        }
        return try {
            val task = recognizer.process(InputImage.fromBitmap(scaled, 0))
            val result = Tasks.await(task, Config.MAIL_OCR_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            result.text
        } catch (error: Throwable) {
            HyperLog.d(TAG, "notification image ocr failed", error)
            null
        } finally {
            if (scaled !== bitmap) runCatching { scaled.recycle() }
        }
    }

    /** 缩图上限：再大对认字没帮助，只会把识别时间拖长。 */
    private const val MAX_WIDTH = 1600

    private fun recognize(bytes: ByteArray): String? {
        if (bytes.size < Config.MAIL_OCR_MIN_IMAGE_BYTES) return null
        if (bytes.size > Config.MAIL_OCR_MAX_IMAGE_BYTES) return null
        val bitmap = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
            ?: return null
        return try {
            // Tasks.await 会阻塞当前线程，调用方必须已经在后台线程上（MailCodePoller 就是）
            val task = recognizer.process(InputImage.fromBitmap(bitmap, 0))
            val result = Tasks.await(task, Config.MAIL_OCR_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            result.text
        } catch (error: Throwable) {
            HyperLog.d(TAG, "mail image ocr failed", error)
            null
        } finally {
            runCatching { bitmap.recycle() }
        }
    }
}