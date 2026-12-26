package io.github.hypercopy.data.rules

import android.content.Context
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.AtomicWrite
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 一个已加入本地的云端短信关键词包。 */
data class SmsPack(
    val stableId: String,
    val name: String,
    val keywords: List<String>,
)

/**
 * 「这个关键词包加过没、加了哪些词」的账本。
 *
 * 以前只记在内存里（同一屏内显示「已加入」），退出再进来就忘了，
 * 也没法知道某个包往本地塞了哪些词，想撤都撤不掉。
 */
class SmsPackStore(context: Context) {

    private val file = File(context.filesDir, FILE_NAME)

    fun read(): Map<String, SmsPack> {
        return AtomicWrite.read(file) { text ->
            runCatching {
                val root = JSONObject(text)
                buildMap {
                    root.keys().forEach { id ->
                        val item = root.optJSONObject(id) ?: return@forEach
                        val keywords = item.optJSONArray("keywords")?.let { array ->
                            buildList {
                                for (index in 0 until array.length()) {
                                    val word = array.optString(index)
                                    if (word.isNotBlank()) add(word)
                                }
                            }
                        }.orEmpty()
                        put(id, SmsPack(stableId = id, name = item.optString("name"), keywords = keywords))
                    }
                }
            }.getOrNull()
        }.orEmpty()
    }

    fun save(stableId: String, name: String, keywords: List<String>) {
        if (stableId.isBlank()) return
        val current = read().toMutableMap()
        current[stableId] = SmsPack(stableId, name, keywords)
        write(current.values)
    }

    fun remove(stableId: String): SmsPack? {
        val current = read().toMutableMap()
        val removed = current.remove(stableId) ?: return null
        write(current.values)
        return removed
    }

    /** 整本导出：整包备份用，「哪几个包已经加过」也是配置的一部分。 */
    fun toJson(): JSONObject {
        val root = JSONObject()
        read().values.forEach { root.put(it.stableId, packJson(it)) }
        return root
    }

    /**
     * 用备份里的账本整本替换，返回**真正落盘**的份数。
     *
     * 备份里是 `{}` 就落一本空账本：那时确实一个包都没加过。
     *
     * 写盘失败必须报 0：编不进来还报份数，导入回执里「已恢复 N 份」是假的，
     * 云规则页上那些包又变回「加入」，用户手上却拿不到一个能解释的原因。
     */
    fun restore(root: JSONObject): Int {
        val packs = buildList {
            root.keys().forEach { id ->
                val item = root.optJSONObject(id) ?: return@forEach
                if (id.isBlank()) return@forEach
                val keywords = item.optJSONArray("keywords")?.let { array ->
                    buildList {
                        for (index in 0 until array.length()) {
                            array.optString(index).takeIf { it.isNotBlank() }?.let { add(it) }
                        }
                    }
                }.orEmpty()
                add(SmsPack(stableId = id, name = item.optString("name"), keywords = keywords))
            }
        }
        return smsPackRestoreCount(packs.size, write(packs))
    }

    private fun packJson(pack: SmsPack): JSONObject = JSONObject().apply {
        put("name", pack.name)
        put("keywords", JSONArray(pack.keywords))
    }

    private fun write(packs: Collection<SmsPack>): Boolean {
        return runCatching {
            val root = JSONObject()
            packs.forEach { pack -> root.put(pack.stableId, packJson(pack)) }
            AtomicWrite.write(file, root.toString())
        }.onFailure { HyperLog.e(TAG, "write failed", it) }
            .getOrDefault(false)
    }

    companion object {
        private const val TAG = "HyperCopy-SmsPack"
        const val FILE_NAME = "sms_packs.json"
    }
}

/**
 * 这一段算不算真的恢复进来了：写盘失败一律算 0。
 *
 * 抽成纯函数是为了能单测：读写文件要 Context，判断口径不用。
 */
internal fun smsPackRestoreCount(count: Int, written: Boolean): Int = if (written) count else 0