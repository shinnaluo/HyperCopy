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

    private fun write(packs: Collection<SmsPack>) {
        runCatching {
            val root = JSONObject()
            packs.forEach { pack ->
                root.put(
                    pack.stableId,
                    JSONObject().apply {
                        put("name", pack.name)
                        put("keywords", JSONArray(pack.keywords))
                    },
                )
            }
            AtomicWrite.write(file, root.toString())
        }.onFailure { HyperLog.e(TAG, "write failed", it) }
    }

    companion object {
        private const val TAG = "HyperCopy-SmsPack"
        const val FILE_NAME = "sms_packs.json"
    }
}