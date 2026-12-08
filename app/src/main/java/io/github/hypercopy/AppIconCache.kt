package io.github.hypercopy

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AppIconCache {
    /** 图标按 96px 存，最多留 128 个（约 3MB），超出按最近最少使用淘汰，避免长跑内存只涨不降。 */
    private val icons = LruCache<String, Bitmap>(128)

    /** 「取不到图标」的包名同样要有上限：包名集合以前只增不减，装装卸卸久了会一直涨。 */
    private val missing = LruCache<String, Boolean>(128)

    fun get(packageName: String): Bitmap? = icons.get(packageName)

    fun hasResult(packageName: String): Boolean = packageName.isBlank() || icons.get(packageName) != null || missing.get(packageName) == true

    fun loadNow(context: Context, packageName: String): Bitmap? {
        if (packageName.isBlank()) return null
        icons.get(packageName)?.let { return it }
        if (missing.get(packageName) == true) return null

        return runCatching {
            context.packageManager.getApplicationIcon(packageName)
                .toBitmap(width = 96, height = 96)
        }.onSuccess { icon ->
            icons.put(packageName, icon)
        }.onFailure {
            missing.put(packageName, true)
        }.getOrNull()
    }

    suspend fun load(context: Context, packageName: String): Bitmap? = withContext(Dispatchers.IO) {
        loadNow(context, packageName)
    }
}
