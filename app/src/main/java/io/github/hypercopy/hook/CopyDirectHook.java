package io.github.hypercopy.hook;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;

import android.util.Log;

import org.json.JSONObject;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Enumeration;

import io.github.hypercopy.Config;
import io.github.libxposed.api.XposedModule;

/**
 * 接管小米「复制直达」的结果：把系统选的那个 App 换成 HyperCopy 规则命中的 App。
 *
 * 系统侧的契约只有四个方法（反编译 `com.xiaomi.aicr` 4.14.0 得到，混淆名 `pm4`）：
 * <ul>
 *   <li>{@code Bundle b(Context, Bundle)}：入口，入参 Bundle 里 {@code in} 是一段 JSON
 *       （{@code {tag:int, recognitionText:String}}），返回 {@code {target_code, target_out}}；</li>
 *   <li>{@code Bundle f(String title, String desc, String iconUri, Intent)}：包一个成功结果；</li>
 *   <li>{@code String g(Context, int)}：把自家资源 id 转成 FileProvider URI；</li>
 *   <li>{@code Bundle a(...)}：失败结果。</li>
 * </ul>
 *
 * 所以接管不需要碰 {@code wu8} 里那堆图标常量，也不用改任何分支——等 {@code b()} 跑完、
 * 系统已经算好一个可用结果（{@code target_code == 0}）之后，用同一个 {@code f()} 造一份新的返回即可。
 * 系统自己认不出这段文本时（{@code target_code != 0}）我们也不掺和：那时候没有气泡可换。
 *
 * 版本容错：类名和 {@code wu8} 一样是 R8 混淆出来的，换一版就可能变，所以先试已知名，
 * 再按「静态常量 TAG == GetCopyDirectDataHandler」扫一遍 dex，全程限时；扫不到就如实记一句
 * 「未接管」，不留任何半截 hook。
 */
public final class CopyDirectHook {

    private static final String LOG_TAG = "HyperCopy";
    private static final String TARGET_PACKAGE = "com.xiaomi.aicr";
    /** 处理器类里的静态常量，用来认类——比认混淆名稳。 */
    private static final String HANDLER_TAG = "GetCopyDirectDataHandler";
    /** 已知的混淆名（4.14.0 实测）。换版本时会失效，失效就走 dex 扫描。 */
    private static final String[] KNOWN_NAMES = {"pm4"};
    /** 只扫名字短的类：R8 混淆出来的名字都很短，长名的一定不是它，省掉几千次反射。 */
    private static final int MAX_SCAN_NAME_LENGTH = 6;
    private static final long SCAN_BUDGET_MILLIS = 3000L;
    /** 规则快照缓存：一次复制读一次 prefs 是跨进程 binder，连着复制会很吃亏。 */
    private static final long SNAPSHOT_CACHE_MILLIS = 3000L;

    private static volatile boolean installed;
    private static volatile boolean notedEntry;
    private static volatile String cachedSnapshot;
    private static volatile long cachedSnapshotAt;

    private CopyDirectHook() {}

    public static synchronized boolean install(XposedModule module, ClassLoader classLoader) {
        if (installed) return true;
        note(module, "install: 开始找 " + HANDLER_TAG);
        try {
            Class<?> handlerClass = findHandlerClass(classLoader);
            if (handlerClass == null) {
                writeStateUnlessOk(module, "未找到 " + HANDLER_TAG + "（可能版本不匹配）");
                note(module, "install: 没找到 " + HANDLER_TAG);
                HookLog.w(module, LOG_TAG, "copy direct handler not found", null);
                return false;
            }
            Method entry = handlerClass.getDeclaredMethod("b", Context.class, Bundle.class);
            Method pack = handlerClass.getDeclaredMethod("f", String.class, String.class, String.class, Intent.class);
            // g(Context, int)：把自家 drawable 资源 id 换成 FileProvider URI。
            // 气泡认的是自家资源，图标必须走这条路，不能自己拼 content://。
            Method icon = handlerClass.getDeclaredMethod("g", Context.class, int.class);
            entry.setAccessible(true);
            pack.setAccessible(true);
            icon.setAccessible(true);
            module.hook(entry).setId("hypercopy_copy_direct_entry").intercept(chain -> {
                Object original = chain.proceed();
                try {
                    return rewrite(module, chain.getArgs().toArray(), original, pack, icon, classLoader);
                } catch (Throwable throwable) {
                    // 任何一步出问题都原样放行：少接管一次，也好过复制后什么都不弹
                    HookLog.w(module, LOG_TAG, "copy direct rewrite failed", throwable);
                    return original;
                }
            });
            installed = true;
            writeState(module, "ok:" + handlerClass.getName());
            note(module, "install: 已挂上 " + handlerClass.getName());
            return true;
        } catch (Throwable throwable) {
            writeStateUnlessOk(module, "hook 失败: " + throwable);
            note(module, "install: 失败 " + throwable);
            HookLog.w(module, LOG_TAG, "copy direct hook failed", throwable);
            return false;
        }
    }

    /**
     * 一句话同时进三处：探针文件、logcat、LSPosed 日志。
     *
     * LSPosed 日志这一路是唯一「用户不用 root、不用开调试、也不依赖 prefs」的取证通道：
     * 框架会把模块在任何一个被注入进程里打的日志原样收集，导出就能看。
     */
    private static void note(XposedModule module, String text) {
        CopyDirectProbe.mark(text);
        HookLog.i(module, LOG_TAG, "copy direct: " + text);
    }

    /** 模块有没有挂上——`onPackageLoaded` 和 `onPackageReady` 会各问一次。 */
    static boolean isInstalled() {
        return installed;
    }

    /**
     * 这个包名/进程名是不是我们要接管的那一个。
     *
     * LSPosed 给的是包名，但进程名可能带 `:子进程` 后缀；两种都当成同一个目标，
     * 否则一个冒号就能让整个接管静默失效——而且完全没有报错可看。
     */
    static boolean isTargetProcess(String name) {
        if (name == null) return false;
        return name.equals(TARGET_PACKAGE) || name.startsWith(TARGET_PACKAGE + ":");
    }

    /**
     * 模块刚进 aicr 进程时先留一笔「我进来了」。
     *
     * 以前只能靠 logcat 或探针文件判断有没有进这个进程，两者都可能被刷掉；
     * 现在写进 App 自己的 prefs，诊断页直接读得到，不用 root、不用命令行。
     * 已经挂上过（`ok:`）就不覆盖，免得另一个子进程把成功结论盖成「等挂载」。
     */
    static void noteProcess(XposedModule module, String processName) {
        if (installed) return;
        writeStateUnlessOk(module, "已进入进程 " + processName + "，等 hook 挂载");
    }

    private static Object rewrite(XposedModule module, Object[] args, Object original, Method pack,
        Method iconOf, ClassLoader classLoader) throws Exception {
        if (!(original instanceof Bundle)) return original;
        // hook 装上了不代表该动手：用户可能选的是超级岛/普通通知
        boolean requested = rewriteRequested(module);
        Bundle result = (Bundle) original;
        int targetCode = result.getInt("target_code", -1);
        // 每次进来先自报一句。这一行是「系统到底走不走这条路」唯一不依赖 prefs 的证据：
        // 有它、后面断在某一步，就是逻辑问题；压根没有它，说明气泡根本不从这个方法出。
        note(module, "b(): 进入 进程=" + processName() + "，target_code="
            + targetCode + "，复制直达模式=" + requested);
        if (!requested) return original;
        // 系统真的调到我们头上了吗？这是「装上但没生效」和「压根没装上」之间唯一的分界点，
        // 每个进程只记一次，免得每次复制都刷一行。probe 文件可能被清掉，所以这条结论
        // 同时写进 prefs，诊断页直接读得到——不然就只能猜。
        // 先写成功再落「记过」的标记：commit 失败时下次复制还要再试一次，
        // 否则诊断页会永远停在一句「系统没调用过」——那是假的
        if (!notedEntry && noteCalled(module, targetCode, requested)) {
            notedEntry = true;
        }
        Context context = null;
        Bundle input = null;
        for (Object arg : args) {
            if (arg instanceof Context) context = (Context) arg;
            else if (arg instanceof Bundle) input = (Bundle) arg;
        }
        if (context == null || input == null) {
            note(module, "b(): 入参里没有 Context 或 Bundle");
            return original;
        }
        String text = recognitionText(input);
        if (text == null || text.trim().isEmpty()) {
            note(module, "b(): 入参里没有 recognitionText");
            return original;
        }
        String snapshot = snapshot(module);
        CopyDirectBridge.Decision decision = null;
        if (snapshot != null && !snapshot.isEmpty()) {
            decision = CopyDirectBridge.INSTANCE.resolve(context, text, snapshot, classLoader);
        }
        if (decision == null) {
            // 规则库没命中、或者快照压根没同步过来——这时候如果直接放行，气泡就退回
            // 系统的「获取小米浏览器应用」。HyperEnhance 在这台机器上稳，是因为它只认域名。
            decision = CopyDirectBridge.INSTANCE.resolveBuiltIn(context, text, classLoader);
            note(module, "b(): 规则没给出结果，内置网盘表"
                + (decision == null ? "也没认出这段文本" : "认出 " + decision.getPackageName()));
        }
        if (decision == null) {
            note(module, "b(): 规则没命中，放行系统结果");
            return original;
        }
        // target_code != 0 表示系统自己没认出这段文本（它的内置清单里没有这个 App）。
        //
        // 以前这里直接放行，理由是「没有气泡可换」。但在 HyperOS 上不成立：系统认不出时
        // 旁边仍然会冒一个「打开链接」的通用气泡——用户看到的就是一个不肯听话的按钮。
        // f() 本来就是造成功结果的方法，系统自己能接受它给的 Bundle（成功路径也走它），
        // 所以这里不再区分：有气泡就换、没气泡就补一个。规则没命中时才真的放手。
        String iconUri = iconUri(module, context, decision, iconOf);
        if (iconUri == null) {
            // 图标是 copyDirectData 里的必填项：给 null 的话整段 JSON 解不开，系统会退回
            // 自己那份「获取小米浏览器应用」，界面上看起来就跟没接管一样。
            note(module, "b(): 图标 URI 为空，这次不接管（宁可不动，也别把整条数据弄坏）");
            return original;
        }
        Object built = pack.invoke(null, decision.getTitle(), decision.getDetail(),
            iconUri, decision.getIntent());
        if (built instanceof Bundle && ((Bundle) built).getInt("target_code", -1) == 0) {
            note(module, "b(): " + (targetCode == 0 ? "改写为 " : "系统原本没结果，补一个 ")
                + decision.getPackageName()
                + "，图标=" + (decision.getIconUri() == null ? "无" : "有"));
            return built;
        }
        note(module, "b(): f() 没能造出成功结果，放行系统结果");
        return original;
    }

    /**
     * 图标 URI：优先用系统自己的 `g(Context, int)`。
     *
     * 它会把这个资源画进 aicr 自己的 FileProvider 目录并生成它认的 URI；我们自己拼的
     * `content://`（`CopyDirectBridge.writeIcon`）在很多机器上子进程读不到，气泡就没图标。
     * 拿不到资源 id 时才退回自拼的那份。
     */
    private static String iconUri(XposedModule module, Context context,
        CopyDirectBridge.Decision decision, Method iconOf) {
        try {
            // 目标 App 不在系统内置清单里时，`app_icon_xxx` 这个名字在 aicr 包里根本不存在，
            // resId 会是 0；`pm4.g` 拿 0 只会给个空串。HyperEnhance 遇到同一情况的做法是
            // 借系统自己的通用网页图（`notification_icon_website`），照抄这一手。
            int resId = CopyDirectIcons.INSTANCE.resId(context,
                CopyDirectIcons.INSTANCE.usableResName(context, decision.getIconRes()));
            if (resId != 0) {
                Object uri = iconOf.invoke(null, context, resId);
                if (uri instanceof String && !((String) uri).isEmpty()) return (String) uri;
            }
        } catch (Throwable throwable) {
            HookLog.w(module, LOG_TAG, "copy direct icon uri failed", throwable);
        }
        return decision.getIconUri();
    }

    private static String processName() {
        try {
            return android.app.Application.getProcessName();
        } catch (Throwable throwable) {
            return "?";
        }
    }

    /** 入口 Bundle 里 `in` 是一段 JSON，认不出就返回 null（不认识的结构不猜）。 */
    private static String recognitionText(Bundle input) {
        try {
            String raw = input.getString("in");
            if (raw == null || raw.isEmpty()) return null;
            JSONObject json = new JSONObject(raw);
            String text = json.optString("recognitionText", "");
            return text.isEmpty() ? null : text;
        } catch (Throwable throwable) {
            return null;
        }
    }

    static String snapshot(XposedModule module) {
        long now = System.currentTimeMillis();
        if (cachedSnapshot != null && now - cachedSnapshotAt < SNAPSHOT_CACHE_MILLIS) return cachedSnapshot;
        try {
            SharedPreferences prefs = module.getRemotePreferences(Config.PREFS_NAME);
            cachedSnapshot = prefs.getString(Config.KEY_RULES_SNAPSHOT, null);
            cachedSnapshotAt = now;
            return cachedSnapshot;
        } catch (Throwable throwable) {
            // 以前这里静默返回 null，「气泡不接管」和「prefs 根本读不到」看起来一模一样
            HookLog.w(module, LOG_TAG, "copy direct snapshot read failed", throwable);
            return null;
        }
    }

    /** 模式缓存：和规则快照同一个节奏，一次复制最多读一次 prefs（跨进程 binder）。 */
    private static final long MODE_CACHE_MILLIS = 3000L;
    /** null 表示还没读过；读过但读不到时存空串，避免每次复制都白读一遍。 */
    private static volatile String cachedMode;
    private static volatile long cachedModeAt;
    /** 上一次记过的模式：只在变化时打一行探针，别每次复制都刷一条。 */
    private static volatile String notedMode;

    /**
     * 现在该不该改写系统气泡——即用户选的是不是「小米复制直达」。
     *
     * hook 一旦装进 aicr 进程就是常驻的，跟 App 侧选的模式无关。所以选中超级岛的时候，
     * 系统气泡照样会被改成规则目标，用户就同时看到两套东西：系统气泡说「在 A 中打开」、
     * 我们自己的岛说「在 B 中打开」，而且两边给的还不是同一个 App。
     * 这里每次问一次 App 写下来的模式（缓存 3 秒，和规则快照同节奏），
     * 不是复制直达就一个字都不改，把系统原样还回去。
     *
     * 读不到时按「照做」处理。以前这里当「不是复制直达」处理，结果只要 prefs 一次读失败
     * （aicr 是多进程、冷启动早期、被系统清过 data），两处接管就全部静默放行，气泡一点都不变，
     * 而日志里只有一句「模式读到的是未读到」——这正是「hook 明明挂上了却没效果」的典型形态。
     * HyperEnhance 干脆不看这个开关；我们保留它只是为了尊重用户明确选的别的模式。
     */
    static boolean rewriteRequested(XposedModule module) {
        long now = System.currentTimeMillis();
        String mode = cachedMode;
        if (mode == null || now - cachedModeAt >= MODE_CACHE_MILLIS) {
            String read = null;
            try {
                read = module.getRemotePreferences(Config.PREFS_NAME)
                    .getString(Config.KEY_JUMP_NOTIFICATION_MODE, null);
            } catch (Throwable throwable) {
                // 读不到就当作没选复制直达，但要把读不到这件事本身记下来
                HookLog.w(module, LOG_TAG, "copy direct mode read failed", throwable);
            }
            mode = read == null ? "" : read;
            cachedMode = mode;
            cachedModeAt = now;
        }
        // 空串代表「读不到」或「从来没设置过」：这两种都不该被理解成用户选了别的模式。
        // 只有读到明确的其它模式（超级岛/普通通知/关闭）才让系统自己留着。
        boolean direct = mode.isEmpty() || Config.JUMP_NOTIFICATION_MODE_MIUI_DIRECT.equals(mode);
        if (!mode.equals(notedMode)) {
            notedMode = mode;
            note(module, "当前跳转模式读到的是「" + (mode.isEmpty() ? "未读到" : mode) + "」");
        }
        return direct;
    }

    /**
     * 系统第一次调进来时留一条「它确实走了这条路」，返回是否真的落盘。
     *
     * 和 [KEY_COPY_DIRECT_STATE] 分开存：状态那条是「hook 挂上没挂上」，这条是「挂上之后
     * 系统到底调不调」。两个问题混在一个字符串里，就会出现「状态写着 ok，气泡却一动不动」
     * 却查不出是哪种情况。
     *
     * 返回 false 时不置 `notedEntry`，下次复制还会再试一次——commit 失败如果被当成记过了，
     * 诊断页就会永远停在一句「系统没调用过」。
     */
    private static boolean noteCalled(XposedModule module, int targetCode, boolean requested) {
        try {
            return module.getRemotePreferences(Config.PREFS_NAME).edit()
                .putString(Config.KEY_COPY_DIRECT_CALL, "target_code=" + targetCode
                    + (requested ? "，当前模式是复制直达（会改写）" : "，当前模式不是复制直达（不改写）"))
                .commit();
        } catch (Throwable throwable) {
            // 写不进只是少了条线索，不影响接管——但要看得出是「没调用」还是「写不进」
            HookLog.w(module, LOG_TAG, "copy direct call mark failed", throwable);
            return false;
        }
    }

    private static void writeState(XposedModule module, String state) {
        try {
            module.getRemotePreferences(Config.PREFS_NAME).edit()
                .putString(Config.KEY_COPY_DIRECT_STATE, state)
                .commit();
        } catch (Throwable throwable) {
            // 写不进状态不影响接管本身，但静默吞掉会让诊断页永远显示「没接管」
            HookLog.w(module, LOG_TAG, "copy direct state write failed: " + state, throwable);
        }
    }

    /**
     * 已经挂上就不再用「没找到 / 失败」把它盖掉——多进程里后跑的那个不该推翻结论。
     *
     * 读失败和「还没写过」是两件事：前者不知道现状，这次就不写。否则多进程抢跑时，
     * 一次读失败就会把别人写好的 ok 覆盖成「没找到」，诊断页从此一直说没接管。
     */
    private static void writeStateUnlessOk(XposedModule module, String state) {
        String current;
        try {
            current = module.getRemotePreferences(Config.PREFS_NAME)
                .getString(Config.KEY_COPY_DIRECT_STATE, null);
        } catch (Throwable throwable) {
            HookLog.w(module, LOG_TAG, "copy direct state read failed: " + state, throwable);
            return;
        }
        if (current != null && current.startsWith("ok")) return;
        writeState(module, state);
    }

    /**
     * 找处理器类：先试已知混淆名，再按静态常量 TAG 扫 dex。
     *
     * 扫描只看短名类并限时 3 秒——扫描是为了将来某版改了混淆名还能自己找到，
     * 找不到也只是这一版不接管，不影响任何别的功能。
     */
    private static Class<?> findHandlerClass(ClassLoader classLoader) {
        for (String name : KNOWN_NAMES) {
            Class<?> candidate = candidate(classLoader, name);
            if (candidate != null) return candidate;
        }
        long deadline = System.currentTimeMillis() + SCAN_BUDGET_MILLIS;
        try {
            Field pathListField = Class.forName("dalvik.system.BaseDexClassLoader", false, classLoader)
                .getDeclaredField("pathList");
            pathListField.setAccessible(true);
            Object pathList = pathListField.get(classLoader);
            if (pathList == null) return null;
            Field elementsField = pathList.getClass().getDeclaredField("dexElements");
            elementsField.setAccessible(true);
            Object[] elements = (Object[]) elementsField.get(pathList);
            if (elements == null) return null;
            for (Object element : elements) {
                if (element == null || System.currentTimeMillis() > deadline) break;
                Object dexFile = readField(element, "dexFile");
                if (dexFile == null) continue;
                Enumeration<String> entries = dexEntries(dexFile);
                if (entries == null) continue;
                while (entries.hasMoreElements()) {
                    if (System.currentTimeMillis() > deadline) return null;
                    String name = entries.nextElement();
                    if (name == null || name.length() > MAX_SCAN_NAME_LENGTH) continue;
                    Class<?> candidate = candidate(classLoader, name);
                    if (candidate != null) return candidate;
                }
            }
        } catch (Throwable throwable) {
            Log.d(LOG_TAG, "copy direct dex scan unavailable", throwable);
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static Enumeration<String> dexEntries(Object dexFile) {
        try {
            Method entries = dexFile.getClass().getMethod("entries");
            Object value = entries.invoke(dexFile);
            return value instanceof Enumeration ? (Enumeration<String>) value : null;
        } catch (Throwable throwable) {
            return null;
        }
    }

    private static Object readField(Object target, String name) {
        try {
            Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target);
        } catch (Throwable throwable) {
            return null;
        }
    }

    /** 静态常量 TAG 对得上才算找到：只认名字的话，换个包就撞到不相干的类。 */
    private static Class<?> candidate(ClassLoader classLoader, String name) {
        try {
            Class<?> clazz = Class.forName(name, false, classLoader);
            Field tagField = clazz.getDeclaredField("TAG");
            tagField.setAccessible(true);
            Object value = tagField.get(null);
            if (!HANDLER_TAG.equals(value)) return null;
            clazz.getDeclaredMethod("b", Context.class, Bundle.class);
            clazz.getDeclaredMethod("f", String.class, String.class, String.class, Intent.class);
            return clazz;
        } catch (Throwable throwable) {
            return null;
        }
    }

}
