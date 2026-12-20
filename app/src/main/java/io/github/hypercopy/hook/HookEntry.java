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
import android.os.HandlerThread;
import android.os.Looper;
import android.os.PersistableBundle;
import android.os.SystemClock;
import android.provider.Telephony;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;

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
    private static final String SMS_BRIDGE_RECEIVER_CLASS = "io.github.hypercopy.sms.SmsCodeBridgeReceiver";
    private static final String SMS_RECEIVED_ACTION = "android.provider.Telephony.SMS_RECEIVED";
    private static final long DUPLICATE_WINDOW_MILLIS = 1500L;
    private static final int INSTALL_RETRY_LIMIT = 20;
    private static final long INSTALL_RETRY_DELAY_MILLIS = 1000L;
    private static final int CLEAR_RECEIVER_RETRY_LIMIT = 30;
    private static final long CLEAR_RECEIVER_RETRY_DELAY_MILLIS = 1000L;

    /**
     * 常见短信应用包名。系统默认短信应用优先（`Telephony.Sms.getDefaultSmsPackage`），
     * 这张表是它取不到时的兜底。
     */
    private static final String[] SMS_PACKAGES = {
        "com.android.mms",
        "com.android.messaging",
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.oneplus.mms",
        "com.miui.smsextra",
    };

    private static String lastText = "";
    private static long lastSentAt = 0L;
    private boolean hooksInstalled = false;
    private boolean clearReceiverRegistered = false;
    private boolean smsReceiverRegistered = false;
    private boolean writeClipboardRegistered = false;
    private boolean injectTextRegistered = false;
    /** 反射拿到的系统 Context 缓存下来，避免每次复制都遍历字段找 Context。 */
    private static volatile Context cachedContext;
    /** 注入专用后台线程：同步等待式的按键注入不能占着 system_server 的主线程。 */
    private static Handler injectHandler;

    private static synchronized Handler injectHandler() {
        if (injectHandler == null) {
            HandlerThread thread = new HandlerThread("HyperCopyInject");
            thread.start();
            injectHandler = new Handler(thread.getLooper());
        }
        return injectHandler;
    }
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
        String processName = param.getProcessName();
        logDebug("module loaded: process=" + processName
            + ", systemServer=" + param.isSystemServer()
            + ", api=" + getApiVersion());
        // 复制直达最要紧的一件事是「模块到底有没有进 aicr 进程」。
        // 以前这件事只能靠 `logcat -s HyperCopy` 或者那个探针文件反推，两者都可能被刷掉、被清掉；
        // 现在进程一进来就在状态里留一笔，App 的诊断页直接能看见「进没进」。
        if (CopyDirectHook.isTargetProcess(processName)) {
            CopyDirectHook.noteProcess(this, processName);
        }
    }

    /**
     * 复制直达：模块在 `com.xiaomi.aicr` 里要插一手，把系统选的目标 App 换成规则命中的那个。
     *
     * 其它包一律不管——作用域里多勾了谁，这里都不会多做一个 hook。
     */
    @Override
    public void onPackageLoaded(@NonNull PackageLoadedParam param) {
        installCopyDirect("onPackageLoaded", param.getPackageName(), param.getDefaultClassLoader());
    }

    /**
     * 兜底再试一次。
     *
     * `onPackageLoaded` 那一刻 Application 还没建好，类加载器也未必铺完；厂商 App 里
     * 有些类要等 Application.onCreate 之后才可达。`install` 本身幂等（装过就直接返回），
     * 所以这里多问一次不会挂两遍，只会在第一次真的没挂上时补上。
     */
    @Override
    public void onPackageReady(@NonNull PackageReadyParam param) {
        installCopyDirect("onPackageReady", param.getPackageName(), param.getClassLoader());
    }

    private void installCopyDirect(String source, String packageName, ClassLoader classLoader) {
        if (!CopyDirectHook.isTargetProcess(packageName)) return;
        logDebug("copy direct package " + source + ": " + packageName
            + ", cueInstalled=" + CopyDirectCue.isInstalled()
            + ", installed=" + CopyDirectHook.isInstalled());
        if (classLoader == null) return;
        // 两个钩子各管一段，谁先谁后都行：handler 管「系统算出来的目标」，
        // cue 管「气泡最终写的那个包名」。真机上只要 cue 那条在，气泡就一定被改。
        if (!CopyDirectCue.isInstalled()) {
            try {
                CopyDirectCue.install(this, classLoader);
            } catch (Throwable throwable) {
                logWarn("install copy direct cue hook failed", throwable);
            }
        }
        // 第三段：气泡自己画的时候把图标换成目标 App 的（系统只认自家 drawable 名，
        // 内置清单外的 App 一律给网页图标）。挂在气泡类上，和上两段互不依赖。
        if (!CopyDirectBubble.isInstalled()) {
            try {
                CopyDirectBubble.install(this, classLoader);
            } catch (Throwable throwable) {
                logWarn("install copy direct bubble hook failed", throwable);
            }
        }
        if (CopyDirectHook.isInstalled()) return;
        try {
            CopyDirectHook.install(this, classLoader);
        } catch (Throwable throwable) {
            logWarn("install copy direct hook failed", throwable);
        }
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

    /** 是不是本模块自己写进去的验证码（靠 ClipData 的 label 认）。 */
    /**
     * 这次复制是不是本模块自己写进去的（验证码、历史里的链接、诊断报告、占位符）。
     *
     * 按 label 前缀判断，而不是只认验证码那一个标签：任何自家写入都不该再回流成一次
     * 「用户复制」——否则在历史页复制一条链接会立刻命中同一条规则，又弹一次岛，
     * 规则命中次数也被自己刷高。
     */
    private static boolean isSelfOriginatedClip(ClipData clipData) {
        try {
            ClipDescription description = clipData.getDescription();
            if (description == null) return false;
            CharSequence label = description.getLabel();
            return label != null && label.toString().startsWith(Config.CLIP_LABEL_SELF_PREFIX);
        } catch (Throwable ignored) {
            return false;
        }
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

    /**
     * 读当前主剪贴板的纯文本。
     *
     * 跑在 system_server 里，读剪贴板不需要任何权限；剪贴板为空、或者只有图片/URI
     * 这类没法直接比对的项，返回 null——调用方把 null 当成「没有比对依据」。
     */
    private static String readClipboardText(ClipboardManager clipboard, Context context) {
        try {
            ClipData clip = clipboard.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) return null;
            CharSequence text = clip.getItemAt(0).coerceToText(context);
            return text == null ? null : text.toString();
        } catch (Throwable throwable) {
            return null;
        }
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
                        // 只在剪贴板还是「触发跳转的那段文本」时才清。中间来了一条验证码、
                        // 或用户又复制了别的东西，那一份不归我们管——跳转照跳，别顺手抹掉。
                        String expected = intent.getStringExtra(Config.EXTRA_CLIPBOARD_EXPECTED_TEXT);
                        if (expected != null && !expected.trim().isEmpty()) {
                            String current = readClipboardText(clipboard, context);
                            if (current != null && !current.trim().equals(expected.trim())) {
                                setResultCode(Activity.RESULT_OK);
                                logDebug("clipboard changed since jump, keep it");
                                return;
                            }
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            clipboard.clearPrimaryClip();
                        } else {
                            clipboard.setPrimaryClip(ClipData.newPlainText(Config.CLIP_LABEL_CLEAR, ""));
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
            // 验证码链路：短信监听 + 写剪贴板 + 注入按键，都挂在系统进程里，不需要 App 侧额外权限
            registerSmsReceiver(context);
            registerWriteClipboardReceiver(context);
            registerInjectTextReceiver(context);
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

    /**
     * 在 system_server 里直接收 SMS_RECEIVED。
     *
     * 这是受保护广播，普通应用只能靠 RECEIVE_SMS 权限接；系统进程注册在系统 Context 上，
     * 既不用声明权限，也不受厂商「通知类短信」开关影响。收到后把正文转发给 App 去提取。
     */
    private void registerSmsReceiver(Context context) {
        if (smsReceiverRegistered) return;
        try {
            IntentFilter filter = new IntentFilter(SMS_RECEIVED_ACTION);
            filter.setPriority(IntentFilter.SYSTEM_HIGH_PRIORITY);
            context.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context ctx, Intent intent) {
                    if (!SMS_RECEIVED_ACTION.equals(intent.getAction())) return;
                    try {
                        android.os.Bundle extras = intent.getExtras();
                        Object[] pdus = extras == null ? null : (Object[]) extras.get("pdus");
                        if (pdus == null || pdus.length == 0) return;
                        String format = extras.getString("format");
                        StringBuilder body = new StringBuilder();
                        String sender = "";
                        for (Object pdu : pdus) {
                            if (!(pdu instanceof byte[])) continue;
                            android.telephony.SmsMessage message =
                                android.telephony.SmsMessage.createFromPdu((byte[]) pdu, format);
                            if (message == null) continue;
                            if (sender.isEmpty()) {
                                String address = message.getDisplayOriginatingAddress();
                                if (address != null) sender = address;
                            }
                            // 长短信被拆成多段，拼回去才是完整正文
                            String part = message.getDisplayMessageBody();
                            if (part != null) body.append(part);
                        }
                        if (body.length() == 0) return;
                        Intent out = new Intent(Config.ACTION_SMS_CODE_DETECTED)
                            .setComponent(new ComponentName(Config.APPLICATION_ID, SMS_BRIDGE_RECEIVER_CLASS))
                            .putExtra(Config.EXTRA_SMS_BODY, body.toString())
                            .putExtra(Config.EXTRA_SMS_SENDER, sender);
                        ctx.sendBroadcastAsUser(out, android.os.Process.myUserHandle());
                        logDebug("sms forwarded to app, length=" + body.length());
                    } catch (Throwable throwable) {
                        logWarn("forward sms failed", throwable);
                    }
                }
            }, filter, null, null, Context.RECEIVER_EXPORTED);
            smsReceiverRegistered = true;
            logDebug("sms receiver registered in system_server");
        } catch (Throwable throwable) {
            logWarn("register sms receiver failed", throwable);
        }
    }

    /** 让 system_server 代写剪贴板：后台写剪贴板在 Android 10+ 被系统拦，系统身份不受限。 */
    private void registerWriteClipboardReceiver(Context context) {
        if (writeClipboardRegistered) return;
        try {
            IntentFilter filter = new IntentFilter(Config.ACTION_WRITE_CLIPBOARD);
            context.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context ctx, Intent intent) {
                    if (!Config.ACTION_WRITE_CLIPBOARD.equals(intent.getAction())) return;
                    String text = intent.getStringExtra(Config.EXTRA_CLIP_TEXT);
                    if (text == null || text.isEmpty()) {
                        setResultCode(Activity.RESULT_CANCELED);
                        return;
                    }
                    try {
                        ClipboardManager clipboard =
                            (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
                        // 内容已经在里面就不重写。剪贴板的所有者身份决定系统会不会弹「已复制」
                        // 预览浮层：App 自己写进去的保持 App 身份，被系统代写的会被当成「系统复制」
                        // 而拉起预览，HyperOS 还给那个浮层配了背景模糊。
                        ClipData current = clipboard.getPrimaryClip();
                        boolean same = current != null && current.getItemCount() > 0
                            && current.getItemAt(0) != null
                            && text.contentEquals(String.valueOf(current.getItemAt(0).getText()));
                        if (!same) {
                            // 带上专用 label，hook 侧据此不再把验证码当成剪贴板内容转给规则引擎；
                            // 再打一个「敏感内容」标记，系统的剪贴板预览就不摊开正文
                            ClipData clip = ClipData.newPlainText(Config.CLIP_LABEL_SMS_CODE, text);
                            try {
                                PersistableBundle extras = new PersistableBundle();
                                extras.putBoolean("android.extra.IS_SENSITIVE", true);
                                clip.getDescription().setExtras(extras);
                            } catch (Throwable ignored) {
                            }
                            clipboard.setPrimaryClip(clip);
                        }
                        // appops 拦的时候不抛异常、只是没写进去，读回来确认过再回报成功
                        ClipData written = clipboard.getPrimaryClip();
                        boolean ok = written != null && written.getItemCount() > 0
                            && text.contentEquals(String.valueOf(written.getItemAt(0).getText()));
                        setResultCode(ok ? Activity.RESULT_OK : Activity.RESULT_CANCELED);
                        if (ok) {
                            logDebug("clipboard " + (same ? "verified" : "written in system_server")
                                + ", length=" + text.length());
                        } else {
                            logDebug("clipboard write in system_server not observable");
                        }
                    } catch (Throwable throwable) {
                        setResultCode(Activity.RESULT_CANCELED);
                        logWarn("write clipboard in system_server failed", throwable);
                    }
                }
            }, filter, Config.PERMISSION_WRITE_CLIPBOARD, null, Context.RECEIVER_EXPORTED);
            writeClipboardRegistered = true;
            logDebug("write clipboard receiver registered");
        } catch (Throwable throwable) {
            logWarn("register write clipboard receiver failed", throwable);
        }
    }

    /** 让 system_server 代敲键盘：INJECT_EVENTS 只有系统身份持有。 */
    private void registerInjectTextReceiver(Context context) {
        if (injectTextRegistered) return;
        try {
            IntentFilter filter = new IntentFilter(Config.ACTION_INJECT_TEXT);
            context.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context ctx, Intent intent) {
                    if (!Config.ACTION_INJECT_TEXT.equals(intent.getAction())) return;
                    final String text = intent.getStringExtra(Config.EXTRA_CLIP_TEXT);
                    final int delay = intent.getIntExtra(Config.EXTRA_INJECT_DELAY, 0);
                    final String blocked = intent.getStringExtra(Config.EXTRA_INJECT_BLOCKED);
                    final boolean manual = intent.getBooleanExtra(Config.EXTRA_INJECT_MANUAL, false);
                    // 注入用的是同步等待模式，会一直阻塞到事件真正投递完成。
                    // 这里是 system_server 的主线程，卡住就直接变成系统级 ANR，所以挪到后台线程去等。
                    final BroadcastReceiver.PendingResult pending = goAsync();
                    injectHandler().post(new Runnable() {
                        @Override
                        public void run() {
                            boolean ok = false;
                            try {
                                // 延迟也睡在这条后台线程上，不占主线程
                                if (delay > 0) Thread.sleep(Math.min(delay, 5000));
                                ok = injectText(text, blocked, manual);
                            } catch (Throwable throwable) {
                                logWarn("inject task failed", throwable);
                            }
                            try {
                                pending.setResultCode(ok ? Activity.RESULT_OK : Activity.RESULT_CANCELED);
                            } catch (Throwable ignored) {
                            }
                            try {
                                pending.finish();
                            } catch (Throwable ignored) {
                            }
                        }
                    });
                }
            }, filter, Config.PERMISSION_INJECT_TEXT, null, Context.RECEIVER_EXPORTED);
            injectTextRegistered = true;
            logDebug("inject text receiver registered");
        } catch (Throwable throwable) {
            logWarn("register inject text receiver failed", throwable);
        }
    }

    /**
     * 逐字键入：把一段文字按成按键事件注入当前焦点，一个字符一次 DOWN/UP。
     *
     * 等价于 shell 里的 `input text`，区别只是这里借的是 system_server 的身份。
     * 用 KeyCharacterMap 生成事件而不是拼 unicode，纯数字验证码走这条最稳。
     * 分格验证码框靠每次输入后的焦点跳转吃掉下一个字符，所以这条路对分格框反而更准。
     */
    private boolean injectText(String text) {
        return injectText(text, null, false);
    }

    /**
     * @param blockedPackages 逗号分隔的包名，前台命中就跳过——用户在这些应用里不想被自动填。
     * @param manual 用户主动点了通知上的「填入」。这时短信前台和排除名单都不该拦他：
     *               前者只是「别把码打进短信搜索框」的自动策略，后者表达的也是「别自动填」，
     *               都不适用于一次明确的点击。
     */
    private boolean injectText(String text, String blockedPackages, boolean manual) {
        if (text == null || text.isEmpty()) return false;
        if (!manual && isSmsAppForeground()) {
            // 用户多半还停在短信界面看那条码，这时注入只会打进短信的搜索框
            logDebug("inject skipped: sms app is foreground");
            return false;
        }
        if (!manual && isBlockedForeground(blockedPackages)) {
            logDebug("inject skipped: app is in block list");
            return false;
        }
        try {
            KeyCharacterMap keyCharacterMap = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD);
            KeyEvent[] raw = keyCharacterMap.getEvents(text.toCharArray());
            if (raw == null || raw.length == 0) {
                logDebug("inject text: no key events produced");
                return false;
            }
            // getEvents 出来的事件 source 是 UNKNOWN，重造一遍补上键盘来源，否则会被丢掉
            KeyEvent[] events = new KeyEvent[raw.length];
            long now = SystemClock.uptimeMillis();
            for (int i = 0; i < raw.length; i++) {
                KeyEvent source = raw[i];
                // 每个事件的时间戳必须错开。以前全用同一个 now，等于告诉系统「这些键是同时按下的」，
                // 应用侧只能自己消化，表现就是一格一格慢慢跳。
                events[i] = keyboardEvent(now + i, source.getAction(), source.getKeyCode(), source.getMetaState());
            }
            return injectEvents(events, resolveInjectMode());
        } catch (Throwable throwable) {
            logWarn("inject text failed", throwable);
            return false;
        }
    }

    /**
     * 造一个能真正被 InputDispatcher 接受的按键事件。
     *
     * 这里必须显式带 deviceId = VIRTUAL_KEYBOARD 和 source = SOURCE_KEYBOARD。
     * KeyCharacterMap.getEvents() 造出来的事件 source 是 UNKNOWN，InputDispatcher 认不出是键盘输入，
     * 事件会被直接丢弃——表现出来就是「注入没报错，但输入框一个字都没进去」。
     */
    private static KeyEvent keyboardEvent(long now, int action, int keyCode, int metaState) {
        return new KeyEvent(
            now,
            now,
            action,
            keyCode,
            0,
            metaState,
            KeyCharacterMap.VIRTUAL_KEYBOARD,
            0,
            0,
            InputDevice.SOURCE_KEYBOARD
        );
    }

    /**
     * 统一的按键注入入口：INJECT_EVENTS 只有系统身份持有。
     *
     * 用 WAIT_FOR_FINISH 同步模式：派发一个事件后，等它真正送进目标窗口再发下一个。
     * 这是照 XposedSmsCode 的 InputHelper 的做法——它的自动填入也是一次一个按键，但同步，
     * 所以 6 位数字毫秒级落地、顺序不乱。以前这里用 ASYNC 一口气塞队列，没有背压，
     * 分格框就会一格一格慢慢跳，Compose 输入框还可能把连着来的字符合并。
     */
    private boolean injectEvents(KeyEvent[] events) {
        return injectEvents(events, resolveInjectMode());
    }

    private boolean injectEvents(KeyEvent[] events, int mode) {
        try {
            Object inputManager = resolveInputManager();
            if (inputManager == null) {
                logDebug("inject: input manager unavailable");
                return false;
            }
            Method injectInputEvent = findInjectMethod(inputManager);
            if (injectInputEvent == null) {
                logDebug("inject: injectInputEvent unavailable on " + inputManager.getClass().getName());
                return false;
            }
            boolean ok = true;
            for (KeyEvent event : events) {
                Object result = injectInputEvent.invoke(inputManager, event, mode);
                if (result instanceof Boolean && !((Boolean) result)) ok = false;
            }
            if (!ok) logDebug("inject: some events rejected");
            return ok;
        } catch (Throwable throwable) {
            logWarn("inject events failed", throwable);
            return false;
        }
    }

    /**
     * 取 INJECT_INPUT_EVENT_MODE_WAIT_FOR_FINISH（=1，同步等待模式）。
     *
     * 拿不到常量就用 1 兜底：AOSP 从 API 16 到现在一直是这个值。
     * 退一步说，万一某个机型不接受这个模式，注入会返回 false，调用方会按填入失败处理，
     * 不会静默打出半截验证码——这比误填更难查。
     */
    private static int resolveInjectMode() {
        try {
            Class<?> managerClass = Class.forName("android.hardware.input.InputManager");
            return managerClass.getField("INJECT_INPUT_EVENT_MODE_WAIT_FOR_FINISH").getInt(null);
        } catch (Throwable ignored) {
            return 1;
        }
    }

    /**
     * 找一个能注入事件的入口。
     *
     * Android 14 起 `InputManager.getInstance()` 被整个删掉了，老的反射写法在 HyperOS 上直接
     * NoSuchMethodException，注入静默失败。所以按可用性依次退：
     * IInputManager 的 binder（一直存在，最稳）→ InputManagerGlobal → 老 InputManager。
     */
    private Object resolveInputManager() {
        try {
            Object binder = Class.forName("android.os.ServiceManager")
                .getMethod("getService", String.class)
                .invoke(null, "input");
            if (binder != null) return binder;
        } catch (Throwable ignored) {
        }
        try {
            Class<?> globalClass = Class.forName("android.hardware.input.InputManagerGlobal");
            Method getInstance = globalClass.getDeclaredMethod("getInstance");
            getInstance.setAccessible(true);
            Object global = getInstance.invoke(null);
            if (global != null) return global;
        } catch (Throwable ignored) {
        }
        try {
            Class<?> managerClass = Class.forName("android.hardware.input.InputManager");
            Method getInstance = managerClass.getDeclaredMethod("getInstance");
            getInstance.setAccessible(true);
            return getInstance.invoke(null);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** binder 代理、InputManagerGlobal、InputManagerImpl 的继承层可能不一样，逐层找。 */
    private static Method findInjectMethod(Object target) {
        Class<?> current = target.getClass();
        while (current != null) {
            try {
                Method method = current.getDeclaredMethod("injectInputEvent", InputEvent.class, int.class);
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException ignored) {
                current = current.getSuperclass();
            }
        }
        return null;
    }

    /**
     * 当前前台是不是短信类应用。
     *
     * 收到验证码短信时用户往往正停在别的 App 的验证码输入框上，键盘焦点就在那儿，注入正好落进去。
     * 但如果他正在短信界面里看那条短信，注入会把验证码打进短信的搜索框，所以这种情况跳过。
     * 查不到前台包名时按「不是短信应用」处理——宁可照常注入，也别把功能卡死。
     *
     * 不用「包名里带 sms / mms 就算」那种判断：`com.smsbackup`、`ru.smsforward` 这类第三方
     * 应用会一起被误判成短信前台，结果该填的地方不填。这里以系统默认短信应用为准，
     * 再兜一份常见短信包名。
     */
    private boolean isSmsAppForeground() {
        String pkg = topPackageName();
        if (pkg == null) return false;
        String defaultSms = defaultSmsPackage();
        if (defaultSms != null && defaultSms.equals(pkg)) return true;
        for (String candidate : SMS_PACKAGES) {
            if (candidate.equals(pkg)) return true;
        }
        return false;
    }

    /** 系统默认短信应用；拿不到返回 null。 */
    private String defaultSmsPackage() {
        Context context = cachedContext;
        if (context == null) return null;
        try {
            return Telephony.Sms.getDefaultSmsPackage(context);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** 前台是不是用户排除掉的那些应用（逗号分隔的包名）。 */
    private boolean isBlockedForeground(String blockedPackages) {
        if (blockedPackages == null || blockedPackages.isEmpty()) return false;
        String pkg = topPackageName();
        if (pkg == null) return false;
        for (String blocked : blockedPackages.split(",")) {
            String trimmed = blocked.trim();
            if (!trimmed.isEmpty() && trimmed.equals(pkg)) return true;
        }
        return false;
    }

    /** 取前台包名，取不到返回 null（按「不拦」处理，别把功能卡死）。 */
    private String topPackageName() {
        try {
            Class<?> taskManagerClass = Class.forName("android.app.ActivityTaskManager");
            Object service = taskManagerClass.getMethod("getService").invoke(null);
            if (service == null) return null;
            Method getTasks = service.getClass().getMethod("getTasks", int.class);
            Object result = getTasks.invoke(service, 1);
            if (!(result instanceof java.util.List)) return null;
            java.util.List<?> tasks = (java.util.List<?>) result;
            if (tasks.isEmpty() || tasks.get(0) == null) return null;
            Object task = tasks.get(0);
            Object topActivity = task.getClass().getField("topActivity").get(task);
            if (topActivity == null) return null;
            Object packageName = topActivity.getClass().getField("packageName").get(topActivity);
            if (packageName == null) return null;
            return packageName.toString();
        } catch (Throwable ignored) {
            return null;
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
        // 自家写入不回流：验证码、历史里的链接、诊断报告、规则占位符都不算「用户复制」
        if (isSelfOriginatedClip(clipData)) return;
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

    /**
     * 取这次复制里的文本。
     *
     * 以前只看第 0 个 item，而且「带 Uri 或带 Intent 就直接放弃」：淘宝这类 App 的分享复制
     * 会把 Intent（tbopen://）或 Uri 一起塞进同一个 item，文案本身还在 getText() 里，
     * 结果整条分享文案被静默丢掉——连活动记录都不会出现，看着就像「复制了但什么都没发生」。
     * 现在逐条 item 找文本，只有纯 Uri / Intent 且里面也不是网页链接时才放弃。
     */
    private CharSequence extractPlainText(Context context, ClipData clipData) {
        int count = clipData.getItemCount();
        // 文本优先：同一个剪贴板里常常既有纯文本 item，也有带 Intent 的 item
        for (int index = 0; index < count; index++) {
            ClipData.Item item = clipData.getItemAt(index);
            if (item == null) continue;
            CharSequence text = item.getText();
            if (text != null && text.length() > 0) return text;
        }
        // 富文本兜底：只有 HTML 的剪贴板，先从 href 里抠出那条链接再转发。
        // 直接把整篇 HTML 当文本发出去的话，App 侧取「第一个 http(s) 链接」会抠到
        // <html xmlns="http://www.w3.org/1999/xhtml"> 这种命名空间，跳去一个不存在的页面。
        for (int index = 0; index < count; index++) {
            ClipData.Item item = clipData.getItemAt(index);
            if (item == null) continue;
            CharSequence html = item.getHtmlText();
            if (html == null || html.length() == 0) continue;
            String link = HookHtmlLink.firstWebUrl(html.toString());
            if (link != null) return link;
        }
        // 富文本里一个网页链接都没有（比如复制了一段带样式的纯文字）：还是按老办法把 HTML 交出去，
        // 别为了抠链接把这类复制整条丢掉。
        for (int index = 0; index < count; index++) {
            ClipData.Item item = clipData.getItemAt(index);
            if (item == null) continue;
            CharSequence html = item.getHtmlText();
            if (html != null && html.length() > 0) return html;
        }
        // 最后一层：只有 Uri 或 Intent 的剪贴板，若里面是 http(s) 链接就当文本用
        for (int index = 0; index < count; index++) {
            ClipData.Item item = clipData.getItemAt(index);
            if (item == null) continue;
            android.net.Uri uri = item.getUri();
            if (uri == null) {
                Intent intent = item.getIntent();
                uri = intent != null ? intent.getData() : null;
            }
            if (uri != null && isWebUri(uri)) {
                logDebug("clip carried only a web uri, use it: " + uri);
                return uri.toString();
            }
        }
        logDebug("clip has no usable text, items=" + count);
        return null;
    }

    private static boolean isWebUri(android.net.Uri uri) {
        String scheme = uri.getScheme();
        return "http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme);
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
