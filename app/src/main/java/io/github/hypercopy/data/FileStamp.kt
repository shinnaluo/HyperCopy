package io.github.hypercopy.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 导出文件名里的时间戳只在这里生成。
 *
 * 规则导出、整包备份、运行日志三处各写过一遍同样的 `yyyyMMdd-HHmm`，改格式得改三个地方，
 * 漏一个就会出现「同一个 App 导出的文件命名风格不一致」。
 */
object FileStamp {
    fun stamp(now: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(now))

    fun fileName(prefix: String, extension: String, now: Long = System.currentTimeMillis()): String =
        "$prefix-${stamp(now)}.$extension"

    /**
     * 日志行前面的时间戳，精确到毫秒。
     *
     * `HyperLog` 写日志和 Shizuku 那边给 `logcat -T` 传起始时间用的是同一个格式，
     * 两边一旦写得不一样，抓回来的日志就会和自家日志对不上时间轴，所以只在这里定义一次。
     * 固定用 US 区域：这个格式是给 logcat 解析的，不能跟随用户语言。
     */
    fun logTimestamp(now: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date(now))
}