package io.github.hypercopy.hook;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ClipboardManager;
import android.app.Activity;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;

import io.github.hypercopy.Config;
import io.github.libxposed.api.XposedModule;

public class HookEntry extends XposedModule {
    private static final String TAG = "HyperCopy";
    private static final String CLIPBOARD_SERVICE_CLASS = "com.android.server.clipboard.ClipboardService";
    private static final String RECEIVER_CLASS = "io.github.hypercopy.clipboard.handling.ClipboardTextReceiver";
    private static final long DUPLICATE_WINDOW_MILLIS = 1500L;
    private static final int INSTALL_RETRY_LIMIT = 20;
    private static final long INSTALL_RETRY_DELAY_MILLIS = 1000L;
    private static final int CLEAR_RECEIVER_RETRY_LIMIT = 30;
    private static final long CLEAR_RECEIVER_RETRY_DELAY_MILLIS = 1000L;

    private static String lastText = "";
    private static long lastSentAt = 0L;
    private boolean hooksInstalled = false;
    private boolean clearReceiverRegistered = false;
    /** 反射拿到的系统 Context 缓存下来，避免每次复制都遍历字段找 Context。 */
    private static volatile Context cachedContext;
    /** 触发索引：App 同步过来的启用规则触发正则，先在系统进程里粗筛。 */
    private final java.util.concurrent.CopyOnWriteArrayList<java.util.regex.Pattern> triggerPatterns =
        new java.util.concurrent.CopyOnWriteArrayList<>();
    /** 不带锚的触发正则合并成一条，一次扫描代替最多几十次 find()。 */
    private volatile java.util.regex.Pattern combinedTrigger;
    /** 少量带 ^ $ 锚的触发正则无法合并，单独保留。 */
    private volatile java.util.regex.Pattern[] anchoredTriggers = new java.util.regex.Pattern[0];
    private volatile boolean triggerMatchAll = true;
    private boolean triggerReceiverRegistered = false;
    /** 上一次装载的触发索引指纹：内容没变就不重新编译几十条正则。 */
    private volatile long triggerFingerprint = 0L;
    private volatile boolean triggerIndexLoaded = false;

    /** uid → 包名缓存，省掉每次复制都问一遍 PackageManager。 */
    private static final java.util.Map<Integer, String> UID_PACKAGE_CACHE =
        java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<Integer, String>(32, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(java.util.Map.Entry<Integer, String> eldest) {
                return size() > 64;
            }
        });

    @Override
    public void onModuleLoaded(@NonNull ModuleLoadedParam param) {
        HookLog.init(this);
        logDebug("module loaded: process=" + param.getProcessName()
            + ", systemServer=" + param.isSystemServer()
            + ", api=" + getApiVersion());
    }

    @Override
    public void onSystemServerStarting(@NonNull SystemServerStartingParam param) {
        installClipboardHooksWithRetry(param.getClassLoader(), "onSystemServerStarting", 0);
    }

    private void installClipboardHooksWithRetry(ClassLoader classLoader, String source, int attempt) {
        if (hooksInstalled) return;
        if (installClipboardHooks(classLoader, source + ", attempt=" + attempt)) return;
        if (attempt >= INSTALL_RETRY_LIMIT) return;
        new Handler(Looper.getMainLooper()).postDelayed(
            () -> installClipboardHooksWithRetry(classLoader, source, attempt + 1),
            INSTALL_RETRY_DELAY_MILLIS
        );
    }

    private boolean installClipboardHooks(ClassLoader classLoader, String source) {
        if (hooksInstalled) {
            logDebug("ClipboardService hooks already installed, source=" + source);
            return true;
        }
        logDebug("installing ClipboardService hooks, source=" + source);
        try {
            Class<?> clipboardServiceClass = Class.forName(CLIPBOARD_SERVICE_CLASS, false, classLoader);
            Set<Method> hookedMethods = new HashSet<>();
            int hookedCount = hookClipboardMethods(clipboardServiceClass, hookedMethods);
            for (Class<?> declaredClass : clipboardServiceClass.getDeclaredClasses()) {
                hookedCount += hookClipboardMethods(declaredClass, hookedMethods);
            }
            hooksInstalled = hookedCount > 0;
            if (hooksInstalled) registerClearReceiverWithRetry(0);
            logDebug("ClipboardService hooks installed: " + hookedCount);
            return hooksInstalled;
        } catch (ClassNotFoundException throwable) {
            logDebug("ClipboardService not ready, source=" + source + ", classLoader=" + classLoader);
            return false;
        } catch (Throwable throwable) {
            logError("Failed to hook ClipboardService", throwable);
            return false;
        }
    }

    private int hookClipboardMethods(Class<?> targetClass, Set<Method> hookedMethods) {
        int hookedCount = 0;
        for (Method method : targetClass.getDeclaredMethods()) {
            if (!isSetPrimaryClipMethod(method) || !hookedMethods.add(method)) continue;
            method.setAccessible(true);
            logDebug("hook ClipboardService method: " + method.toGenericString());
            hook(method).setId("hypercopy_clipboard_" + method.toGenericString()).intercept(chain -> {
                int callingUid = Binder.getCallingUid();
                Object[] args = chain.getArgs().toArray();
                Object result = chain.proceed();
                try {
                    ClipData clipData = findClipData(args);
                    Context context = resolveContext(chain.getThisObject());
                    sendTextIfNeeded(context, clipData, args, callingUid);
                } catch (Throwable throwable) {
                    logWarn("clipboard hook callback failed", throwable);
                }
                return result;
            });
            hookedCount++;
        }
        return hookedCount;
    }

    private static boolean isSetPrimaryClipMethod(Method method) {
        if (!method.getName().startsWith("setPrimaryClip")) return false;
        for (Class<?> parameterType : method.getParameterTypes()) {
            if (ClipData.class.isAssignableFrom(parameterType)) return true;
        }
        return false;
    }

    private static ClipData findClipData(Object[] args) {
        for (Object arg : args) {
            if (arg instanceof ClipData) return (ClipData) arg;
        }
        return null;
    }

    private static Context findContext(Object service) {
        return findContext(service, new HashSet<>(), 0);
    }

    /** 先查缓存，未命中才反射找一次并留存。 */
    private static Context resolveContext(Object service) {
        Context cached = cachedContext;
        if (cached != null) return cached;
        Context context = findContext(service);
        if (context == null) context = findSystemContext();
        if (context != null) cachedContext = context;
        return context;
    }

    private static Context findContext(Object service, Set<Object> visited, int depth) {
        if (service == null || depth > 2 || !visited.add(service)) return null;
        Class<?> current = service.getClass();
        while (current != null) {
            for (Field field : current.getDeclaredFields()) {
                try {
                    field.setAccessible(true);
                    Object value = field.get(service);
                    if (value instanceof Context) return (Context) value;
                    if (field.isSynthetic() || field.getName().startsWith("this$")) {
                        Context context = findContext(value, visited, depth + 1);
                        if (context != null) return context;
                    }
                } catch (Throwable ignored) {
                }
            }
            current = current.getSuperclass();
        }
        return null;
    }

    private static Context findSystemContext() {
        try {
            Class<?> activityThreadClass = Class.forName("android.app.ActivityThread");
            Method currentActivityThread = activityThreadClass.getDeclaredMethod("currentActivityThread");
            currentActivityThread.setAccessible(true);
            Object activityThread = currentActivityThread.invoke(null);
            if (activityThread == null) return null;
            Method getSystemContext = activityThreadClass.getDeclaredMethod("getSystemContext");
            getSystemContext.setAccessible(true);
            Object context = getSystemContext.invoke(activityThread);
            if (context instanceof Context) return (Context) context;
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void registerClearReceiverWithRetry(int attempt) {
        if (clearReceiverRegistered) return;
        if (registerClearReceiver(findSystemContext(), attempt)) return;
        if (attempt >= CLEAR_RECEIVER_RETRY_LIMIT) return;
        new Handler(Looper.getMainLooper()).postDelayed(
            () -> registerClearReceiverWithRetry(attempt + 1),
            CLEAR_RECEIVER_RETRY_DELAY_MILLIS
        );
    }

    private boolean registerClearReceiver(Context context, int attempt) {
        if (clearReceiverRegistered) return true;
        if (context == null) {
            logDebug("clipboard clear receiver context not ready, attempt=" + attempt);
            return false;
        }
        try {
            IntentFilter filter = new IntentFilter(Config.ACTION_CLEAR_CLIPBOARD);
            context.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (!Config.ACTION_CLEAR_CLIPBOARD.equals(intent.getAction())) return;
                    try {
                        ClipboardManager clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            clipboard.clearPrimaryClip();
                        } else {
                            clipboard.setPrimaryClip(ClipData.newPlainText("", ""));
                        }
                        setResultCode(Activity.RESULT_OK);
                        logDebug("clipboard cleared in system_server by LSPosed");
                    } catch (Throwable throwable) {
                        setResultCode(Activity.RESULT_CANCELED);
                        logWarn("clear clipboard in system_server failed", throwable);
                    }
                }
            }, filter, Config.PERMISSION_CLEAR_CLIPBOARD, null, Context.RECEIVER_EXPORTED);
            clearReceiverRegistered = true;
            logDebug("clipboard clear receiver registered");
            registerTriggerReceiver(context);
            return true;
        } catch (Throwable throwable) {
            logWarn("register clipboard clear receiver failed, attempt=" + attempt, throwable);
            return false;
        }
    }

    /** 注册触发索引同步接收器，让 App 把启用规则的触发正则推给 system_server。 */
    private void registerTriggerReceiver(Context context) {
        if (triggerReceiverRegistered) return;
        try {
            IntentFilter filter = new IntentFilter(Config.ACTION_SYNC_TRIGGERS);
            context.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context ctx, Intent intent) {
                    if (!Config.ACTION_SYNC_TRIGGERS.equals(intent.getAction())) return;
                    java.util.ArrayList<String> rawPatterns = intent.getStringArrayListExtra(Config.EXTRA_TRIGGER_PATTERNS);
                    boolean matchAll = intent.getBooleanExtra(Config.EXTRA_TRIGGER_MATCH_ALL, true);
                    // 同一份触发列表在「连续复制几次」时会被反复下发（App 每次冷启动都同步一遍）。
                    // 先算指纹，一样就直接返回，省掉几十次 Pattern.compile 和一条大合并正则的编译。
                    long fingerprint = fingerprintOf(rawPatterns, matchAll);
                    if (triggerIndexLoaded && fingerprint == triggerFingerprint) {
                        logDebug("trigger index unchanged, reuse compiled patterns");
                        return;
                    }
                    java.util.List<java.util.regex.Pattern> compiled = new java.util.ArrayList<>();
                    java.util.List<java.util.regex.Pattern> anchored = new java.util.ArrayList<>();
                    StringBuilder union = new StringBuilder();
                    int invalid = 0;
                    if (rawPatterns != null) {
                        for (String raw : rawPatterns) {
                            if (raw == null || raw.trim().isEmpty()) continue;
                            String pattern = trimWildcards(raw);
                            try {
                                java.util.regex.Pattern item = java.util.regex.Pattern.compile(pattern);
                                compiled.add(item);
                                if (pattern.indexOf('^') >= 0 || pattern.indexOf('$') >= 0) {
                                    anchored.add(item);
                                } else {
                                    // 无锚正则合并成一条 alternation，一次 find 扫完
                                    if (union.length() > 0) union.append('|');
                                    union.append("(?:").append(pattern).append(')');
                                }
                            } catch (Throwable throwable) {
                                invalid++;
                            }
                        }
                    }
                    if (compiled.isEmpty()) {
                        // 规则全空或一条都编译不出来时退回全量转发，宁可多唤醒也不漏跳
                        triggerMatchAll = true;
                    } else {
                        triggerMatchAll = matchAll;
                    }
                    combinedTrigger = union.length() > 0 ? java.util.regex.Pattern.compile(union.toString()) : null;
                    anchoredTriggers = anchored.toArray(new java.util.regex.Pattern[0]);
                    triggerPatterns.clear();
                    triggerPatterns.addAll(compiled);
                    triggerFingerprint = fingerprint;
                    triggerIndexLoaded = true;
                    logDebug("trigger index synced, patterns=" + compiled.size()
                        + ", matchAll=" + triggerMatchAll + ", invalid=" + invalid);
                }
            }, filter, Config.PERMISSION_SYNC_TRIGGERS, null, Context.RECEIVER_EXPORTED);
            triggerReceiverRegistered = true;
            logDebug("trigger sync receiver registered");
        } catch (Throwable throwable) {
            logWarn("register trigger sync receiver failed", throwable);
        }
    }

    /** 去掉等价的首尾 .*（find 本来就允许任意位置），减少系统进程里的回溯开销。 */
    private static String trimWildcards(String pattern) {
        if (pattern.isEmpty() || pattern.indexOf('^') >= 0 || pattern.indexOf('$') >= 0) return pattern;
        String trimmed = pattern;
        if (trimmed.startsWith(".*")) trimmed = trimmed.substring(2);
        if (trimmed.endsWith(".*")) trimmed = trimmed.substring(0, trimmed.length() - 2);
        return trimmed.isEmpty() ? pattern : trimmed;
    }

    /** 与 App 侧同构的轻量指纹：顺序敏感，只用来判断「这次下发和上次是不是同一份」。 */
    private static long fingerprintOf(java.util.List<String> rawPatterns, boolean matchAll) {
        long hash = 17L;
        if (rawPatterns != null) {
            for (String raw : rawPatterns) {
                hash = hash * 31L + (raw == null ? 0 : raw.hashCode());
            }
        }
        return hash * 31L + (matchAll ? 1L : 0L);
    }

    /** 粗筛：没有一条触发正则命中就不必唤醒 App，直接丢掉本次剪贴板事件。 */
    private boolean shouldForwardText(String value) {
        if (triggerMatchAll) return true;
        java.util.regex.Pattern combined = combinedTrigger;
        java.util.regex.Pattern[] anchored = anchoredTriggers;
        if (combined == null && anchored.length == 0) return true;
        try {
            // 合并后通常只需一次 find()，替代过去最多几十次逐条匹配
            if (combined != null && combined.matcher(value).find()) return true;
            for (java.util.regex.Pattern pattern : anchored) {
                if (pattern.matcher(value).find()) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private void sendTextIfNeeded(Context context, ClipData clipData, Object[] args, int callingUid) {
        if (context == null || clipData == null || clipData.getItemCount() == 0) return;
        CharSequence text = extractPlainText(context, clipData);
        if (text == null) return;

        String value = text.toString().trim();
        if (value.isEmpty() || value.length() > Config.CLIPBOARD_TEXT_MAX_LENGTH) return;

        // 息屏时的复制看不到通知、也打不开目标 App：不进粗筛、不发广播，省掉一次无意义的进程唤醒。
        if (!isScreenInteractive(context)) return;

        if (!shouldForwardText(value)) {
            logDebug("prefilter: no trigger matched, skip waking app, length=" + value.length());
            return;
        }

        long now = System.currentTimeMillis();
        if (value.equals(lastText) && now - lastSentAt < DUPLICATE_WINDOW_MILLIS) return;
        lastText = value;
        lastSentAt = now;
        String sourcePackage = findSourcePackage(context, args, callingUid);
        int sourceUserId = callingUid / 100_000;

        Intent intent = new Intent(Config.ACTION_HANDLE_CLIPBOARD_TEXT)
            .setComponent(new ComponentName(Config.APPLICATION_ID, RECEIVER_CLASS))
            .putExtra(Config.EXTRA_CLIPBOARD_TEXT, value)
            .putExtra(Config.EXTRA_CLIPBOARD_SOURCE, sourcePackage)
            .addFlags(Intent.FLAG_RECEIVER_FOREGROUND | Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
        logDebug("send clipboard text to app, length=" + value.length() + ", source=" + sourcePackage
            + ", uid=" + callingUid + ", user=" + sourceUserId);
        long identity = Binder.clearCallingIdentity();
        try {
            context.sendBroadcastAsUser(intent, android.os.Process.myUserHandle());
        } finally {
            Binder.restoreCallingIdentity(identity);
        }
    }

    /** 屏亮时 isInteractive 为 true；取不到 PowerManager 就按亮屏处理，别把功能关掉。 */
    private static boolean isScreenInteractive(Context context) {
        try {
            android.os.PowerManager powerManager =
                (android.os.PowerManager) context.getSystemService(Context.POWER_SERVICE);
            return powerManager == null || powerManager.isInteractive();
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static String findSourcePackage(Context context, Object[] args, int callingUid) {
        String[] callingPackages = packagesForUid(context, callingUid);
        if (callingPackages != null && callingPackages.length > 0) return callingPackages[0];
        if (args == null) return "";
        for (Object arg : args) {
            if (!(arg instanceof String)) continue;
            String value = ((String) arg).trim();
            if (looksLikePackageName(value)) return value;
        }
        for (Object arg : args) {
            if (!(arg instanceof Integer)) continue;
            int uid = (Integer) arg;
            if (uid < 10_000) continue;
            String[] packages = packagesForUid(context, uid);
            if (packages != null && packages.length > 0) return packages[0];
        }
        return "";
    }

    /** 带缓存的 getPackagesForUid：同一 uid 反复复制时不再跨进 PackageManager。 */
    private static String[] packagesForUid(Context context, int uid) {
        String cached = UID_PACKAGE_CACHE.get(uid);
        if (cached != null) return new String[]{cached};
        String[] packages = context.getPackageManager().getPackagesForUid(uid);
        if (packages != null && packages.length > 0 && packages[0] != null) {
            UID_PACKAGE_CACHE.put(uid, packages[0]);
        }
        return packages;
    }

    private static boolean looksLikePackageName(String value) {
        return !value.isEmpty() && value.contains(".") && !value.contains(" ");
    }

    private static CharSequence extractPlainText(Context context, ClipData clipData) {
        ClipDescription description = clipData.getDescription();
        if (description == null) return null;
        boolean textMime = description.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN)
            || description.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML);
        if (!textMime) return null;

        ClipData.Item item = clipData.getItemAt(0);
        if (item == null || item.getUri() != null || item.getIntent() != null) return null;
        if (item.getText() != null) return item.getText();
        if (item.getHtmlText() != null) return item.getHtmlText();
        return item.coerceToText(context);
    }

    private void logDebug(String message) {
        HookLog.d(this, TAG, message);
    }

    private void logWarn(String message, Throwable throwable) {
        HookLog.w(this, TAG, message, throwable);
    }

    private void logError(String message, Throwable throwable) {
        HookLog.e(this, TAG, message, throwable);
    }
}
