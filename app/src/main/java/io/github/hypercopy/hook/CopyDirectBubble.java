package io.github.hypercopy.hook;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.util.Log;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import io.github.libxposed.api.XposedModule;

/**
 * 气泡画出来的那一下：把图标换成目标 App 真正的图标。
 *
 * 前两步（`pm4.b` 换结果、`z79.f` 换五个键）决定气泡「说什么、点开去哪」，
 * 图标却只能给一个 aicr 自己包里的 drawable 名字——系统内置清单之外的 App 一律落到
 * 「网页」图标。所以再挂一手 `BubbleView.a(CueData)`：气泡每次渲染完看一眼它的
 * 文案，如果正是我们刚改写的那条「在 X 中打开」，就把 ImageView 换成 X 的 App 图标。
 *
 * 「刚改写的那条」存在两处：本进程内存 + `externalCacheDir` 里一行文本。
 * 决策（`z79`）和气泡渲染（`:aibubble`）常常不在同一个进程，只留内存会读不到。
 */
public final class CopyDirectBubble {

    private static final String LOG_TAG = "HyperCopy";
    private static final String VIEW_CLASS = "com.xiaomi.ai.bubble.core.bubbleview.view.BubbleView";
    private static final String CUE_CLASS = "com.xiaomi.ai.bubble.core.model.CueData";
    private static final String TARGET_FILE = "hypercopy_cue_target.txt";

    private static volatile boolean installed;
    /** 文案/标题 -> 包名，本进程用。 */
    private static final Map<String, String> BY_TEXT = new ConcurrentHashMap<>();
    private static volatile String noted;

    private CopyDirectBubble() {}

    static boolean isInstalled() {
        return installed;
    }

    /** 记下这一步改写出来的文案与包名；气泡渲染时按文案反查。 */
    static void remember(String title, String label, String packageName) {
        if (packageName == null || packageName.isEmpty()) return;
        if (title != null && !title.isEmpty()) BY_TEXT.put(title, packageName);
        if (label != null && !label.isEmpty()) BY_TEXT.put(label, packageName);
        writeTarget(title, packageName);
    }

    /**
     * 跨进程那一份：决策进程写、气泡进程读。
     *
     * 只留最后一条——气泡只活几秒，历史记录没有意义；写失败也不影响别的功能。
     */
    private static void writeTarget(String title, String packageName) {
        try {
            Context context = application();
            if (context == null || context.getExternalCacheDir() == null) return;
            File file = new File(context.getExternalCacheDir(), TARGET_FILE);
            String text = (title == null ? "" : title) + "\n" + packageName + "\n";
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(file)) {
                out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        } catch (Throwable throwable) {
            Log.d(LOG_TAG, "copy direct bubble target write failed", throwable);
        }
    }

    private static String packageFor(String text) {
        if (text == null) return null;
        String direct = BY_TEXT.get(text);
        if (direct != null) return direct;
        for (Map.Entry<String, String> entry : BY_TEXT.entrySet()) {
            String key = entry.getKey();
            if (key != null && !key.isEmpty() && text.contains(key)) return entry.getValue();
        }
        // 另一进程写的：第一行是标题（可能为空），第二行是包名
        try {
            Context context = application();
            if (context == null || context.getExternalCacheDir() == null) return null;
            File file = new File(context.getExternalCacheDir(), TARGET_FILE);
            if (!file.isFile()) return null;
            byte[] buffer = new byte[(int) Math.min(file.length(), 4096)];
            try (java.io.FileInputStream in = new java.io.FileInputStream(file)) {
                int read = in.read(buffer);
                if (read <= 0) return null;
                buffer = java.util.Arrays.copyOf(buffer, read);
            }
            String content = new String(buffer, java.nio.charset.StandardCharsets.UTF_8);
            String[] lines = content.split("\n");
            if (lines.length < 2) return null;
            String title = lines[0];
            String packageName = lines[1].trim();
            if (packageName.isEmpty()) return null;
            if (!title.isEmpty() && (text.contains(title) || title.contains(text))) return packageName;
            // 文案对不上就不用：宁可留系统图标，也不要挂错 App 的图
            return null;
        } catch (Throwable throwable) {
            return null;
        }
    }

    public static synchronized boolean install(XposedModule module, ClassLoader classLoader) {
        if (installed) return true;
        try {
            Class<?> viewClass = Class.forName(VIEW_CLASS, false, classLoader);
            Class<?> cueClass = Class.forName(CUE_CLASS, false, classLoader);
            Method entry = viewClass.getDeclaredMethod("a", cueClass);
            entry.setAccessible(true);
            module.hook(entry).setId("hypercopy_copy_direct_bubble").intercept(chain -> {
                Object original = chain.proceed();
                try {
                    fixIcon(module, chain.getThisObject());
                } catch (Throwable throwable) {
                    HookLog.w(module, LOG_TAG, "copy direct bubble icon failed", throwable);
                }
                return original;
            });
            installed = true;
            HookLog.i(module, LOG_TAG, "copy direct bubble hooked: " + VIEW_CLASS);
            return true;
        } catch (Throwable throwable) {
            // 气泡类不在这个进程或者换了名字：图标回到系统给的那个，别的功能照旧
            HookLog.w(module, LOG_TAG, "copy direct bubble hook failed", throwable);
            return false;
        }
    }

    /** 气泡渲染完看一眼文案，是我们改的那条就把图标换成目标 App 的。 */
    private static void fixIcon(XposedModule module, Object view) {
        if (view == null) return;
        TextView textView = field(view, "b", TextView.class);
        ImageView imageView = field(view, "c", ImageView.class);
        if (textView == null || imageView == null) return;
        if (textView.getVisibility() != 0 || imageView.getVisibility() != 0) return;
        CharSequence text = textView.getText();
        if (text == null || text.length() == 0) return;
        String packageName = packageFor(text.toString());
        if (packageName == null) return;
        Context context = imageView.getContext();
        if (context == null) return;
        try {
            PackageManager packageManager = context.getPackageManager();
            Drawable icon = packageManager.getApplicationIcon(packageName);
            imageView.setImageDrawable(icon);
            if (!packageName.equals(noted)) {
                noted = packageName;
                HookLog.i(module, LOG_TAG, "copy direct bubble icon: " + packageName);
            }
        } catch (Throwable throwable) {
            // 包不在（比如刚卸载）：保留系统图标
            HookLog.d(module, LOG_TAG, "copy direct bubble icon unavailable: " + packageName);
        }
    }

    private static <T> T field(Object target, String name, Class<T> type) {
        try {
            Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            Object value = field.get(target);
            return type.isInstance(value) ? type.cast(value) : null;
        } catch (Throwable throwable) {
            return null;
        }
    }

    private static Context application() {
        try {
            Class<?> threadClass = Class.forName("android.app.ActivityThread");
            Method current = threadClass.getDeclaredMethod("currentApplication");
            current.setAccessible(true);
            Object application = current.invoke(null);
            return application instanceof Context ? (Context) application : null;
        } catch (Throwable throwable) {
            return null;
        }
    }
}
