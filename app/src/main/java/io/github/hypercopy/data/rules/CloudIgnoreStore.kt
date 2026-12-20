package io.github.hypercopy.data.rules

import android.content.Context
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.AtomicWrite
import org.json.JSONObject
import java.io.File

/**
 * 「用户主动删掉的云规则」名册，俗称删除墓碑。
 *
 * 云规则的 id 是 `cloud_<分类>_<文件名>`，删掉之后本地就什么都不剩了；再点一次
 * 「下载全部」它又会被装回来，用户删一次装一次，来回打架。这里在删除时把这条的
 * id 和名字记下来，批量下载时按名册跳过，并给一句「N 条你删过，没有再装」。
 *
 * 名册只存放不自动清理：云端下架某条规则后，这一条会变成一条永远不会命中的死记录，
 * 影响仅仅是名册里多一行，用户在云规则页点一次「恢复」就清空了。
 */
class CloudIgnoreStore(context: Context) {

    private val file = File(context.filesDir, FILE_NAME)

    /** stableId -> 当时的规则名。名字只为了「已忽略」那行能说清是哪条。 */
    fun read(): Map<String, String> {
        return AtomicWrite.read(file) { text ->
            runCatching {
                val json = JSONObject(text)
                buildMap {
                    json.keys().forEach { key ->
                        val name = json.optString(key)
                        if (key.isNotBlank()) put(key, name)
                    }
                }
            }.getOrNull()
        }.orEmpty()
    }

    /** 记一批；同一个 id 再删一次覆盖名字即可。 */
    fun ignore(entries: Map<String, String>) {
        if (entries.isEmpty()) return
        val current = read().toMutableMap()
        var changed = false
        entries.forEach { (id, name) ->
            if (id.isBlank()) return@forEach
            if (current[id] != name) {
                current[id] = name
                changed = true
            }
        }
        if (!changed) return
        write(current)
    }

    /** 用户自己又点了一次下载：这条不算「不要了」，从名册里划掉。 */
    fun forget(stableId: String) {
        if (stableId.isBlank()) return
        val current = read()
        if (stableId !in current) return
        write(current - stableId)
    }

    /** 一批划掉：恢复快照后，回来的那些云规则不该还挂在「删过」名册里。 */
    fun forgetAll(stableIds: Collection<String>) {
        if (stableIds.isEmpty()) return
        val current = read()
        val remaining = current.filterKeys { it !in stableIds }
        if (remaining.size == current.size) return
        write(remaining)
    }

    /** 整本导出成 JSON：整包备份用，`{}` 就表示一本空名册。 */
    fun toJson(): JSONObject {
        val json = JSONObject()
        read().forEach { (stableId, name) -> json.put(stableId, name) }
        return json
    }

    /**
     * 用备份里的名册整本替换（不是合并），返回恢复的条数。
     *
     * 备份里写的是 `{}` 就落一本空名册：那份备份当时确实一条都没删过，
     * 恢复后不该把新机上原有的名册留下来。
     */
    fun restore(root: JSONObject): Int {
        val entries = buildMap {
            root.keys().forEach { key ->
                if (key.isNotBlank()) put(key, root.optString(key))
            }
        }
        write(entries)
        return entries.size
    }

    /** 「恢复已忽略」：整本清空，返回清掉了几条。 */
    fun clear(): Int {
        val current = read()
        if (current.isEmpty()) return 0
        write(emptyMap())
        return current.size
    }

    private fun write(entries: Map<String, String>) {
        runCatching {
            val json = JSONObject()
            entries.forEach { (id, name) -> json.put(id, name) }
            // 空名册直接落一个 {}，别留上一版的内容
            AtomicWrite.write(file, json.toString())
        }.onFailure { HyperLog.e(TAG, "write ignored cloud rules failed", it) }
    }

    companion object {
        private const val TAG = "HyperCopy-CloudIgnore"
        const val FILE_NAME = "cloud_ignored.json"
    }
}

/** 云端下发的规则 id 前缀；自建规则的 id 是随机 UUID，删了不该记名册。 */
internal const val CLOUD_RULE_ID_PREFIX = "cloud_"

/**
 * 挑出这次删除里属于云端规则的那些，返回 stableId -> 名字。
 *
 * 抽成纯函数是为了能单测：删除动作本身要碰文件系统，名册的取舍规则不用。
 */
internal fun cloudIgnoreEntries(deleted: List<RuleConfig>): Map<String, String> =
    deleted
        .filter { it.id.startsWith(CLOUD_RULE_ID_PREFIX) }
        .associate { it.id to it.name }