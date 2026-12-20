package io.github.hypercopy.hook;

import android.content.Context;
import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Enumeration;
import java.util.Map;

import io.github.libxposed.api.XposedModule;

/**
 * 真正决定「复制直达气泡里是哪个 App」的那一步。
 *
 * `GetCopyDirectDataHandler`（混淆名 `pm4`）只是上游结账：它吐出来的东西还要经过决策框架
 * 变成 Intention，最后由 cue 生成器 `z79` 把五个键写进气泡数据（`f5c`）：
 *
 * <pre>
 *   copy_text_jump_app_package     ← 点下去打开哪个包
 *   copy_text_jump_app_name        ← 气泡上的 App 名
 *   copy_text_jump_app_icon_res    ← 气泡图标
 *   copy_text_cue_title            ← 「在淘宝中打开」这句标题
 *   copy_text_cue_description      ← 副标题
 * </pre>
 *
 * 反编译实证（aicr 4.14.0，classes.dex）：
 * `z79.f(f5c, Continuation)` 读 `Intention.params["resolvedPackageName"]`，
 * 查 `m82.d()` 得到 App 名、`w40.a(pkg)` 得到图标，然后 `f5c.d(key, value)` 三次写进 cue。
 * 系统自己那套内置清单里没有的 App，`resolvedPackageName` 就退化成一个兜底包——
 * 用户看到的就是「获取小米浏览器应用」。
 *
 * 所以接管点放在这里而不是只放在 `pm4.b`：只要气泡最终是通过 cue 画的，改这五个键就一定生效，
 * 跟系统中间绕了几层、`pm4` 有没有被调用无关。真机上先按「改写 + 全量留痕」跑一轮，
 * 日志能同时回答「这条路走不走」和「改完有没有被用上」。
 */
public final class CopyDirectCue {

    private static final String LOG_TAG = "HyperCopy";
    /** 已知混淆名（4.14.0 实测）；换版本失效时按字段名扫 dex。 */
    private static final String[] KNOWN_NAMES = {"z79"};
    /** 认类的依据：这个静态字段只在复制文本 cue 生成器里有。 */
    private static final String PACKAGE_KEY_FIELD = "COPY_TEXT_JUMP_APP_PACKAGE_KEY";
    private static final String NAME_KEY_FIELD = "COPY_TEXT_JUMP_APP_NAME_KEY";
    private static final String ICON_KEY_FIELD = "COPY_TEXT_JUMP_APP_ICON_RES_KEY";
    private static final String TITLE_KEY_FIELD = "COPY_TEXT_CUE_TITLE_KEY";
    private static final String DESC_KEY_FIELD = "COPY_TEXT_CUE_DESCRIPTION_KEY";
    /** 只扫名字短的类：R8 混淆出来的名字都很短。 */
    private static final int MAX_SCAN_NAME_LENGTH = 6;
    private static final long SCAN_BUDGET_MILLIS = 3000L;

    private static volatile boolean installed;
    /** 装钩子时的 aicr 类加载器：算图标资源名要用它去问系统自己的 `w40`。 */
    private static volatile ClassLoader hookedLoader;
    private static volatile Object packageKey;
    private static volatile Object nameKey;
    private static volatile Object iconKey;
    private static volatile Object titleKey;
    private static volatile Object descriptionKey;
    /** `q82.COPY_TEXT_INTENT_URI_KEY`：recognitionText 取不到时用它兜底。 */
    private static volatile Object intentUriKey;

    private CopyDirectCue() {}

    static boolean isInstalled() {
        return installed;
    }

    public static synchronized boolean install(XposedModule module, ClassLoader classLoader) {
        if (installed) return true;
        hookedLoader = classLoader;
        try {
            Class<?> cueClass = findCueClass(classLoader);
            if (cueClass == null) {
                CopyDirectProbe.mark("cue: 没找到 cue 生成器");
                HookLog.i(module, LOG_TAG, "copy direct cue: 没找到 cue 生成器（可能版本不匹配）");
                return false;
            }
            packageKey = staticField(cueClass, PACKAGE_KEY_FIELD);
            nameKey = staticField(cueClass, NAME_KEY_FIELD);
            iconKey = staticField(cueClass, ICON_KEY_FIELD);
            titleKey = staticField(cueClass, TITLE_KEY_FIELD);
            descriptionKey = staticField(cueClass, DESC_KEY_FIELD);
            if (packageKey == null || titleKey == null) {
                HookLog.i(module, LOG_TAG, "copy direct cue: 键位取不到，放弃接管");
                return false;
            }
            intentUriKey = optionalKey(classLoader, "q82", "COPY_TEXT_INTENT_URI_KEY");
            Method entry = findEntry(cueClass);
            if (entry == null) {
                HookLog.i(module, LOG_TAG, "copy direct cue: 没找到入口方法 f");
                return false;
            }
            entry.setAccessible(true);
            module.hook(entry).setId("hypercopy_copy_direct_cue").intercept(chain -> {
                Object original = chain.proceed();
                try {
                    return rewrite(module, chain.getArgs().toArray(), original);
                } catch (Throwable throwable) {
                    HookLog.w(module, LOG_TAG, "copy direct cue rewrite failed", throwable);
                    return original;
                }
            });
            installed = true;
            CopyDirectProbe.mark("cue: 已挂上 " + cueClass.getName());
            HookLog.i(module, LOG_TAG, "copy direct cue hooked: " + cueClass.getName()
                + "." + entry.getName());
            return true;
        } catch (Throwable throwable) {
            CopyDirectProbe.mark("cue: 挂载失败 " + throwable);
            HookLog.w(module, LOG_TAG, "copy direct cue hook failed", throwable);
            return false;
        }
    }

    /**
     * 改 cue 里的目标 App。
     *
     * 三个前提缺一不可：用户选的是复制直达、文本能命中规则、命中的不是系统原来那个包。
     * 任何一条不满足都原样放行——气泡只活几秒，改错比不改更难看。
     */
    private static Object rewrite(XposedModule module, Object[] args, Object original) throws Exception {
        Object cue = args != null && args.length > 0 ? args[0] : null;
        if (cue == null) return original;
        String originalPackage = read(cue, packageKey);
        String trimmed = originalPackage == null ? "" : originalPackage.trim();
        // 每次进来自报一句：气泡的包名究竟是什么，这一行说了算
        Note.first(module, "cue: 气泡目标包=" + (trimmed.isEmpty() ? "（空）" : trimmed));
        if (trimmed.isEmpty()) return original;
        if (!CopyDirectHook.rewriteRequested(module)) return original;
        String text = recognitionText(cue);
        if (text == null || text.trim().isEmpty()) {
            // 决策框架不保证 params 里一定带 recognitionText；退一步用系统自己存的 intent URI 原文，
            // 那里面通常就是用户复制的那条链接
            text = intentUri(cue);
        }
        if (text == null || text.trim().isEmpty()) {
            Note.first(module, "cue: 取不到 recognitionText，放行");
            return original;
        }
        Context context = application();
        if (context == null) {
            Note.first(module, "cue: 拿不到 Context，放行");
            return original;
        }
        String snapshot = CopyDirectHook.snapshot(module);
        CopyDirectBridge.Decision decision = null;
        if (snapshot != null && !snapshot.isEmpty()) {
            decision = CopyDirectBridge.INSTANCE.resolve(context, text, snapshot, hookedLoader);
        }
        if (decision == null) {
            // 和 pm4 那条路一样：规则库不可用时不放弃，先问内置网盘表
            decision = CopyDirectBridge.INSTANCE.resolveBuiltIn(context, text, hookedLoader);
            Note.first(module, "cue: 规则没给出结果，内置网盘表"
                + (decision == null ? "也没认出" : "认出 " + decision.getPackageName()));
        }
        if (decision == null) {
            Note.first(module, "cue: 规则没命中，放行");
            return original;
        }
        if (decision.getPackageName().equals(trimmed)) {
            Note.first(module, "cue: 系统本来就是 " + trimmed + "，不用改");
            return original;
        }
        write(cue, packageKey, decision.getPackageName());
        // 气泡上的 App 名（「在夸克网盘中打开」里的「夸克网盘」）与标题分开两个键
        if (nameKey != null) write(cue, nameKey, decision.getLabel());
        if (titleKey != null) write(cue, titleKey, decision.getTitle());
        // 图标是 aicr 自己的 drawable 资源名（`app_icon_xxx` / `notification_icon_website`），
        // 不是 URI：系统按名字去自己包里取图，塞 URI 它取不到，整条 cue 可能被丢弃
        if (iconKey != null) {
            // 名字必须落地校验：`app_icon_com_quark_browser` 这种系统不认识的包里没有对应图，
            // 写进去等于没图标，气泡可能整块不画。取不到就换通用网页图。
            write(cue, iconKey,
                CopyDirectIcons.INSTANCE.usableResName(context, decision.getIconRes()));
        }
        CopyDirectBubble.remember(decision.getTitle(), decision.getLabel(), decision.getPackageName());
        CopyDirectProbe.mark("cue: " + trimmed + " -> " + decision.getPackageName());
        HookLog.i(module, LOG_TAG, "copy direct cue: " + trimmed + " -> "
            + decision.getPackageName() + "，标题=" + decision.getTitle());
        return original;
    }

    /**
     * 从 cue 的 Intention 里取原始文本。
     *
     * cue 本身不带文本，只有 `b()` 给出的 Intention，文本在 `params.recognitionText` 里。
     * 取不到就当没有——不猜。
     */
    private static String recognitionText(Object cue) {
        try {
            Object intention = cue.getClass().getMethod("b").invoke(cue);
            if (intention == null) return null;
            Object params = intention.getClass().getMethod("getParams").invoke(intention);
            if (!(params instanceof Map)) return null;
            Object element = ((Map<?, ?>) params).get("recognitionText");
            if (element == null) return null;
            Object content = element.getClass().getMethod("getContent").invoke(element);
            return content instanceof String ? (String) content : null;
        } catch (Throwable throwable) {
            return null;
        }
    }

    /** `f5c.a(t62)` 取值。 */
    private static String read(Object cue, Object key) {
        if (key == null) return null;
        try {
            for (Method method : cue.getClass().getDeclaredMethods()) {
                if (!method.getName().equals("a") || method.getParameterCount() != 1) continue;
                method.setAccessible(true);
                Object value = method.invoke(cue, key);
                return value == null ? null : value.toString();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** `f5c.d(t62, Object)` 写值。 */
    private static void write(Object cue, Object key, String value) {
        if (key == null || value == null) return;
        try {
            for (Method method : cue.getClass().getDeclaredMethods()) {
                if (!method.getName().equals("d") || method.getParameterCount() != 2) continue;
                method.setAccessible(true);
                method.invoke(cue, key, value);
                return;
            }
        } catch (Throwable throwable) {
            // 写不进就是这一项没改，别的照旧
        }
    }

    /** 可选的键：拿不到就不是错误，只是少一条兜底路径。 */
    private static Object optionalKey(ClassLoader classLoader, String className, String fieldName) {
        try {
            Class<?> clazz = Class.forName(className, false, classLoader);
            return staticField(clazz, fieldName);
        } catch (Throwable throwable) {
            return null;
        }
    }

    /** 系统自己存的那条 intent URI 原文；取不到返回 null。 */
    private static String intentUri(Object cue) {
        return read(cue, intentUriKey);
    }

    private static Object staticField(Class<?> clazz, String name) {
        try {
            Field field = clazz.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(null);
        } catch (Throwable throwable) {
            return null;
        }
    }

    /** 入口：名字是 `f`、两个参数、第二个是协程的 Continuation。 */
    private static Method findEntry(Class<?> clazz) {
        try {
            for (Method method : clazz.getDeclaredMethods()) {
                if (!method.getName().equals("f")) continue;
                if (method.getParameterCount() != 2) continue;
                String second = method.getParameterTypes()[1].getName();
                if (!second.contains("Continuation")) continue;
                return method;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Context application() {
        return HookAppContext.current();
    }

    /** 同一个进程只留一笔「当前是什么状态」，免得每次复制都刷一整段日志。 */
    private static final class Note {
        private static final java.util.Set<String> SEEN = java.util.concurrent.ConcurrentHashMap.newKeySet();

        private Note() {}

        static void first(XposedModule module, String message) {
            if (!SEEN.add(message)) return;
            CopyDirectProbe.mark(message);
            HookLog.i(module, LOG_TAG, "copy direct " + message);
        }
    }

    private static Class<?> findCueClass(ClassLoader classLoader) {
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
            Log.d(LOG_TAG, "copy direct cue dex scan unavailable", throwable);
        }
        return null;
    }

    private static Class<?> candidate(ClassLoader classLoader, String name) {
        try {
            Class<?> clazz = Class.forName(name, false, classLoader);
            clazz.getDeclaredField(PACKAGE_KEY_FIELD);
            if (findEntry(clazz) == null) return null;
            return clazz;
        } catch (Throwable throwable) {
            return null;
        }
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
}
