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