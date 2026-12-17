package io.github.hypercopy.hook;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import io.github.hypercopy.Config;
import io.github.hypercopy.ui.glass.GlassMenu;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;

/**
 * 应用内点链接时拦一下，换成玻璃菜单让你选打开方式。
 *
 * 这条链路和剪贴板那条完全无关：剪贴板 hook 装在 system_server 里，看的是「谁往剪贴板写了字」；
 * 这里装在各个来源应用自己的进程里，看的是「这个应用要往外跳一个链接」。
 * 所以要生效，用户必须在 LSPosed 里把想拦的应用也勾进作用域——不勾就没有进程，也不会有 hook。
 *
 * 拦截点只有 Activity 的四个方法：startActivity / startActivityForResult 各两个重载。
 * 没去碰 ContextImpl：从 Activity 走的跳转最终都会落到这里，而没经过 Activity 的跳转
 * （后台 service、通知）本来就不是「用户点了一下」的语义，不该弹菜单。
 *
 * 放行判断是整件事的关键——误拦一次，用户就再也不敢开了：
 *  - 非主线程：程序化跳转
 *  - 最近 {@link #TAP_WINDOW_MILLIS} 内没有触摸事件：同理，不是手点的
 *  - 不是 http/https：拨打、分享、应用内 scheme 一律不管
 *  - 是重放（我们自己在菜单选完后发起的跳转）
 *  - 是模块自己
 *  - 规则表里这条 URL 一个目标都算不出来
 */
final class TapMenuHook {

    private static final String TAG = "HyperCopy";
    private static final String MODULE_PACKAGE = "io.github.hypercopy";

    /** 手点下去 4 秒内发起的跳转才算「用户点的」。太短会漏（有些 app 先异步解析再跳），太长会误伤。 */
    private static final long TAP_WINDOW_MILLIS = 4000L;
    /** 远程配置的兜底重读间隔；正常情况靠 SharedPreferences 的变更回调实时生效。 */
    private static final long RELOAD_INTERVAL_MILLIS = 5000L;
    private static final int MAX_CANDIDATES = 6;

    private static volatile boolean installed = false;
    private static volatile boolean hooked = false;
    private static volatile String process = "";
    private static volatile long lastTouchAt = 0L;

    private static volatile SharedPreferences prefs = null;
    private static volatile boolean enabled = false;
    private static volatile JSONArray rules = new JSONArray();
    private static volatile long lastReloadAt = 0L;
    private static final Map<String, Pattern> PATTERN_CACHE = new ConcurrentHashMap<>();

    private static final ThreadLocal<Boolean> REPLAYING = new ThreadLocal<>();

    private TapMenuHook() {
    }

    /**
     * 在来源应用进程里装点击拦截。
     *
     * 但默认不装：开关关着的时候，这个进程只挂一个配置监听就收工。作用域里预置了十来个
     * 常用应用，每个都无条件挂 5 个 hook 的话，等于给所有应用白加一份启动开销；而绝大多数
     * 用户可能根本不开这个功能。开关一变（设置页写 remote prefs），监听见了就地补装，
     * 不用等应用重启。
     */
    static void install(XposedModule module, ClassLoader classLoader, String processName) {
        if (installed) return;
        if (appSelf(processName)) return;
        installed = true;
        process = processName;
        try {
            openPrefs(module);
            if (enabled) {
                ensureHooked(module);
            } else {
                HookLog.d(module, TAG, "tap menu off in " + processName + ", hooks deferred");
            }
        } catch (Throwable throwable) {
            HookLog.w(module, TAG, "install tap menu hooks failed", throwable);
        }
    }

    private static synchronized void ensureHooked(XposedModule module) {
        if (hooked) return;
        hooked = true;
        int count = 0;
        count += hookMethod(module, "startActivityForResult", Intent.class, int.class);
        count += hookMethod(module, "startActivityForResult", Intent.class, int.class, android.os.Bundle.class);
        count += hookMethod(module, "startActivity", Intent.class);
        count += hookMethod(module, "startActivity", Intent.class, android.os.Bundle.class);
        hookTouch(module);
        HookLog.d(module, TAG, "tap menu hooks installed in " + process + ": " + count);
    }

    /** 打开 remote prefs 并挂上变更监听：开关和规则表都存在这里，跨进程实时到达。 */
    private static SharedPreferences openPrefs(XposedModule module) {
        SharedPreferences opened = prefs;
        if (opened != null) return opened;
        opened = module.getRemotePreferences(Config.PREFS_NAME);
        apply(opened);
        opened.registerOnSharedPreferenceChangeListener((preferences, key) -> {
            if (key == null || Config.KEY_TAP_MENU.equals(key) || Config.KEY_TAP_RULES.equals(key)) {
                apply(preferences);
                if (enabled) ensureHooked(module);
            }
        });
        prefs = opened;
        return opened;
    }

    private static boolean appSelf(String processName) {
        return MODULE_PACKAGE.equals(processName)
            || (processName != null && processName.startsWith(MODULE_PACKAGE + ":"));
    }

    private static int hookMethod(XposedModule module, String name, Class<?>... params) {
        try {
            Method method = Activity.class.getDeclaredMethod(name, params);
            module.hook(method)
                .setId("hypercopy_tap_" + name + "_" + params.length)
                .intercept(chain -> handle(module, chain));
            return 1;
        } catch (Throwable throwable) {
            HookLog.w(module, TAG, "hook Activity." + name + "/" + params.length + " failed", throwable);
            return 0;
        }
    }

    private static void hookTouch(XposedModule module) {
        try {
            Method method = Activity.class.getDeclaredMethod("dispatchTouchEvent", MotionEvent.class);
            module.hook(method).setId("hypercopy_tap_touch").intercept(chain -> {
                lastTouchAt = SystemClock.uptimeMillis();
                return chain.proceed();
            });
        } catch (Throwable throwable) {
            HookLog.w(module, TAG, "hook dispatchTouchEvent failed", throwable);
        }
    }

    private static Object handle(XposedModule module, XposedInterface.Chain chain) throws Throwable {
        Object thisObject = chain.getThisObject();
        if (!(thisObject instanceof Activity)) return chain.proceed();
        Activity activity = (Activity) thisObject;
        Object[] args = chain.getArgs().toArray();
        Intent intent = findIntent(args);
        if (intent == null) return chain.proceed();
        if (!shouldIntercept(module, activity, intent)) return chain.proceed();
        // 只有主线程才可能弹窗；别的线程发起的跳转本来就是程序化的，早点放行省一次规则匹配
        String url = intent.getDataString();
        List<Candidate> candidates = resolve(module, url);
        if (candidates.isEmpty()) return chain.proceed();
        int requestCode = findRequestCode(args);
        boolean forResult = requestCode >= 0;
        boolean shown = showMenu(activity, url, candidates, index -> {
            if (index < candidates.size()) {
                launch(activity, candidates.get(index), intent, requestCode, forResult);
            } else if (index == candidates.size()) {
                replay(activity, intent, requestCode, forResult);
            } else {
                copy(activity, url);
            }
        });
        if (!shown) replay(activity, intent, requestCode, forResult);
        // 命中后原方法不再执行：跳转交给用户在菜单里选
        return null;
    }

    private static boolean shouldIntercept(XposedModule module, Activity activity, Intent intent) {
        if (Looper.myLooper() != Looper.getMainLooper()) return false;
        if (REPLAYING.get() != null) return false;
        if (SystemClock.uptimeMillis() - lastTouchAt > TAP_WINDOW_MILLIS) return false;
        if (intent.getData() == null) return false;
        String scheme = intent.getData().getScheme();
        if (scheme == null) return false;
        String lower = scheme.toLowerCase(java.util.Locale.ROOT);
        if (!"http".equals(lower) && !"https".equals(lower)) return false;
        if (intent.getComponent() != null) return false;
        refreshConfig(module);
        if (!enabled) return false;
        if (activity.isFinishing()) return false;
        return true;
    }

    private static boolean showMenu(Activity activity, String url, List<Candidate> candidates, GlassMenu.Picker picker) {
        List<String> titles = new ArrayList<>();
        List<String> subtitles = new ArrayList<>();
        List<String> packages = new ArrayList<>();
        for (Candidate candidate : candidates) {
            titles.add(candidate.label);
            subtitles.add("");
            packages.add(candidate.packageName);
        }
        titles.add(tr("原样打开", "Open as is"));
        subtitles.add(tr("交给系统默认", "Let the system decide"));
        packages.add(null);
        titles.add(tr("复制链接", "Copy link"));
        subtitles.add("");
        packages.add(null);
        String host = "";
        try {
            host = Uri.parse(url).getHost();
        } catch (Throwable ignored) {
        }
        if (host == null) host = "";
        try {
            return GlassMenu.show(activity, host, titles, subtitles, packages, picker);
        } catch (Throwable throwable) {
            return false;
        }
    }

    private static void launch(Activity activity, Candidate candidate, Intent original, int requestCode, boolean forResult) {
        Intent next = new Intent(Intent.ACTION_VIEW, original.getData());
        if (candidate.component != null && !candidate.component.isEmpty()) {
            ComponentName component = ComponentName.unflattenFromString(candidate.component);
            if (component != null) {
                next.setComponent(component);
            } else {
                next.setPackage(candidate.packageName);
            }
        } else {
            next.setPackage(candidate.packageName);
        }
        next.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        // 不搬 origin 的 extras：里面可能塞着宿主自己的 Parcelable，跨应用塞回去容易炸
        replay(activity, next, requestCode, forResult);
    }

    private static void replay(Activity activity, Intent intent, int requestCode, boolean forResult) {
        REPLAYING.set(Boolean.TRUE);
        try {
            if (forResult) {
                activity.startActivityForResult(intent, requestCode);
            } else {
                activity.startActivity(intent);
            }
        } catch (Throwable throwable) {
            // 跳不出去就把这条链接放到剪贴板，总比什么都不发生强
            copy(activity, String.valueOf(intent.getData()));
        } finally {
            REPLAYING.remove();
        }
    }

    private static void copy(Activity activity, String url) {
        try {
            ClipboardManager manager = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
            if (manager == null) return;
            // label 打上自己人的前缀：写下去会经过 system_server 里的剪贴板 hook，
            // 那边认出自家写入就跳过，否则会立刻再弹一次「发现链接」的岛，正好打架
            ClipData clip = ClipData.newPlainText(Config.CLIP_LABEL_SELF_PREFIX + "tap_menu", url);
            manager.setPrimaryClip(clip);
            android.widget.Toast.makeText(activity, tr("链接已复制", "Link copied"), android.widget.Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {
        }
    }

    /** 菜单文案：hook 里拿不到模块的资源表（宿主进程解析到的 R 是宿主自己的），只能自己带一份。 */
    private static String tr(String zh, String en) {
        String language = java.util.Locale.getDefault().getLanguage();
        return "zh".equals(language) ? zh : en;
    }

    private static Intent findIntent(Object[] args) {
        for (Object arg : args) {
            if (arg instanceof Intent) return (Intent) arg;
        }
        return null;
    }

    private static int findRequestCode(Object[] args) {
        for (Object arg : args) {
            if (arg instanceof Integer) return (Integer) arg;
        }
        return -1;
    }

    private static void refreshConfig(XposedModule module) {
        long now = SystemClock.uptimeMillis();
        if (prefs != null && now - lastReloadAt < RELOAD_INTERVAL_MILLIS) return;
        try {
            apply(openPrefs(module));
        } catch (Throwable throwable) {
            HookLog.w(module, TAG, "read tap menu config failed", throwable);
        }
    }

    private static void apply(SharedPreferences preferences) {
        lastReloadAt = SystemClock.uptimeMillis();
        try {
            enabled = preferences.getBoolean(Config.KEY_TAP_MENU, false);
            String json = preferences.getString(Config.KEY_TAP_RULES, null);
            JSONArray parsed = new JSONArray();
            if (json != null && !json.isEmpty()) {
                JSONObject root = new JSONObject(json);
                parsed = root.optJSONArray("rules");
                if (parsed == null) parsed = new JSONArray();
            }
            rules = parsed;
        } catch (Throwable ignored) {
            enabled = false;
            rules = new JSONArray();
        }
    }

    /** 按规则表算候选：一条 URL 命中的规则里的目标应用，顺序去重、去空、限量。 */
    private static List<Candidate> resolve(XposedModule module, String url) {
        Map<String, Candidate> out = new LinkedHashMap<>();
        JSONArray table = rules;
        for (int i = 0; i < table.length() && out.size() < MAX_CANDIDATES; i++) {
            JSONObject rule = table.optJSONObject(i);
            if (rule == null) continue;
            if (!matches(rule.optJSONArray("rx"), url)) continue;
            JSONArray apps = rule.optJSONArray("apps");
            if (apps == null) continue;
            for (int j = 0; j < apps.length() && out.size() < MAX_CANDIDATES; j++) {
                JSONObject app = apps.optJSONObject(j);
                if (app == null) continue;
                String pkg = app.optString("p");
                if (pkg.isEmpty() || out.containsKey(pkg)) continue;
                out.put(pkg, new Candidate(pkg, app.optString("n", pkg), app.optString("c")));
            }
        }
        return new ArrayList<>(out.values());
    }

    private static boolean matches(JSONArray patterns, String url) {
        if (patterns == null) return false;
        for (int i = 0; i < patterns.length(); i++) {
            String raw = patterns.optString(i);
            if (raw == null || raw.isEmpty()) continue;
            try {
                Pattern compiled = PATTERN_CACHE.get(raw);
                if (compiled == null) {
                    compiled = Pattern.compile(raw);
                    PATTERN_CACHE.put(raw, compiled);
                }
                if (compiled.matcher(url).find()) return true;
            } catch (Throwable ignored) {
                // 规则里写坏的正则不该让整张表失效
            }
        }
        return false;
    }

    private static final class Candidate {
        final String packageName;
        final String label;
        final String component;

        Candidate(String packageName, String label, String component) {
            this.packageName = packageName;
            this.label = label == null || label.isEmpty() ? packageName : label;
            this.component = component == null ? "" : component;
        }
    }
}