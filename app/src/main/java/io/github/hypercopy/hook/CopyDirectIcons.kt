package io.github.hypercopy.hook

import android.content.Context

/**
 * 气泡图标这件事，系统认的是「资源名」，不是 URI。
 *
 * 反编译实证（aicr 4.14.0）：cue 生成器 `y79` 往 `copy_text_jump_app_icon_res` 里写的是
 * `w40.a(包名)` 的返回值——一个 `app_icon_xxx` / `notification_icon_website` 这样的
 * **drawable 资源名**，界面上再按名字去取图。之前我们往里塞的是自己拼的 `content://`
 * URI，名字对不上，系统取不到图，也就不会按这条新数据重建气泡。
 *
 * 所以这里直接问系统自己的 `w40.a(String)`，让图标名与系统那条路完全一致；
 * 取不到（新版本换名）就退回通用网页图标，别让气泡因为一个图标整块不显示。
 */
internal object CopyDirectIcons {

    /** 图标名生成器（混淆名，4.14.0 实测）。换版本失效时走兜底。 */
    private const val RES_CLASS = "w40"
    private const val ENTRY = "a"
    private const val FALLBACK = "notification_icon_website"

    /**
     * 包名 → 图标资源名。
     *
     * `w40.a` 只对系统内置的那二十来个 App 给出专属图标，其余一律回落到网页图标——
     * 和我们想要的「至少能显示、文案对」是一致的。
     */
    fun resName(classLoader: ClassLoader?, packageName: String): String {
        val resolved = runCatching {
            val loader = classLoader ?: return@runCatching null
            val clazz = Class.forName(RES_CLASS, false, loader)
            val instance = clazz.getField("INSTANCE").get(null)
            val method = clazz.getDeclaredMethod(ENTRY, String::class.java)
            method.isAccessible = true
            (method.invoke(instance, packageName) as? String)?.takeIf { it.isNotBlank() }
        }.getOrNull()
        return resolved ?: FALLBACK
    }

    /** 资源名 → aicr 自己包里的 drawable id；取不到返回 0，调用方据此别用。 */
    fun resId(context: Context, resName: String): Int = runCatching {
        if (resName.isBlank()) 0 else context.resources.getIdentifier(resName, "drawable", context.packageName)
    }.getOrDefault(0)
}
