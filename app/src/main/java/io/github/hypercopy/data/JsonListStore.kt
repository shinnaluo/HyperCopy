package io.github.hypercopy.data

import android.content.Context
import io.github.hypercopy.HyperLog
import org.json.JSONArray
import org.json.JSONObject

/**
 * 活动记录和跳转历史都是「files 目录下一个 JSON 数组文件，只留最近 N 条」，
 * 以前两边各写一遍读文件、解析、吞异常的代码，这里收成一份。
 *
 * 坏文件一律当作空列表处理：历史记录丢了不算故障，但不能因为读到半截 JSON 就崩在启动路径上。
 */
internal object JsonListStore {

    fun readItems(context: Context, fileName: String, tag: String): List<JSONObject> {
        val file = context.filesDir.resolve(fileName)
        // 主文件坏了（半截 JSON）就退回上一份完整备份，别把历史记录当成「本来就没有」
        val items = AtomicWrite.read(file) { text ->
            runCatching {
                val array = JSONArray(text)
                buildList {
                    for (index in 0 until array.length()) {
                        array.optJSONObject(index)?.let { add(it) }
                    }
                }
            }.getOrElse {
                HyperLog.w(tag, "read $fileName failed: ${it.message}")
                null
            }
        }
        return items.orEmpty()
    }

    fun write(context: Context, fileName: String, array: JSONArray, tag: String): Boolean =
        runCatching { AtomicWrite.write(context.filesDir.resolve(fileName), array.toString()) }
            .onFailure { HyperLog.w(tag, "write $fileName failed: ${it.message}") }
            .isSuccess
}