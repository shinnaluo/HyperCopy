package io.github.hypercopy.hook;

import android.app.Application;
import android.content.Context;

import java.lang.reflect.Method;

/**
 * 当前进程的 Application：反射那套只留这一份。
 *
 * 三个 hook（入口、cue、气泡）和探针都要拿 Context 去读 prefs / 写 externalCacheDir，
 * 之前是各自抄了一遍 `ActivityThread.currentApplication()`；四份同样的反射一旦有一份
 * 加了缓存、另一份没加，行为就会悄悄不一致。这里收成一个入口，进程内缓存一次。
 */
final class HookAppContext {

    private static volatile Application cached;

    private HookAppContext() {}

    /** 拿不到（进程刚起）返回 null，调用方按「这次不做」处理，不要抛。 */
    static Context current() {
        Application application = cached;
        if (application != null) return application;
        try {
            Class<?> threadClass = Class.forName("android.app.ActivityThread");
            Method current = threadClass.getDeclaredMethod("currentApplication");
            current.setAccessible(true);
            Object value = current.invoke(null);
            if (value instanceof Application) {
                cached = (Application) value;
                return cached;
            }
        } catch (Throwable ignored) {
            // 反射失败只意味着这次拿不到 Context，不该影响 hook 本身
        }
        return null;
    }
}
