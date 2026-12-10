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
}