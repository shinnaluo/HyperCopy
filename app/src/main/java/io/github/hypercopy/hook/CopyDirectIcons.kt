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

    /**
     * 系统一定有、且一定画得出来的一张图（`wu8.notification_icon_website`）。
     *
     * 这是 HyperEnhance 的同一招：拿不到目标 App 的专属图标时，它也是把这张通用网页图
     * 塞给气泡，而不是留空。留空的代价见 [io.github.hypercopy.hook.CopyDirectHook] 里
     * `iconUri` 的注释。
     */
    const val WEB_FALLBACK = "notification_icon_website"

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
        return resolved ?: WEB_FALLBACK
    }

    /**
     * 这个图标名在 aicr 包里真的存在吗？不存在就换成通用网页图。
     *
     * `w40.a(pkg)` 只是把包名拼成 `app_icon_<pkg 点换下划线>`，它不检查图在不在
     * （反编译实证：一串 `replace` 加一个 `"app_icon_"`）。夸克、123 网盘这些系统
     * 不认识的包，拼出来的名字在 aicr 里没有对应 drawable，写进 cue 就等于没图标，
     * 写进 `pm4.f` 的 `iconUri` 就等于整条数据作废。所以名字必须落地校验一次。
     */
    fun usableResName(context: Context?, resName: String?): String {
        val name = resName?.takeIf { it.isNotBlank() } ?: return WEB_FALLBACK
        if (context == null) return name
        return if (resId(context, name) != 0) name else WEB_FALLBACK
    }

    /** 资源名 → aicr 自己包里的 drawable id；取不到返回 0，调用方据此别用。 */
    fun resId(context: Context, resName: String): Int = runCatching {
        if (resName.isBlank()) 0 else context.resources.getIdentifier(resName, "drawable", context.packageName)
    }.getOrDefault(0)
}
