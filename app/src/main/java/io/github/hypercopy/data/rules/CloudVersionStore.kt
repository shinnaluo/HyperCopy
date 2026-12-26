package io.github.hypercopy.data.rules

import android.content.Context
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.AtomicWrite
import org.json.JSONObject
import java.io.File

/**
 * 记录「本地这条云规则装的是哪个版本」。
 *
 * 规则仓库里的同一条规则会持续修，光凭 id 只能判断「装过」，判断不了「是不是最新」；
 * 这里把下载时远端的内容 hash 存下来，列表就能标出「有新版本」。
 */
class CloudVersionStore(context: Context) {

    private val file = File(context.filesDir, FILE_NAME)

    fun read(): Map<String, String> {
        return AtomicWrite.read(file) { text ->
            runCatching {
                val json = JSONObject(text)
                buildMap {
                    json.keys().forEach { key -> put(key, json.optString(key)) }
                }
            }.getOrNull()
        }.orEmpty()
    }

    /** 整包备份导出用：整份版本名册原样带走。 */
    fun toJson(): JSONObject {
        val json = JSONObject()
        read().forEach { (stableId, hash) -> json.put(stableId, hash) }
        return json
    }

    /**
     * 整包备份还原用：以备份为准整份替换（和「已删云规则名册」同一口径）。
     *
     * 不还原这份名册的后果：换机后每条云规则都算「没装过」，列表标不出「有新版本」，
     * 用户明明备份里带着已经装到哪一版，却得自己一条条点进去对。
     *
     * 返回值是**真正落盘**的条数：写盘失败返回 0。以前不管写没写成功都返回 entries.size，
     * 导入回执里「已恢复」是假的，用户要到换机后看见满屏「有新版本」才发现这一段没进来。
     */
    fun restore(root: JSONObject): Int {
        val raw = buildMap {
            root.keys().forEach { key -> put(key, root.optString(key)) }
        }
        val entries = cloudVersionEntries(raw)
        val json = JSONObject()
        entries.forEach { (stableId, hash) -> json.put(stableId, hash) }
        val written = runCatching { AtomicWrite.write(file, json.toString()) }
            .onFailure { HyperLog.e(TAG, "restore failed", it) }
            .isSuccess
        return cloudVersionRestoreCount(entries, written)
    }

    fun save(stableId: String, hash: String) {
        if (stableId.isBlank() || hash.isBlank()) return
        val current = read().toMutableMap()
        if (current[stableId] == hash) return
        current[stableId] = hash
        runCatching {
            val json = JSONObject()
            current.forEach { (key, value) -> json.put(key, value) }
            AtomicWrite.write(file, json.toString())
        }.onFailure { HyperLog.e(TAG, "save failed", it) }
    }

    companion object {
        private const val TAG = "HyperCopy-CloudVersion"
        const val FILE_NAME = "cloud_versions.json"
    }
}

/**
 * 备份里那段名册里真正能用的条目：空 id、空 hash 都不要。
 *
 * 抽成纯函数是为了能单测：真正读写文件的那段要 Context，取舍规则不用。
 */
internal fun cloudVersionEntries(raw: Map<String, String>): Map<String, String> =
    raw.filterKeys { it.isNotBlank() }.filterValues { it.isNotBlank() }

/**
 * 这一段算不算真的恢复进来了。
 *
 * 写盘失败时必须是 0：导入回执按条数判断「这一段是不是坏了」（见 FullBackup.sectionFailed），
 * 报回来了却一个字节都没落盘，用户下次开列表只看到每条云规则都「没装过」。
 */
internal fun cloudVersionRestoreCount(entries: Map<String, String>, written: Boolean): Int =
    if (written) entries.size else 0
