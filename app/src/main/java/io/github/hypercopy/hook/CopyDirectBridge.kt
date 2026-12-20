package io.github.hypercopy.hook

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.core.content.FileProvider
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.rules.resolveRuleCandidates
import io.github.hypercopy.data.rules.rulesFromJson
import io.github.hypercopy.clipboard.handling.SystemLinkHandler
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * 复制直达（`com.xiaomi.aicr` 的 `GetCopyDirectDataHandler`）与 HyperCopy 规则库之间的桥。
 *
 * 系统自己只认它内置的那二十来个 App（淘宝、京东、支付宝、百度网盘、浏览器…），
 * 命中不了就给个「在浏览器中打开」或者干脆不给气泡。这里做的事只有一件：
 * 用 HyperCopy 同一份规则重新算一次，命中了就把系统那个「打开哪个 App」换成规则里的目标。
 *
 * 匹配和执行都靠自己，所以规则由 App 端通过 prefs 推过来（见 RuleSnapshotSync），
 * 这里只读——气泡只活几秒，等不起一次 App 冷启动。
 *
 * 任何一步出问题都必须原样放行系统结果：宁可少接管一次，也不能让复制后什么都不弹。
 */
internal object CopyDirectBridge {

    private const val ICON_SIZE_PX = 96
    private const val DETAIL_MAX = 60

    /** 命中后要交给系统气泡的东西：文案、图标、跳转意图。 */
    class Decision(
        val packageName: String,
        /** App 自己的名字（「夸克网盘」），气泡上的「在 X 中打开」要拆成名字和模板两半用。 */
        val label: String,
        val title: String,
        val detail: String,
        /**
         * 气泡认的图标是 aicr 自己的 drawable **资源名**（`app_icon_xxx` /
         * `notification_icon_website`），不是 URI。cue 那条路直接写这个名字，
         * handler 那条路再用 `pm4.g(Context, int)` 把它换成系统自己的 URI。
         */
        val iconRes: String,
        val iconUri: String?,
        val intent: Intent,
    )

    /**
     * 拿这段文本去规则库里找第一条「目标已安装」的命中。
     *
     * [rulesJson] 是 App 推过来的启用规则快照；空串或坏 JSON 一律当没有规则——
     * 那是同步还没跑到或者被清掉了，不是用户删光了规则，不该报错。
     */
    fun resolve(
        context: Context,
        text: String,
        rulesJson: String?,
        classLoader: ClassLoader? = null,
    ): Decision? {
        if (text.isBlank() || rulesJson.isNullOrBlank()) return null
        // 快照坏掉是「App 还没同步过来」或者「刚被清掉」，属于正常状态，不当错误报
        val rules = runCatching { rulesFromJson(rulesJson) }.getOrNull() ?: return null
        if (rules.isEmpty()) return null
        val packageManager = context.packageManager
        // 这里不能用 runCatching(...).getOrNull()：那会把「规则引擎抛了异常」也变成「没命中」，
        // 于是我们在 App 里看到规则能跳、在气泡里却永远不生效，还没有任何线索。
        val matched = try {
            resolveRuleCandidates(
                text = text,
                rules = rules,
                packageManager = packageManager,
                limit = 1,
                isGenericBrowser = { packageName -> SystemLinkHandler.isGenericWebPackage(context, packageName) },
            ).firstOrNull()?.match
        } catch (t: Throwable) {
            HyperLog.d(HyperLog.TAG, "copy direct resolve failed", t)
            return null
        } ?: return null
        val intent = matched.intent
        if (intent.component == null && intent.`package` == null) return null
        val packageName = intent.`package` ?: intent.component?.packageName ?: return null
        val label = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
        }.getOrNull().orEmpty().ifBlank { packageName }
        return Decision(
            packageName = packageName,
            label = label,
            title = openTitle(label),
            detail = matched.rule.name.take(DETAIL_MAX),
            iconRes = CopyDirectIcons.resName(classLoader, packageName),
            iconUri = writeIcon(context, packageName, classLoader),
            intent = intent.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) },
        )
    }

    /**
     * 不看规则库的那条底线：从文本里的域名直接认出网盘。
     *
     * 规则快照为空（App 侧还没同步、或刚被清掉）时，[resolve] 一定返回 null，
     * 气泡就原样落回系统的「获取小米浏览器应用」。HyperEnhance 之所以稳，是因为它压根
     * 不查规则库。这里照它的思路补一条：域名认得出、目标 App 装了、能接 VIEW，就接管。
     *
     * 目标没装或不受理时返回 null——那样跳过去只会弹「应用未安装」，不如让系统自己兜。
     */
    fun resolveBuiltIn(context: Context, text: String?, classLoader: ClassLoader? = null): Decision? {
        val target = CopyDirectDriveTable.lookup(text) ?: return null
        val url = CopyDirectDriveTable.firstUrl(text) ?: return null
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            setPackage(target.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent.resolveActivity(context.packageManager) == null) return null
        val label = runCatching {
            context.packageManager.getApplicationLabel(
                context.packageManager.getApplicationInfo(target.packageName, 0),
            ).toString()
        }.getOrNull().orEmpty().ifBlank { target.label }
        return Decision(
            packageName = target.packageName,
            label = label,
            title = openTitle(label),
            detail = target.label.take(DETAIL_MAX),
            // 图标名不猜。表里那串 `app_icon_xxx` 只对系统内置的几个 App 成立，
            // 夸克这种系统压根不认识的包根本没有对应 drawable，猜错就等于没图标。
            // 有 aicr 的类加载器就直接问它自己的 `w40.a(pkg)`——它对认不出的包会
            // 老老实实回 `notification_icon_website`，正是气泡画得出来的那张图。
            iconRes = if (classLoader != null) {
                CopyDirectIcons.resName(classLoader, target.packageName)
            } else {
                target.iconRes
            },
            iconUri = writeIcon(context, target.packageName, classLoader),
            intent = intent,
        )
    }

    /** 两条接管路的日志前缀不一样（`b():` / `cue:`），口径由调用方给。 */
    fun interface Trace {
        fun log(text: String)
    }

    /**
     * 两级判定：先问用户自己的规则，没命中再走只认域名的内置网盘表。
     *
     * 这两步的顺序是硬的——反过来就等于用户删掉的规则还在生效，或者用户特意排在上面的
     * 目标被内置表抢先。[resolve] 和 [resolveBuiltIn] 各自的取舍写在各自的注释里。
     *
     * 以前这段十几行在 `CopyDirectHook.rewrite` 和 `CopyDirectCue.rewrite` 里各抄一份，
     * 改一处忘另一处就会出现「`pm4.b` 那条路修好了，cue 那条路还落回浏览器」——
     * 而这两条路在真机上命中哪条，取决于系统版本走哪个入口，肉眼看不出。
     *
     * @param trace 规则没命中时回调一次（内置表的结果，可能仍为 null），用来打一句诊断；
     *   前缀由调用方拼，两处出处不同，日志里必须分得开。
     */
    fun decide(
        context: Context,
        text: String,
        snapshot: String?,
        classLoader: ClassLoader? = null,
        trace: Trace? = null,
    ): Decision? {
        val fromRules = if (snapshot.isNullOrEmpty()) {
            null
        } else {
            resolve(context, text, snapshot, classLoader)
        }
        if (fromRules != null) return fromRules
        val builtIn = resolveBuiltIn(context, text, classLoader)
        trace?.log(
            "规则没给出结果，内置网盘表" + if (builtIn == null) {
                "也没认出这段文本"
            } else {
                "认出 " + builtIn.packageName
            },
        )
        return builtIn
    }

    /**
     * 气泡标题。系统自己那套文案是 `在淘宝中打开`，这里跟着来；
     * 英文系统上用 `Open in X`，别在中文串里混着英文 App 名。
     */
    private fun openTitle(label: String): String =
        if (Locale.getDefault().language.startsWith("zh")) "在${label}中打开" else "Open in $label"

    /**
     * 把目标 App 的图标落成一个 aicr 自己 FileProvider 认得的 `content://` URI。
     *
     * 系统的 `GetCopyDirectDataHandler` 只会用它自己包里的 drawable 生成图标 URI
     * （`g(Context, int)`），换句话说自定义目标本来没有图标可用、只能随便借一个。
     * 这里反过来做：我们就在 aicr 进程里，往它 external cache 的同一个目录写一张 PNG，
     * 再用它自己的 AUTHORITY 生成 URI——路径和文件格式都与系统那条路完全一致。
     *
     * 任何一步失败就返回 null（气泡退回系统给的图标），不是错误。
     *
     * [classLoader] 必须传 aicr 自己的类加载器：`Class.forName` 只带类名时用的是
     * **调用方**（也就是 HyperCopy 模块）的加载器，那个加载器里根本没有 aicr 的类，
     * 于是这条兜底路径永远返回 null——这正是不接管时「图标凭空消失」的真正原因。
     */
    private fun writeIcon(context: Context, packageName: String, classLoader: ClassLoader? = null): String? = runCatching {
        val clazz = if (classLoader != null) {
            Class.forName(HCE_PROVIDER_CLASS, true, classLoader)
        } else {
            Class.forName(HCE_PROVIDER_CLASS)
        }
        val authority = clazz
            .getField("AUTHORITY")
            .get(null) as? String ?: return@runCatching null
        val dir = File(context.externalCacheDir, ICON_DIR).apply { mkdirs() }
        val file = File(dir, "$packageName.png")
        val bitmap = drawableToBitmap(context.packageManager.getApplicationIcon(packageName))
            .let { if (it.width > ICON_SIZE_PX) Bitmap.createScaledBitmap(it, ICON_SIZE_PX, ICON_SIZE_PX, true) else it }
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        FileProvider.getUriForFile(context, authority, file).toString()
    }.onFailure { HyperLog.d(HyperLog.TAG, "copy direct icon failed: $packageName", it) }.getOrNull()

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        if (drawable is BitmapDrawable) {
            drawable.bitmap?.let { return it }
        }
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: ICON_SIZE_PX
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: ICON_SIZE_PX
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap
    }

    private const val ICON_DIR = "action_copy_direct_icon"
    private const val HCE_PROVIDER_CLASS = "com.xiaomi.aicr.hce_framework.fileprovider.HceFileProvider"
}
