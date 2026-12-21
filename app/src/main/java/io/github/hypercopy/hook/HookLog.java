package io.github.hypercopy.hook;

import android.content.SharedPreferences;
import android.util.Log;

import io.github.hypercopy.Config;
import io.github.libxposed.api.XposedInterface;

final class HookLog {
    private static volatile int logLevel = Config.DEFAULT_LOG_LEVEL;
    private static volatile SharedPreferences remotePreferences = null;
    private static final SharedPreferences.OnSharedPreferenceChangeListener LOG_LEVEL_LISTENER = (preferences, key) -> {
        if (key == null || Config.KEY_LOG_LEVEL.equals(key)) updateLogLevel(preferences);
    };

    private HookLog() {
    }

    static void init(XposedInterface xposed) {
        if (remotePreferences != null) return;
        try {
            SharedPreferences preferences = xposed.getRemotePreferences(Config.PREFS_NAME);
            updateLogLevel(preferences);
            preferences.registerOnSharedPreferenceChangeListener(LOG_LEVEL_LISTENER);
            remotePreferences = preferences;
        } catch (Throwable throwable) {
            // 这里以前是全静默：读不到 prefs 就退回默认级别，日志一档都出不来，
            // 于是「hook 到底进没进这个进程」变成永远查不出来的问题。
            // 现在至少把这件事本身写进框架日志——它不依赖 prefs。
            try {
                xposed.log(Log.WARN, "HyperCopy", "hook log prefs unavailable: " + throwable);
            } catch (Throwable ignored) {
            }
        }
    }

    static void d(XposedInterface xposed, String tag, String message) {
        log(xposed, Log.DEBUG, tag, message, null);
    }

    /**
     * INFO 级别：默认日志级别就包含，不需要用户先去设置里开调试。
     *
     * 「装进 system_server 里、出了问题没有任何界面可看」的链路必须用这一档——
     * 用 [d] 的话，日志级别还是默认值时一行都不出来，现场等于全黑。
     */
    static void i(XposedInterface xposed, String tag, String message) {
        log(xposed, Log.INFO, tag, message, null);
    }

    static void w(XposedInterface xposed, String tag, String message, Throwable throwable) {
        log(xposed, Log.WARN, tag, message, throwable);
    }

    static void e(XposedInterface xposed, String tag, String message, Throwable throwable) {
        log(xposed, Log.ERROR, tag, message, throwable);
    }

    private static void log(XposedInterface xposed, int priority, String tag, String message, Throwable throwable) {
        init(xposed);
        if (logLevel < requiredLogLevel(priority)) return;
        if (throwable == null) {
            Log.println(priority, tag, message);
            xposed.log(priority, tag, message);
        } else {
            Log.println(priority, tag, message + '\n' + Log.getStackTraceString(throwable));
            xposed.log(priority, tag, message, throwable);
        }
    }

    private static int requiredLogLevel(int priority) {
        return priority <= Log.DEBUG ? Config.LOG_LEVEL_DEBUG : Config.LOG_LEVEL_BASIC;
    }

    private static void updateLogLevel(SharedPreferences preferences) {
        logLevel = preferences.getInt(Config.KEY_LOG_LEVEL, Config.DEFAULT_LOG_LEVEL);
    }
}
