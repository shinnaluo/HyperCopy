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
import android.os.SystemClock;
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

    /** 粘贴后延迟恢复剪贴板：目标应用处理 Ctrl+V 时还要读剪贴板，恢复太早会粘出旧内容。 */
    private static final long CLIPBOARD_RESTORE_DELAY_MILLIS = 600L;

    private static String lastText = "";
    private static long lastSentAt = 0L;
    private boolean hooksInstalled = false;
    private boolean clearReceiverRegistered = false;
    private boolean smsReceiverRegistered = false;
    private boolean writeClipboardRegistered = false;
    private boolean injectTextRegistered = false;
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

    /** 是不是本模块自己写进去的验证码（靠 ClipData 的 label 认）。 */
    private static boolean isSmsCodeClip(ClipData clipData) {
        try {
            ClipDescription description = clipData.getDescription();
            if (description == null) return false;
            CharSequence label = description.getLabel();
            return label != null && Config.CLIP_LABEL_SMS_CODE.contentEquals(label);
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
                        // 带上专用 label，hook 侧据此不再把验证码当成剪贴板内容转给规则引擎
                        clipboard.setPrimaryClip(ClipData.newPlainText(Config.CLIP_LABEL_SMS_CODE, text));
                        // appops 拦的时候不抛异常、只是没写进去，读回来确认过再回报成功
                        ClipData written = clipboard.getPrimaryClip();
                        boolean ok = written != null && written.getItemCount() > 0
                            && text.contentEquals(String.valueOf(written.getItemAt(0).getText()));
                        setResultCode(ok ? Activity.RESULT_OK : Activity.RESULT_CANCELED);
                        if (ok) {
                            logDebug("clipboard written in system_server, length=" + text.length());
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
                    String text = intent.getStringExtra(Config.EXTRA_CLIP_TEXT);
                    String mode = intent.getStringExtra(Config.EXTRA_INJECT_MODE);
                    boolean keepClipboard = intent.getBooleanExtra(Config.EXTRA_KEEP_CLIPBOARD, true);
                    boolean ok = Config.SMS_CODE_FILL_PASTE.equals(mode)
                        ? injectPaste(ctx, text, keepClipboard)
                        : injectText(text);
                    setResultCode(ok ? Activity.RESULT_OK : Activity.RESULT_CANCELED);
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
        if (text == null || text.isEmpty()) return false;
        if (isSmsAppForeground()) {
            // 用户多半还停在短信界面看那条码，这时注入只会打进短信的搜索框
            logDebug("inject skipped: sms app is foreground");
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
                events[i] = keyboardEvent(now, source.getAction(), source.getKeyCode(), source.getMetaState());
            }
            return injectEvents(events);
        } catch (Throwable throwable) {
            logWarn("inject text failed", throwable);
            return false;
        }
    }

    /**
     * 一次性粘贴：把验证码放进剪贴板，再发一个 Ctrl+V，整段文本以一次粘贴事件落到输入框里。
     *
     * 分格框以外的输入框（搜索框、Compose 输入框、WebView）一次到位，不用一个个字符敲。
     * 代价是目标必须认 Ctrl+V 这组快捷键，不认的场合用户可以在设置里切回逐字键入。
     *
     * @param keepClipboard 验证码是否留在剪贴板；false 时粘贴完把原来的内容放回去
     */
    private boolean injectPaste(Context context, String text, boolean keepClipboard) {
        if (text == null || text.isEmpty()) return false;
        if (isSmsAppForeground()) {
            logDebug("inject skipped: sms app is foreground");
            return false;
        }
        ClipboardManager clipboard = null;
        ClipData backup = null;
        boolean hadClipboard = false;
        try {
            clipboard = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                backup = clipboard.getPrimaryClip();
                hadClipboard = true;
                clipboard.setPrimaryClip(ClipData.newPlainText(Config.CLIP_LABEL_SMS_CODE, text));
            }
            long now = SystemClock.uptimeMillis();
            // 只给 META_CTRL_ON 不够，hasModifiers 还会比对左右 ctrl 位
            int meta = KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;
            KeyEvent down = keyboardEvent(now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_V, meta);
            KeyEvent up = keyboardEvent(now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_V, meta);
            boolean ok = injectEvents(new KeyEvent[] { down, up });
            if (ok && !keepClipboard && hadClipboard) {
                restoreClipboard(clipboard, backup);
            }
            return ok;
        } catch (Throwable throwable) {
            logWarn("inject paste failed", throwable);
            return false;
        }
    }

    /**
     * 用完把剪贴板恢复原样。
     *
     * 必须延后：按键是异步注入的，目标应用处理粘贴时要读剪贴板，抢在它前面恢复就粘出旧内容。
     */
    private void restoreClipboard(final ClipboardManager clipboard, final ClipData backup) {
        try {
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
                @Override
                public void run() {
                    try {
                        if (backup == null) {
                            clipboard.clearPrimaryClip();
                        } else {
                            clipboard.setPrimaryClip(backup);
                        }
                    } catch (Throwable throwable) {
                        logWarn("restore clipboard failed", throwable);
                    }
                }
            }, CLIPBOARD_RESTORE_DELAY_MILLIS);
        } catch (Throwable throwable) {
            logWarn("schedule clipboard restore failed", throwable);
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

    /** 统一的按键注入入口：INJECT_EVENTS 只有系统身份持有。 */
    private boolean injectEvents(KeyEvent[] events) {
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
                // 0 == INJECT_INPUT_EVENT_MODE_ASYNC
                Object result = injectInputEvent.invoke(inputManager, event, 0);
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
     */
    private boolean isSmsAppForeground() {
        try {
            Class<?> taskManagerClass = Class.forName("android.app.ActivityTaskManager");
            Object service = taskManagerClass.getMethod("getService").invoke(null);
            if (service == null) return false;
            Method getTasks = service.getClass().getMethod("getTasks", int.class);
            Object result = getTasks.invoke(service, 1);
            if (!(result instanceof java.util.List)) return false;
            java.util.List<?> tasks = (java.util.List<?>) result;
            if (tasks.isEmpty() || tasks.get(0) == null) return false;
            Object task = tasks.get(0);
            Object topActivity = task.getClass().getField("topActivity").get(task);
            if (topActivity == null) return false;
            Object packageName = topActivity.getClass().getField("packageName").get(topActivity);
            if (packageName == null) return false;
            String pkg = packageName.toString();
            return pkg.contains("sms") || pkg.contains("mms") || pkg.contains("messaging");
        } catch (Throwable ignored) {
            return false;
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
        // 我们自己写进去的验证码不回流：否则每提一个码就多一条「未命中规则」记录
        if (isSmsCodeClip(clipData)) return;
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
