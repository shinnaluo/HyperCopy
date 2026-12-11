package io.github.hypercopy.data.settings

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 自动备份：每天在应用私有目录留一份整包快照，只保留最近 [KEEP] 份。
 *
 * 手动导出要用户自己记着点，而规则和分组是攒出来的东西，改坏了才想起来备份就晚了。
 * 这里只做「一天一份、留三份」：文件最多三份，加起来几十 KB，不存在吃存储的问题；
 * 文件名用日期，排序即先后，超过三份的直接删最老的。
 *
 * 同一天重复进入 App 不会重复写：当天文件已存在就跳过，除非那份是 0 字节（上次写到一半被杀）。
 */
object AutoBackup {
    private const val DIR_NAME = "auto-backup"
    private const val KEEP = 3
    private const val PREFIX = "hypercopy-auto-"
    private const val SUFFIX = ".json"

    private val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    /** 备份目录；设置页想展示份数时也能直接读。 */
    fun dir(context: Context): File = File(context.filesDir, DIR_NAME)

    /** 当天还没备份过就写一份，随后把超出的旧文件删掉。调用方负责放到后台线程。 */
    fun runIfDue(context: Context) {
        runCatching {
            val directory = dir(context).apply { mkdirs() }
            val today = File(directory, PREFIX + dayFormat.format(Date()) + SUFFIX)
            if (!today.exists() || today.length() == 0L) {
                // 先写临时文件再改名，避免中途被杀留下半份 JSON 被下次当成「今天的备份」
                val temp = File(directory, today.name + ".tmp")
                temp.writeText(FullBackup.export(context))
                if (!temp.renameTo(today)) {
                    temp.copyTo(today, overwrite = true)
                    temp.delete()
                }
            }
            trim(directory)
        }
    }

    private fun trim(directory: File) {
        val files = directory
            .listFiles { file -> file.isFile && file.name.startsWith(PREFIX) && file.name.endsWith(SUFFIX) }
            ?.sortedByDescending { it.name }
            ?: return
        files.drop(KEEP).forEach { it.delete() }
    }
}