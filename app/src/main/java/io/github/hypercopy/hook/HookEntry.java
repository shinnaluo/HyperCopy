package io.github.hypercopy.hook;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.ClipboardManager;
import android.app.Activity;
import android.database.Cursor;
import android.os.Binder;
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
import android.view.inputmethod.EditorInfo;
import android.telephony.SubscriptionManager;

import androidx.annotation.NonNull;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import io.github.hypercopy.Config;
import io.github.hypercopy.link.LinkProbeVerdict;
import io.github.libxposed.api.XposedModule;

public class HookEntry extends XposedModule {
    private static final String TAG = "HyperCopy";
    private static final String CLIPBOARD_SERVICE_CLASS = "com.android.server.clipboard.ClipboardService";
    private static final String ATMS_CLASS = "com.android.server.wm.ActivityTaskManagerService";
    private static final String LINK_INTERCEPT_ACTIVITY_CLASS = "io.github.hypercopy.clipboard.handling.LinkInterceptActivity";
    private static final String WEBVIEW_CLASS = "android.webkit.WebView";
    /** 推迟安装 WebView 观察者的时间：避开目标应用的首屏。 */
    private static final long WEBVIEW_OBSERVER_DELAY_MILLIS = 3000L;
    /** 输入法服务：拿当前焦点输入框的 `EditorInfo`，用来判断「现在能不能填、要不要替你提交」。 */
    private static final String IMMS_CLASS = "com.android.server.inputmethod.InputMethodManagerService";
    /** ATMS 起来得比剪贴板服务晚一些，点链接拦截单独给一份重试预算。 */
    private static final int LINK_HOOK_RETRY_LIMIT = 30;
    /**
     * 从 Intent extras 里找链接时最多展开多少个键。
     *
     * 这条路只在「应用开自己的网页容器」上走，extras 通常就几个键；设个上限是为了不去拆
     * 那些顺手塞了整篇聊天记录的分享 Intent。已知键名（rawUrl / url 等）优先，排在前面的不会漏。
     */
    private static final int MAX_LINK_EXTRA_KEYS = 24;

    /** 内嵌 Bundle 最多看几个：正常 App 也就一两个参数包，再多就不是「这次要打开的网页」了。 */
    private static final int MAX_NESTED_BUNDLES = 3;

    /** 探针里最多带几个键名：诊断页一行放不下更多，也够了。 */
    private static final int MAX_PROBE_KEYS = 16;
    private static final String RECEIVER_CLASS = "io.github.hypercopy.clipboard.handling.ClipboardTextReceiver";
    private static final String SMS_BRIDGE_RECEIVER_CLASS = "io.github.hypercopy.sms.SmsCodeBridgeReceiver";
    private static final String SMS_RECEIVED_ACTION = "android.provider.Telephony.SMS_RECEIVED";
    private static final long DUPLICATE_WINDOW_MILLIS = 1500L;
    private static final int INSTALL_RETRY_LIMIT = 20;
    private static final long INSTALL_RETRY_DELAY_MILLIS = 1000L;
    private static final int CLEAR_RECEIVER_RETRY_LIMIT = 30;
    private static final long CLEAR_RECEIVER_RETRY_DELAY_MILLIS = 1000L;
    /** 删短信时 SQL 先圈的时间半径：短信库的 date 和 PDU 时间戳可能差几秒，圈一天足够宽松。 */
    private static final long DELETE_SQL_WINDOW_MILLIS = 24L * 60 * 60 * 1000;
    /** 正文对得上时允许的时间差。 */
    private static final long DELETE_BODY_WINDOW_MILLIS = 10L * 60 * 1000;
    /** 正文对不上时只认「刚到的这条」：2.5 分钟以内最近的一行。 */
    private static final long DELETE_TIME_ONLY_WINDOW_MILLIS = 150L * 1000;
    /** 短信应用可能还没入库，最多再试 6 次、每次隔 300ms。 */
    private static final int DELETE_RETRY_LIMIT = 6;
    private static final long DELETE_RETRY_DELAY_MILLIS = 300L;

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
    private boolean replaceReceiverRegistered = false;
    private boolean webViewObserverInstalled = false;
    private boolean smsReceiverRegistered = false;
    private boolean deleteSmsRegistered = false;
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
    private volatile HookTriggerIndex triggerIndex = HookTriggerIndex.EMPTY;
    /**
     * 上面那份触发索引的子集：只含**指向具体 App** 的规则（目标不是通用浏览器）。
     *
     * 只服务「应用开自己的网页容器」这一条路：那里只有「用户想直接去某个 App」才算接管理由。
     * 拿全量索引去判会把浏览器兜底也算命中，微信里每个网页都会被弹出去。
     */
    private volatile HookTriggerIndex appTriggerIndex = HookTriggerIndex.EMPTY;
    private volatile boolean triggerMatchAll = true;
    private boolean triggerReceiverRegistered = false;
    /** 上一次装载的触发索引指纹：内容没变就不重新编译几十条正则。 */
    private volatile long triggerFingerprint = 0L;
    private volatile boolean triggerIndexLoaded = false;

    /**
     * 点链接拦截：App 同步下来的开关与拦截名单。
     *
     * 没收到过配置就是「关 + 空名单」，也就是一律不拦——system_server 重启后 hook 内存为空，
     * 在 App 冷启动把配置补回来之前，宁可这个功能暂时不生效，也不能凭默认值去改别人的跳转。
     */
    private volatile boolean linkInterceptEnabled = false;
    private volatile Set<String> linkInterceptPackages = java.util.Collections.emptySet();
    /**
     * 「按应用排除」：包名 → 域名/关键词。只在点链接拦截里生效，复制那条路不看它。
     * 和名单一样由 App 推送（[LinkInterceptSync]），没收到过就是空表 = 什么都不排除。
     */
    private volatile Map<String, List<String>> linkInterceptExclusions = java.util.Collections.emptyMap();
    private boolean linkInterceptReceiverRegistered = false;
    private volatile boolean linkHookInstalled = false;

    /**
     * 焦点输入框探针。
     *
     * 用户不要无障碍服务（会掉线，掉线了也察觉不到），所以「现在焦点在哪个输入框」这件事
     * 改从 `InputMethodManagerService` 的输入会话回调里拿：它每次焦点变化都会带着那个框的
     * `EditorInfo` 调过来，我们只顺手存一份，判断逻辑全在 [io.github.hypercopy.sms.CodeFieldPolicy]。
     *
     * `focusInputType` 用 -1 表示「从没收到过」，与 `InputType.TYPE_NULL`(0) 的
     * 「明确没有输入框」区分开——前者退回旧行为，后者才跳过填入。
     */
    private volatile int focusInputType = -1;
    private volatile String focusHint = null;
    private volatile int focusFieldId = 0;
    private volatile String focusImeOptions = null;
    private volatile long focusAt = 0L;
    private volatile boolean editorProbeInstalled = false;
    /** 焦点信息多久算过期：超过这个时间没再收到回调，就当作「不知道」。 */
    private static final long FOCUS_FRESH_MILLIS = 15000L;
    /**
     * 字符间隔的上限。
     *
     * 6 位码按 200ms 走要 1.2 秒，已经接近有序广播的等待窗口；再长就把「填入」拖成
     * 「用户以为没反应」。真遇到要更慢的框，宁可让用户点通知上的「填入」手动来。
     */
    private static final int MAX_CHAR_DELAY_MILLIS = 200;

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
    }

    @Override
    public void onSystemServerStarting(@NonNull SystemServerStartingParam param) {
        installClipboardHooksWithRetry(param.getClassLoader(), "onSystemServerStarting", 0);
        // 点链接拦截和剪贴板是两条独立的链：剪贴板那边装不上（比如类还没就绪）不该连累它
        installLinkInterceptorWithRetry(param.getClassLoader(), "onSystemServerStarting", 0);
        // 焦点探针同理：装不上只是退回「盲填」，不影响其它链路
        installEditorProbeWithRetry(param.getClassLoader(), "onSystemServerStarting", 0);
    }

    /**
     * 被 hook 的应用进程（不是 system_server）加载完时的入口：给 WebView 装一个观察者。
     *
     * 为什么需要它：`ActivityTaskManagerService.startActivity` 只看得到「要跳出去」的那一下。
     * 微信里点公众号文章、QQ 里点商品卡片，很多是在同进程的 WebView 里换页面，根本不走
     * startActivity，system_server 那边一无所知。要在 App 自己的进程里装 hook 才看得见。
     *
     * 判不判的依据是随包内置的分享域名表（[WebViewLinkPolicy]），不读任何配置——
     * 这个进程读不到我们的规则配置（LSPosed 的远程 prefs 只对 system_server 放行），
     * 与其去猜一个读不到的名单，不如只截「本来就是要跳 App」的那批域名。
     *
     * 前置条件：用户把这个应用加进 LSPosed 作用域。没加就根本不会走到这里。
     */
    @Override
    public void onPackageLoaded(@NonNull PackageLoadedParam param) {
        try {
            String packageName = param.getPackageName();
            if (packageName == null || Config.APPLICATION_ID.equals(packageName)) return;
            // 推迟一点再装：这个回调发生在应用冷启动的早期，装 hook 不该抢在首屏前面
            new Handler(Looper.getMainLooper()).postDelayed(
                () -> installWebViewObserver(packageName),
                WEBVIEW_OBSERVER_DELAY_MILLIS
            );
        } catch (Throwable throwable) {
            logWarn("webview observer setup failed", throwable);
        }
    }

    private void installWebViewObserver(String packageName) {
        if (webViewObserverInstalled) return;
        try {
            Class<?> webViewClass = Class.forName(WEBVIEW_CLASS, false, classLoaderOf());
            int hookedCount = 0;
            for (Method method : webViewClass.getDeclaredMethods()) {
                if (!"loadUrl".equals(method.getName())) continue;
                Class<?>[] parameterTypes = method.getParameterTypes();
                if (parameterTypes.length == 0 || parameterTypes[0] != String.class) continue;
                // 只认 loadUrl(String) 与 loadUrl(String, Map)：其余重载（byte[] 之类）不是网页地址
                if (parameterTypes.length > 2) continue;
                method.setAccessible(true);
                logDebug("hook WebView method: " + method.toGenericString());
                hook(method).setId("hypercopy_webview_" + method.toGenericString()).intercept(chain -> {
                    String url = null;
                    try {
                        Object raw = chain.getArgs().get(0);
                        if (raw instanceof String) url = (String) raw;
                    } catch (Throwable ignored) {
                    }
                    if (!io.github.hypercopy.link.WebViewLinkPolicy.INSTANCE.shouldTakeOver(url)) {
                        return chain.proceed();
                    }
                    openInterceptPage(packageName, url);
                    // 不往下走：原来的 loadUrl 会把页面装进 App 自己的 WebView，
                    // 用户会看到「链接在微信里打开了一半，又跳到目标 App」，两边都动过
                    return null;
                });
                hookedCount++;
            }
            webViewObserverInstalled = hookedCount > 0;
            logDebug("webview observer installed for " + packageName + ": " + hookedCount);
        } catch (Throwable throwable) {
            logWarn("install webview observer failed for " + packageName, throwable);
        }
    }

    /** 这个进程里 `WebView` 由 boot classloader 加载，用哪个 loader 都能拿到同一个 Class。 */
    private ClassLoader classLoaderOf() {
        ClassLoader loader = HookEntry.class.getClassLoader();
        return loader != null ? loader : ClassLoader.getSystemClassLoader();
    }

    /** 把这一跳交给透明页，走和「点链接」完全相同的处理链路。 */
    private void openInterceptPage(String callerPackage, String url) {
        try {
            Context context = hostAppContext();
            if (context == null) return;
            Intent redirect = new Intent(Intent.ACTION_VIEW);
            redirect.setClassName(Config.APPLICATION_ID, LINK_INTERCEPT_ACTIVITY_CLASS);
            redirect.putExtra(Config.EXTRA_LINK_INTERCEPT_URL, url);
            redirect.putExtra(Config.EXTRA_LINK_INTERCEPT_CALLER, callerPackage);
            redirect.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(redirect);
            logDebug("webview redirect: caller=" + callerPackage + ", url=" + url);
        } catch (Throwable throwable) {
            logWarn("webview redirect failed", throwable);
        }
    }

    /** 被 hook 的应用进程里拿自己的 Context（反射那套统一在 HookAppContext，这里只做转手）。 */
    private static Context hostAppContext() {
        return HookAppContext.current();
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

    /**
     * 这次复制有没有被标成「敏感内容」。
     *
     * Android 13 起 `ClipDescription.getExtras()` 里带 `android.content.extra.IS_SENSITIVE`，
     * 密码管理器、部分安全键盘都会打这个标。取不到（老系统、没 extras）就当不敏感，
     * 不能因为读不到标记把功能关掉。
     */
    private static boolean isSensitiveClip(ClipData clipData) {
        try {
            ClipDescription description = clipData.getDescription();
            if (description == null) return false;
            android.os.PersistableBundle extras = description.getExtras();
            if (extras == null) return false;
            return extras.getBoolean(Config.EXTRA_CLIP_IS_SENSITIVE, false);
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
                        // minSdk 33：clearPrimaryClip() 从 API 28 就有，旧兜底分支恒不可达
                        clipboard.clearPrimaryClip();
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
            registerLinkInterceptReceiver(context);
            // 验证码链路：短信监听 + 写剪贴板 + 注入按键，都挂在系统进程里，不需要 App 侧额外权限
            registerSmsReceiver(context);
            registerDeleteSmsReceiver(context);
            registerWriteClipboardReceiver(context);
            registerInjectTextReceiver(context);
            registerReplaceReceiver(context);
            return true;
        } catch (Throwable throwable) {
            logWarn("register clipboard clear receiver failed, attempt=" + attempt, throwable);
            return false;
        }
    }

    /**
     * 应用内点链接拦截：hook `ActivityTaskManagerService` 里所有带 Intent 的 `startActivity*`。
     *
     * 为什么挂在 ATMS 而不是各 App 自己：应用内点链接最终都会走到 `startActivity`，
     * 这里是唯一一处能同时覆盖「任何 App、任何写法」的入口；缺点是每一跳都要过一遍我们的判定，
     * 所以回调里只做极轻的判断（开关 → 是不是网页链接 → 谁发的），其余全交给 [LinkInterceptPolicy]。
     */
    private void installLinkInterceptorWithRetry(ClassLoader classLoader, String source, int attempt) {
        if (linkHookInstalled) return;
        if (installLinkInterceptor(classLoader, source + ", attempt=" + attempt)) return;
        if (attempt >= LINK_HOOK_RETRY_LIMIT) {
            logDebug("give up installing link interceptor after " + attempt + " attempts, source=" + source);
            return;
        }
        new Handler(Looper.getMainLooper()).postDelayed(
            () -> installLinkInterceptorWithRetry(classLoader, source, attempt + 1),
            INSTALL_RETRY_DELAY_MILLIS
        );
    }

    private boolean installLinkInterceptor(ClassLoader classLoader, String source) {
        if (linkHookInstalled) return true;
        try {
            Class<?> atmsClass = Class.forName(ATMS_CLASS, false, classLoader);
            int hookedCount = 0;
            for (Method method : atmsClass.getDeclaredMethods()) {
                if (!method.getName().startsWith("startActivity")) continue;
                int intentIndex = indexOfIntentArgument(method);
                if (intentIndex < 0) continue;
                method.setAccessible(true);
                logDebug("hook ATMS method: " + method.toGenericString());
                hook(method).setId("hypercopy_link_" + method.toGenericString()).intercept(chain -> {
                    if (!linkInterceptEnabled) return chain.proceed();
                    Object[] args = chain.getArgs().toArray();
                    if (intentIndex >= args.length) return chain.proceed();
                    Object raw = args[intentIndex];
                    if (!(raw instanceof Intent)) return chain.proceed();
                    Intent redirect = null;
                    try {
                        redirect = buildLinkRedirectIntent(resolveContext(chain.getThisObject()), (Intent) raw);
                    } catch (Throwable throwable) {
                        logWarn("link intercept decision failed", throwable);
                    }
                    if (redirect == null) return chain.proceed();
                    // 不把改道塞回调用方的参数：那条路上任何一次启动失败都会原样抛回第三方
                    // App，表现为「点了链接，App 直接闪退」（微信真机上就是这么挂的）。
                    // 改成我们自己起，起不来就退回原调用——最坏是没接管，绝不会让别人的 App 崩。
                    if (launchRedirect(resolveContext(chain.getThisObject()), redirect)) {
                        return defaultReturn(method.getReturnType());
                    }
                    return chain.proceed();
                });
                hookedCount++;
            }
            if (hookedCount == 0) {
                logDebug("ATMS startActivity not ready, source=" + source);
                return false;
            }
            linkHookInstalled = true;
            logDebug("ATMS link interceptor installed: " + hookedCount + ", source=" + source);
            // 配置接收器不挂在剪贴板链上：剪贴板那边装不上时，这条功能仍然要能被开关打开/关掉，
            // 否则用户看到的是「开关生效了但其实永远不拦」（hook 里那份配置还是空）
            Context systemContext = findSystemContext();
            if (systemContext != null) registerLinkInterceptReceiver(systemContext);
            else logDebug("system context unavailable, link intercept config receiver deferred");
            return true;
        } catch (ClassNotFoundException throwable) {
            logDebug("ActivityTaskManagerService not ready, source=" + source);
            return false;
        } catch (Throwable throwable) {
            logError("Failed to hook ActivityTaskManagerService", throwable);
            return false;
        }
    }

    /**
     * 装焦点输入框探针：hook `InputMethodManagerService` 里所有带 `EditorInfo` 的 `startInput*`。
     *
     * 为什么不 hook `InputConnection`：那要进目标 App 进程，作用域得铺到所有应用；
     * 而输入法服务就在 system_server 里，我们本来就在这个进程，只多挂几个方法。
     * 拿到的只是「焦点变了、新的框长这样」这一个事实，判断交给纯函数 [io.github.hypercopy.sms.CodeFieldPolicy]。
     */
    private void installEditorProbeWithRetry(ClassLoader classLoader, String source, int attempt) {
        if (editorProbeInstalled) return;
        if (installEditorProbe(classLoader, source + ", attempt=" + attempt)) return;
        if (attempt >= LINK_HOOK_RETRY_LIMIT) {
            logDebug("give up installing editor probe after " + attempt + " attempts, source=" + source);
            return;
        }
        new Handler(Looper.getMainLooper()).postDelayed(
            () -> installEditorProbeWithRetry(classLoader, source, attempt + 1),
            INSTALL_RETRY_DELAY_MILLIS
        );
    }

    private boolean installEditorProbe(ClassLoader classLoader, String source) {
        if (editorProbeInstalled) return true;
        try {
            Class<?> immClass = Class.forName(IMMS_CLASS, false, classLoader);
            int hookedCount = 0;
            for (Method method : immClass.getDeclaredMethods()) {
                if (!method.getName().startsWith("startInput")) continue;
                int index = indexOfEditorInfoArgument(method);
                if (index < 0) continue;
                method.setAccessible(true);
                logDebug("hook InputMethodManagerService method: " + method.toGenericString());
                hook(method).setId("hypercopy_editor_" + method.toGenericString()).intercept(chain -> {
                    try {
                        Object[] args = chain.getArgs().toArray();
                        if (index < args.length && args[index] instanceof EditorInfo) {
                            rememberFocus((EditorInfo) args[index]);
                        }
                    } catch (Throwable throwable) {
                        logWarn("editor probe callback failed", throwable);
                    }
                    return chain.proceed();
                });
                hookedCount++;
            }
            if (hookedCount == 0) {
                logDebug("InputMethodManagerService.startInput not ready, source=" + source);
                return false;
            }
            editorProbeInstalled = true;
            logDebug("editor probe installed: " + hookedCount + ", source=" + source);
            return true;
        } catch (ClassNotFoundException throwable) {
            logDebug("InputMethodManagerService not ready, source=" + source);
            return false;
        } catch (Throwable throwable) {
            logError("Failed to hook InputMethodManagerService", throwable);
            return false;
        }
    }

    private static int indexOfEditorInfoArgument(Method method) {
        Class<?>[] parameterTypes = method.getParameterTypes();
        for (int index = 0; index < parameterTypes.length; index++) {
            if (EditorInfo.class.isAssignableFrom(parameterTypes[index])) return index;
        }
        return -1;
    }

    /**
     * 只留判定要用的四个值，`EditorInfo` 对象本身不留。
     *
     * 它是每次会话都会新建的短命对象，留引用既没用又多一份泄漏风险；真正需要的
     * 是「这个框是什么类型、提示语写了什么」，四个字段足够撑起全部判定。
     */
    private void rememberFocus(EditorInfo info) {
        try {
            focusInputType = info.inputType;
            focusHint = info.hintText == null ? null : info.hintText.toString();
            // fieldId 是 int（开发者自己设的 view id），0 表示没设，判定时当「没有线索」处理
            focusFieldId = info.fieldId;
            focusImeOptions = info.privateImeOptions;
            focusAt = SystemClock.uptimeMillis();
        } catch (Throwable throwable) {
            logWarn("remember focus failed", throwable);
        }
    }

    /**
     * 当前焦点输入框的类型。
     *
     * 返回 null 有两种情况，都按「不知道」处理：探针一次都没收到回调（老 ROM / 没装上），
     * 或者最后一条回调已经过了 15 秒（用户可能早就切走了，不能拿旧状态做决定）。
     */
    private io.github.hypercopy.sms.CodeFieldPolicy.Kind currentFocusKind() {
        if (focusInputType < 0) return null;
        if (SystemClock.uptimeMillis() - focusAt > FOCUS_FRESH_MILLIS) return null;
        return io.github.hypercopy.sms.CodeFieldPolicy.INSTANCE.kindOf(
            focusInputType,
            focusHint,
            focusFieldId == 0 ? null : String.valueOf(focusFieldId),
            focusImeOptions
        );
    }

    /** 第一个 `Intent` 形参的位置；没有就返回 -1（这个重载不关我们的事）。 */
    private static int indexOfIntentArgument(Method method) {
        Class<?>[] parameterTypes = method.getParameterTypes();
        for (int index = 0; index < parameterTypes.length; index++) {
            if (Intent.class.isAssignableFrom(parameterTypes[index])) return index;
        }
        return -1;
    }

    /**
     * 判定这条 `startActivity` 要不要改道；要改就返回我们的透明页 Intent，不要就返回 null。
     *
     * 这里只做取值与构造，所有「该不该拦」的口径都在 [LinkInterceptPolicy] 里，那边有单测。
     *
     * 取值有两种来源，对应两条完全不同的点链接路径：
     *
     * 1. `Intent.getData()` 有值——App 把链接扔给系统（`ACTION_VIEW`），交由外面挑谁来开；
     * 2. `getData()` 为空、组件指向 App 自己——它在开自己的网页容器，地址塞在 extras 里
     *    （微信点聊天里链接就是这样，1.4.0 之前这条路完全拦不到）。
     */
    private Intent buildLinkRedirectIntent(Context context, Intent intent) {
        if (context == null || intent == null) return null;
        // 便宜的闸门先走一遍：这条回调在**每一条** startActivity 上都会跑，
        // 后面「摊平 extras」那一步会真的去解包 Bundle，不能让它落在无关的应用上。
        // 判定口径不在这里定（都在 LinkInterceptPolicy 里），这只是同一组条件的提前短路。
        if (!linkInterceptEnabled) return null;
        Set<String> packages = linkInterceptPackages;
        if (packages.isEmpty()) return null;
        String callerPackage = callerPackageOf(context);
        if (callerPackage.isEmpty()
            || callerPackage.equals(Config.APPLICATION_ID)
            || !packages.contains(callerPackage)) {
            return null;
        }
        String action = intent.getAction();
        ComponentName component = intent.getComponent();
        String targetPackage = component == null ? null : component.getPackageName();
        android.net.Uri data = intent.getData();
        // 组件指向发起方自己 = 它在开自己的网页容器。这条路上 Intent 可能带 data（`ACTION_VIEW`
        // 指向自己的浏览器页），也可能什么都不带、地址只放在 extras 里（微信用的是后者）。
        boolean selfContainer = targetPackage != null
            && !callerPackage.isEmpty()
            && targetPackage.equals(callerPackage);

        String url;
        String scheme;
        if (data != null) {
            url = data.toString();
            scheme = data.getScheme();
        } else {
            // 没有 data 又不是「开自己的容器」：那更可能是分享、收藏、埋点，不该当成一次点链接
            if (!selfContainer) return null;
            Map<String, String> extras = stringExtrasOf(intent);
            List<Map<String, String>> nested = nestedStringExtrasOf(intent);
            url = HookExtraUrl.pickUrl(extras, nested);
            if (url == null) {
                // 最有价值的一条失败现场：说明这个 App 确实在开自己的容器，但我们没认出地址。
                // 带上 extras 键名（不带值）就能看出它是换了键名，还是把地址放进了内嵌 Bundle。
                probeLink(callerPackage, targetPackage, null, extras, LinkProbeVerdict.NO_URL);
                return null;
            }
            scheme = url.regionMatches(true, 0, "https:", 0, 6) ? "https" : "http";
        }
        if (url.length() > Config.CLIPBOARD_TEXT_MAX_LENGTH) {
            probeLink(callerPackage, targetPackage, null, null, LinkProbeVerdict.POLICY);
            return null;
        }
        // 「这个 App 里这条链接别管」：排除项比规则命中更贴近用户意图，先判掉，连粗筛都不用跑
        if (io.github.hypercopy.link.LinkInterceptExclusions.INSTANCE.excludedFor(
            linkInterceptExclusions, callerPackage, url)) {
            logDebug("link intercept skipped by exclusion: caller=" + callerPackage + ", url=" + url);
            probeLink(callerPackage, targetPackage, url, null, LinkProbeVerdict.EXCLUDED);
            return null;
        }
        // 有没有规则认得这条链接：hook 手里只有触发正则，够回答「认不认识」。
        // 自家的网页容器还多问一句「是不是去某个具体 App」，浏览器兜底不参与（见 LinkInterceptPolicy）。
        boolean triggerMatched = matchesAnyTrigger(url);
        boolean appTargetMatched = selfContainer && matchesAppTrigger(url);
        boolean intercept = io.github.hypercopy.link.LinkInterceptPolicy.INSTANCE.shouldIntercept(
            linkInterceptEnabled,
            linkInterceptPackages,
            callerPackage,
            Config.APPLICATION_ID,
            action,
            scheme,
            targetPackage,
            url,
            triggerMatched,
            selfContainer,
            appTargetMatched,
            // 排除项在上面已经先判过了（连粗筛都没跑），这里传 false
            false
        );
        if (!intercept) {
            probeLink(
                callerPackage,
                targetPackage,
                url,
                null,
                !triggerMatched
                    ? LinkProbeVerdict.NO_RULE
                    : (selfContainer && !appTargetMatched
                        ? LinkProbeVerdict.BROWSER_ONLY
                        : LinkProbeVerdict.POLICY)
            );
            return null;
        }
        Intent redirect = new Intent(Intent.ACTION_VIEW);
        redirect.setClassName(Config.APPLICATION_ID, LINK_INTERCEPT_ACTIVITY_CLASS);
        redirect.putExtra(Config.EXTRA_LINK_INTERCEPT_URL, url);
        redirect.putExtra(Config.EXTRA_LINK_INTERCEPT_CALLER, callerPackage);
        // 原来那条是怎么进 task 的，改道后的这一跳就怎么进：调用方是 Activity 时并进它的 task，
        // 不额外起一个新任务，透明页一闪即走；原来是 NEW_TASK 的（服务、通知）也照原样带上。
        if ((intent.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0) {
            redirect.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        logDebug("link intercepted: caller=" + callerPackage + ", url=" + url
            + ", selfContainer=" + selfContainer);
        return redirect;
    }

    /**
     * 把 Intent 里「键 → 字符串值」的 extras 摊平。
     *
     * 先按已知键名直接取（`rawUrl` / `url` …），再扫其余键、最多 [MAX_LINK_EXTRA_KEYS] 个：
     * 只取字符串、只取前若干个，这个方法在每条「应用开自己容器」的 startActivity 上都会跑，
     * 没必要为了几个 Bitmap、Parcelable 把整个 Bundle 拆到底。
     */
    private java.util.Map<String, String> stringExtrasOf(Intent intent) {
        java.util.Map<String, String> values = new java.util.LinkedHashMap<>();
        android.os.Bundle extras;
        try {
            extras = intent.getExtras();
        } catch (Throwable throwable) {
            return values;
        }
        if (extras == null) return values;
        // 已知键名先取：extras 里键一多，靠遍历顺序去撞很可能正好错过真正那个
        for (String key : HookExtraUrl.PREFERRED_KEYS) {
            try {
                String value = extras.getString(key);
                if (value != null) values.put(key, value);
            } catch (Throwable ignored) {
            }
        }
        try {
            for (String key : extras.keySet()) {
                if (values.size() >= MAX_LINK_EXTRA_KEYS) break;
                if (values.containsKey(key)) continue;
                Object value;
                try {
                    value = extras.get(key);
                } catch (Throwable ignored) {
                    continue;
                }
                if (value instanceof String) values.put(key, (String) value);
            }
        } catch (Throwable throwable) {
            logWarn("read link extras failed", throwable);
        }
        return values;
    }

    /**
     * 再摊平一层内嵌 Bundle。
     *
     * 有些客户端不把地址平铺在 Intent extras 里，而是 `putExtra(name, bundle)`。
     * 只扫顶层等于完全不认这种写法，而表现和「没拿到地址」一模一样。
     * 上限同样是「最多几个 Bundle、每个几项」：这条路在每条「开自己容器」的 startActivity 上都会跑。
     */
    private List<Map<String, String>> nestedStringExtrasOf(Intent intent) {
        List<Map<String, String>> bundles = new ArrayList<>();
        android.os.Bundle extras;
        try {
            extras = intent.getExtras();
        } catch (Throwable throwable) {
            return bundles;
        }
        if (extras == null) return bundles;
        try {
            for (String key : extras.keySet()) {
                if (bundles.size() >= MAX_NESTED_BUNDLES) break;
                Object value;
                try {
                    value = extras.get(key);
                } catch (Throwable ignored) {
                    continue;
                }
                if (!(value instanceof android.os.Bundle)) continue;
                android.os.Bundle bundle = (android.os.Bundle) value;
                Map<String, String> flat = new java.util.LinkedHashMap<>();
                try {
                    for (String innerKey : bundle.keySet()) {
                        if (flat.size() >= MAX_LINK_EXTRA_KEYS) break;
                        Object inner;
                        try {
                            inner = bundle.get(innerKey);
                        } catch (Throwable ignored) {
                            continue;
                        }
                        if (inner instanceof String) flat.put(innerKey, (String) inner);
                    }
                } catch (Throwable ignored) {
                }
                if (!flat.isEmpty()) bundles.add(flat);
            }
        } catch (Throwable throwable) {
            logWarn("read nested link extras failed", throwable);
        }
        return bundles;
    }

    /**
     * 由我们自己把透明页起起来，而不是改调用方的 Intent 参数。
     *
     * 改参数的做法把「启动失败」的后果留给了第三方 App：ATMS 抛什么，它就在
     * `startActivity` 里接住什么，未捕获就是闪退。这里自己起，失败只是「没接管」。
     *
     * NEW_TASK 是必须的：system_server 不是 Activity，没这个标志系统直接拒。
     * 透明页本身 `noHistory` + 独立 taskAffinity，一闪即走，不会留在最近任务里。
     */
    private boolean launchRedirect(Context context, Intent redirect) {
        if (context == null || redirect == null) return false;
        Intent copy = new Intent(redirect).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivityAsUserCompat(context, copy);
            probeRedirectLaunched(redirect);
            return true;
        } catch (Throwable throwable) {
            logWarn("link redirect launch failed", throwable);
            // 异常类型和消息是关键线索：SecurityException / ActivityNotFound / 后台启动被拦，
            // 三种原因的修法完全不同；`Permission Denial: ...` 那半句才是真正的原因。
            probeLink(
                redirect.getStringExtra(Config.EXTRA_LINK_INTERCEPT_CALLER),
                null,
                redirect.getStringExtra(Config.EXTRA_LINK_INTERCEPT_URL),
                java.util.Collections.singletonMap(describeThrowable(throwable), ""),
                LinkProbeVerdict.LAUNCH_FAILED
            );
            // 系统进程被拒不代表应用进程也被拒：让 App 自己再起一次，两条路都留痕
            requestAppLaunch(context, redirect);
            return false;
        }
    }

    /**
     * 以「发起方所在的用户」启动透明页。
     *
     * `startActivityAsUser` 和 `UserHandle` 的取用户方法都是 SystemApi，编译用的公开 SDK 里没有，
     * 只能反射；反射不成就退回普通 `startActivity`（单用户机器上等价）。
     * 分身场景不能直接用 system 上下文那句：那会开在用户 0，而发起方在 999，用户看到的是空白。
     */
    private static void startActivityAsUserCompat(Context context, Intent intent) throws Throwable {
        java.lang.reflect.Method startAsUser = null;
        Object user = null;
        try {
            Class<?> userHandle = Class.forName("android.os.UserHandle");
            user = userHandle.getMethod("getUserHandleForUid", int.class).invoke(null, Binder.getCallingUid());
            startAsUser = Context.class.getMethod("startActivityAsUser", Intent.class, userHandle);
        } catch (Throwable ignored) {
            // 拿不到 SystemApi 就当单用户处理，下面退回普通启动
        }
        if (startAsUser == null || user == null) {
            context.startActivity(intent);
            return;
        }
        try {
            startAsUser.invoke(context, intent, user);
        } catch (java.lang.reflect.InvocationTargetException invocation) {
            // 反射会把真正的异常包一层：解开再抛，否则日志里全是 InvocationTargetException
            throw invocation.getCause() == null ? invocation : invocation.getCause();
        }
    }

    /** 退回让 App 进程起透明页；广播本身失败就只在日志里留一条，用户侧什么都不变。 */
    private void requestAppLaunch(Context context, Intent redirect) {
        try {
            Intent retry = new Intent(Config.ACTION_LINK_INTERCEPT_RETRY);
            retry.setPackage(Config.APPLICATION_ID);
            retry.putExtra(Config.EXTRA_LINK_INTERCEPT_URL, redirect.getStringExtra(Config.EXTRA_LINK_INTERCEPT_URL));
            retry.putExtra(Config.EXTRA_LINK_INTERCEPT_CALLER, redirect.getStringExtra(Config.EXTRA_LINK_INTERCEPT_CALLER));
            retry.addFlags(Intent.FLAG_RECEIVER_FOREGROUND | Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
            context.sendBroadcast(retry);
        } catch (Throwable throwable) {
            logWarn("ask app to launch redirect failed", throwable);
        }
    }

    /** 「异常名: 消息」，截到 160 字：诊断页一行放得下，又够看清 Permission Denial 的原文。 */
    private static String describeThrowable(Throwable throwable) {
        String message = throwable.getMessage();
        String text = throwable.getClass().getSimpleName()
            + (message == null || message.isEmpty() ? "" : ": " + message);
        return text.length() > 160 ? text.substring(0, 159) + "…" : text;
    }

    /** 接管真的成了：这一刻才写「已接管」。 */
    private void probeRedirectLaunched(Intent redirect) {
        probeLink(
            redirect.getStringExtra(Config.EXTRA_LINK_INTERCEPT_CALLER),
            null,
            redirect.getStringExtra(Config.EXTRA_LINK_INTERCEPT_URL),
            null,
            LinkProbeVerdict.OK
        );
    }

    /**
     * 吞掉这次调用时要还给调用方的返回值。
     *
     * 返回类型对不上比不接管更糟：`startActivityAsUser` 返回 int，塞 null 过去调用方
     * 拆箱就 NPE，等于换个地方再崩一次。0 是 `START_SUCCESS`。
     */
    private static Object defaultReturn(Class<?> returnType) {
        if (returnType == null || returnType == void.class || returnType == Void.class) return null;
        if (returnType == int.class || returnType == Integer.class) return 0;
        if (returnType == boolean.class || returnType == Boolean.class) return Boolean.TRUE;
        if (returnType == long.class || returnType == Long.class) return 0L;
        return null;
    }

    /**
     * 把这次判定推给 App，落进诊断页的「点链接」卡片。
     *
     * 只放在「已经确认是名单里的应用」之后：剪贴板、通知那些每条都跑的路径不能有这条广播。
     * 判定本身已经完成，广播失败绝不能影响放行/改道的结果，所以整段吞异常。
     */
    private void probeLink(
        String callerPackage,
        String targetPackage,
        String url,
        Map<String, String> extras,
        String verdict
    ) {
        try {
            Context app = resolveContext(null);
            if (app == null) return;
            Intent probe = new Intent(Config.ACTION_LINK_PROBE);
            probe.setPackage(Config.APPLICATION_ID);
            probe.putExtra(Config.EXTRA_LINK_PROBE_VERDICT, verdict);
            probe.putExtra(Config.EXTRA_LINK_PROBE_CALLER, callerPackage);
            if (targetPackage != null) probe.putExtra(Config.EXTRA_LINK_PROBE_TARGET, targetPackage);
            if (url != null) {
                probe.putExtra(Config.EXTRA_LINK_PROBE_URL, url.length() > 256 ? url.substring(0, 256) : url);
                probe.putExtra(Config.EXTRA_LINK_PROBE_HOST, hostOf(url));
            }
            if (extras != null && !extras.isEmpty()) {
                probe.putExtra(Config.EXTRA_LINK_PROBE_KEYS, joinKeys(extras.keySet()));
            }
            probe.addFlags(Intent.FLAG_RECEIVER_FOREGROUND | Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
            app.sendBroadcast(probe);
        } catch (Throwable throwable) {
            logWarn("link probe broadcast failed", throwable);
        }
    }

    /** extras 键名拼一串：只看键不看值，既不泄露内容，又足以判断「它换了哪个键」。 */
    private static String joinKeys(Set<String> keys) {
        StringBuilder builder = new StringBuilder();
        int count = 0;
        for (String key : keys) {
            if (count >= MAX_PROBE_KEYS) {
                builder.append(",…");
                break;
            }
            if (count > 0) builder.append(',');
            builder.append(key);
            count++;
        }
        return builder.toString();
    }

    /** 只取站点，不取整条路径：诊断页显示用，也顺手省掉长 URL。 */
    private static String hostOf(String url) {
        try {
            int start = url.indexOf("://");
            String rest = start >= 0 ? url.substring(start + 3) : url;
            int slash = rest.indexOf('/');
            String host = slash >= 0 ? rest.substring(0, slash) : rest;
            int at = host.indexOf('@');
            if (at >= 0) host = host.substring(at + 1);
            return host.length() > 80 ? host.substring(0, 80) : host;
        } catch (Throwable ignored) {
            return "";
        }
    }

    /** 发起这次 startActivity 的包名；取不到（uid 查不出包名）就返回空串，判定会因此放弃拦截。 */
    private static String callerPackageOf(Context context) {
        try {
            int uid = Binder.getCallingUid();
            String[] packages = packagesForUid(context, uid);
            if (packages != null && packages.length > 0 && packages[0] != null) return packages[0];
        } catch (Throwable ignored) {
        }
        return "";
    }

    /**
     * 这条链接有没有被某条规则的触发条件认出来。
     *
     * 和剪贴板那边的 [shouldForwardText] 不同：那里「规则没写触发条件」算全放行（宁可多唤醒），
     * 这里必须**真的有正则命中**——否则等于「所有网页链接都拦」，那不是一个该默认发生的事。
     */
    private boolean matchesAnyTrigger(String value) {
        return triggerIndex.matches(value);
    }

    /**
     * 这条链接有没有被「指向具体 App」的规则认出来。
     *
     * 只给「应用开自己的网页容器」用：那里必须区分「用户要直接去某个 App」（GitHub、淘宝）
     * 和「只是被浏览器兜底规则认领」。后者接管等于把应用里每个网页都弹出去。
     */
    private boolean matchesAppTrigger(String value) {
        return appTriggerIndex.matches(value);
    }

    /**
     * 跳转成功后，把剪贴板里那条带跟踪参数的链接换成洗过的版本。
     *
     * 为什么要在 system_server 里做：App 在后台既读不到剪贴板也写不进去（Android 10+），
     * 而这里本来就有 ClipboardManager，比对内容、写回干净版都不用额外权限。
     *
     * 比对和清空那条一个口径：剪贴板已经不是这次触发的那段文本了（中间来了验证码、
     * 或者用户又复制了别的），就一个字都不动——那不是我们该改的东西。
     */
    private boolean registerReplaceReceiver(Context context) {
        if (replaceReceiverRegistered) return true;
        try {
            IntentFilter filter = new IntentFilter(Config.ACTION_REPLACE_CLIPBOARD);
            context.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context ctx, Intent intent) {
                    if (!Config.ACTION_REPLACE_CLIPBOARD.equals(intent.getAction())) return;
                    try {
                        String replacement = intent.getStringExtra(Config.EXTRA_CLIPBOARD_REPLACE_TEXT);
                        if (replacement == null || replacement.trim().isEmpty()) {
                            setResultCode(Activity.RESULT_CANCELED);
                            return;
                        }
                        String expected = intent.getStringExtra(Config.EXTRA_CLIPBOARD_EXPECTED_TEXT);
                        ClipboardManager clipboard = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
                        if (clipboard == null) {
                            setResultCode(Activity.RESULT_CANCELED);
                            return;
                        }
                        if (expected != null && !expected.trim().isEmpty()) {
                            String current = readClipboardText(clipboard, ctx);
                            if (current != null && !current.trim().equals(expected.trim())) {
                                // 剪贴板已经换人了：写回等于覆盖用户后来又复制的内容
                                setResultCode(Activity.RESULT_CANCELED);
                                logDebug("clipboard changed since jump, skip clean replace");
                                return;
                            }
                        }
                        // 标签带自家前缀：这次写入不会再被当成一次「用户复制」回流到 App
                        clipboard.setPrimaryClip(ClipData.newPlainText(Config.CLIP_LABEL_CLEAN, replacement));
                        setResultCode(Activity.RESULT_OK);
                        logDebug("clipboard replaced with cleaned link in system_server");
                    } catch (Throwable throwable) {
                        setResultCode(Activity.RESULT_CANCELED);
                        logWarn("replace clipboard in system_server failed", throwable);
                    }
                }
            }, filter, Config.PERMISSION_CLEAR_CLIPBOARD, null, Context.RECEIVER_EXPORTED);
            replaceReceiverRegistered = true;
            logDebug("clipboard replace receiver registered");
            return true;
        } catch (Throwable throwable) {
            logWarn("register clipboard replace receiver failed", throwable);
            return false;
        }
    }

    /** 接收 App 同步下来的「点链接拦截」开关与应用名单。 */
    private void registerLinkInterceptReceiver(Context context) {
        if (linkInterceptReceiverRegistered) return;
        try {
            IntentFilter filter = new IntentFilter(Config.ACTION_SYNC_LINK_INTERCEPT);
            context.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context ctx, Intent intent) {
                    if (!Config.ACTION_SYNC_LINK_INTERCEPT.equals(intent.getAction())) return;
                    java.util.ArrayList<String> packages =
                        intent.getStringArrayListExtra(Config.EXTRA_LINK_INTERCEPT_PACKAGES);
                    Set<String> updated = packages == null
                        ? java.util.Collections.<String>emptySet()
                        : new HashSet<>(packages);
                    linkInterceptPackages = updated;
                    linkInterceptExclusions = io.github.hypercopy.link.LinkInterceptExclusions.INSTANCE.inflate(
                        intent.getStringArrayListExtra(Config.EXTRA_LINK_INTERCEPT_EXCLUSIONS));
                    linkInterceptEnabled = intent.getBooleanExtra(Config.EXTRA_LINK_INTERCEPT_ENABLED, false);
                    logDebug("link intercept synced: enabled=" + linkInterceptEnabled
                        + ", packages=" + updated.size()
                        + ", excluded=" + linkInterceptExclusions.size());
                }
            }, filter, Config.PERMISSION_SYNC_TRIGGERS, null, Context.RECEIVER_EXPORTED);
            linkInterceptReceiverRegistered = true;
            logDebug("link intercept receiver registered");
        } catch (Throwable throwable) {
            logWarn("register link intercept receiver failed", throwable);
        }
    }

    /** 注册触发索引同步接收器，让 App 把启用规则的触发正则推给 system_server。 */
    private void registerTriggerReceiver(Context context) {        if (triggerReceiverRegistered) return;
        try {
            IntentFilter filter = new IntentFilter(Config.ACTION_SYNC_TRIGGERS);
            context.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context ctx, Intent intent) {
                    if (!Config.ACTION_SYNC_TRIGGERS.equals(intent.getAction())) return;
                    java.util.ArrayList<String> rawPatterns = intent.getStringArrayListExtra(Config.EXTRA_TRIGGER_PATTERNS);
                    java.util.ArrayList<String> rawAppPatterns =
                        intent.getStringArrayListExtra(Config.EXTRA_APP_TRIGGER_PATTERNS);
                    boolean matchAll = intent.getBooleanExtra(Config.EXTRA_TRIGGER_MATCH_ALL, true);
                    // 同一份触发列表在「连续复制几次」时会被反复下发（App 每次冷启动都同步一遍）。
                    // 先算指纹，一样就直接返回，省掉几十次 Pattern.compile 和一条大合并正则的编译。
                    // 指纹要把「具体 App」那一份也算进去：规则只改了目标 App（浏览器 → GitHub）时，
                    // 触发正则一个字都没变，漏算就会让旧的索引一直停在「谁都不算具体」。
                    long fingerprint = fingerprintOf(rawPatterns, matchAll, rawAppPatterns);
                    if (triggerIndexLoaded && fingerprint == triggerFingerprint) {
                        logDebug("trigger index unchanged, reuse compiled patterns");
                        return;
                    }
                    HookTriggerIndex updated = HookTriggerIndex.compile(rawPatterns);
                    HookTriggerIndex updatedApp = HookTriggerIndex.compile(rawAppPatterns);
                    // 规则全空或一条都编译不出来时退回全量转发，宁可多唤醒也不漏跳
                    triggerMatchAll = updated.size == 0 || matchAll;
                    triggerIndex = updated;
                    appTriggerIndex = updatedApp;
                    triggerFingerprint = fingerprint;
                    triggerIndexLoaded = true;
                    logDebug("trigger index synced, patterns=" + updated.size
                        + ", appTarget=" + updatedApp.size
                        + ", matchAll=" + triggerMatchAll);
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
                        long timestamp = 0L;
                        for (Object pdu : pdus) {
                            if (!(pdu instanceof byte[])) continue;
                            android.telephony.SmsMessage message =
                                android.telephony.SmsMessage.createFromPdu((byte[]) pdu, format);
                            if (message == null) continue;
                            if (sender.isEmpty()) {
                                String address = message.getDisplayOriginatingAddress();
                                if (address != null) sender = address;
                            }
                            if (timestamp == 0L) timestamp = message.getTimestampMillis();
                            // 长短信被拆成多段，拼回去才是完整正文
                            String part = message.getDisplayMessageBody();
                            if (part != null) body.append(part);
                        }
                        if (body.length() == 0) return;
                        Intent out = new Intent(Config.ACTION_SMS_CODE_DETECTED)
                            .setComponent(new ComponentName(Config.APPLICATION_ID, SMS_BRIDGE_RECEIVER_CLASS))
                            .putExtra(Config.EXTRA_SMS_BODY, body.toString())
                            .putExtra(Config.EXTRA_SMS_SENDER, sender)
                            .putExtra(Config.EXTRA_SMS_DATE, timestamp)
                            // 卡槽只有系统进程问得到：App 侧没有读订户信息的权限，
                            // 让它自己去查会静默失败，不如在这里算好带过去
                            .putExtra(Config.EXTRA_SMS_SLOT, slotOf(extras));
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

    /**
     * 这条短信来自哪个卡槽；问不到返回 -1。
     *
     * `SMS_RECEIVED` 把卡槽对应的订户 id 放在 `subscription` 里，转到卡槽序号还得问
     * `SubscriptionManager`——这一步在 system_server 里没有权限问题，换成 App 侧就会静默失败。
     */
    private static int slotOf(android.os.Bundle extras) {
        if (extras == null) return -1;
        try {
            int subId = extras.getInt("subscription", -1);
            if (subId < 0) return -1;
            return SubscriptionManager.getSlotIndex(subId);
        } catch (Throwable throwable) {
            return -1;
        }
    }

    /**
     * 让 system_server 代删一条短信。
     *
     * 提取到验证码以后想把这条短信抹掉，普通应用没有写短信库的权限（WRITE_SMS 只给默认短信应用），
     * 只能借系统身份。
     *
     * 定位不能只用「号码 + `getTimestampMillis()`」：短信库里的 `date` 是**这条短信入库的时间**，
     * 而 `getTimestampMillis()` 是 PDU 里的短信中心时间（对应 `date_sent`），两者常差几秒，
     * `date = ?` 一条都命中不了——这正是「提取后删除短信」一直不生效的原因。
     * 现在改成：按号码和正文在时间窗内挑最像的那一行，先认正文，正文对不上再退回时间最近，
     * 命中后按 `_id` 精确删**一行**。另外短信应用可能还没把它写进库，删不到就隔 300ms 再试。
     */
    private void registerDeleteSmsReceiver(Context context) {
        if (deleteSmsRegistered) return;
        try {
            IntentFilter filter = new IntentFilter(Config.ACTION_DELETE_SMS);
            context.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context ctx, Intent intent) {
                    if (!Config.ACTION_DELETE_SMS.equals(intent.getAction())) return;
                    String address = intent.getStringExtra(Config.EXTRA_SMS_ADDRESS);
                    long date = intent.getLongExtra(Config.EXTRA_SMS_DATE, 0L);
                    String body = intent.getStringExtra(Config.EXTRA_SMS_BODY);
                    if (address == null || address.isEmpty() || date <= 0L) {
                        setResultCode(Activity.RESULT_CANCELED);
                        return;
                    }
                    int rows = deleteSmsOnce(ctx.getContentResolver(), address, date, body);
                    if (rows > 0) {
                        setResultCode(Activity.RESULT_OK);
                        logDebug("delete sms rows=" + rows);
                        return;
                    }
                    setResultCode(Activity.RESULT_CANCELED);
                    retryDeleteSms(ctx.getContentResolver(), address, date, body, 1);
                }
            }, filter, Config.PERMISSION_DELETE_SMS, null, Context.RECEIVER_EXPORTED);
            deleteSmsRegistered = true;
            logDebug("delete sms receiver registered");
        } catch (Throwable throwable) {
            logWarn("register delete sms receiver failed", throwable);
        }
    }

    /** 短信应用晚一步才把它写进库，隔一会儿再看一次；几次都删不到就放弃，不无限重试。 */
    private void retryDeleteSms(
        ContentResolver resolver,
        String address,
        long date,
        String body,
        int attempt
    ) {
        if (attempt > DELETE_RETRY_LIMIT) {
            logDebug("delete sms gave up after retries, address=" + maskAddress(address));
            return;
        }
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            int rows = deleteSmsOnce(resolver, address, date, body);
            if (rows > 0) {
                logDebug("delete sms rows=" + rows + ", attempt=" + attempt);
                return;
            }
            retryDeleteSms(resolver, address, date, body, attempt + 1);
        }, DELETE_RETRY_DELAY_MILLIS);
    }

    /**
     * 找一行最像的短信并删除，返回删掉的行数（0 或 1）。
     *
     * 判据优先级：号码对得上 + 正文对得上 > 号码对得上 + 时间最近。
     * 正文相同是硬证据；正文对不上时只接受「时间差在 2.5 分钟内」的最新一行，
     * 避免把同一发送方早先的短信误删。
     */
    private int deleteSmsOnce(
        ContentResolver resolver,
        String address,
        long timestamp,
        String body
    ) {
        Cursor cursor = null;
        try {
            // 先在 SQL 上按时间圈一天，避免整表扫；号码格式各 ROM 写法不一，放到 Java 里归一后比
            cursor = resolver.query(
                Telephony.Sms.CONTENT_URI,
                new String[]{"_id", "address", "date", "date_sent", "body"},
                "date >= ? AND date <= ?",
                new String[]{
                    String.valueOf(timestamp - DELETE_SQL_WINDOW_MILLIS),
                    String.valueOf(timestamp + DELETE_SQL_WINDOW_MILLIS)
                },
                "date DESC"
            );
            if (cursor == null) return 0;
            int idIndex = cursor.getColumnIndex("_id");
            int addressIndex = cursor.getColumnIndex("address");
            int dateIndex = cursor.getColumnIndex("date");
            int dateSentIndex = cursor.getColumnIndex("date_sent");
            int bodyIndex = cursor.getColumnIndex("body");
            if (idIndex < 0 || addressIndex < 0 || dateIndex < 0) return 0;

            long bestId = -1L;
            long bestScore = Long.MAX_VALUE;
            while (cursor.moveToNext()) {
                String rowAddress = cursor.getString(addressIndex);
                if (!sameNumber(rowAddress, address)) continue;
                long rowDate = cursor.getLong(dateIndex);
                long rowDateSent = dateSentIndex >= 0 && !cursor.isNull(dateSentIndex)
                    ? cursor.getLong(dateSentIndex) : 0L;
                long distance = Math.abs(rowDate - timestamp);
                if (rowDateSent > 0) distance = Math.min(distance, Math.abs(rowDateSent - timestamp));
                String rowBody = bodyIndex >= 0 && !cursor.isNull(bodyIndex)
                    ? cursor.getString(bodyIndex) : null;
                boolean sameBody = body != null && !body.isEmpty() && sameText(rowBody, body);
                long window = sameBody ? DELETE_BODY_WINDOW_MILLIS : DELETE_TIME_ONLY_WINDOW_MILLIS;
                if (distance > window) continue;
                // 正文对得上的一律优先：给它加上「正文窗口」的惩罚分，保证排在纯时间匹配前面
                long score = sameBody ? distance : distance + DELETE_BODY_WINDOW_MILLIS;
                if (score < bestScore) {
                    bestScore = score;
                    bestId = cursor.getLong(idIndex);
                }
            }
            if (bestId < 0) return 0;
            return resolver.delete(
                ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, bestId), null, null);
        } catch (Throwable throwable) {
            logWarn("delete sms failed", throwable);
            return 0;
        } finally {
            if (cursor != null) {
                try {
                    cursor.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /** 号码只比数字，并容忍一侧多带了 86 前缀；太短的（少于 6 位）不走后缀放宽，免得误配。 */
    private static boolean sameNumber(String left, String right) {
        String a = digitsOf(left);
        String b = digitsOf(right);
        if (a.isEmpty() || b.isEmpty()) return false;
        if (a.equals(b)) return true;
        if (a.length() < 6 || b.length() < 6) return false;
        return a.endsWith(b) || b.endsWith(a);
    }

    private static String digitsOf(String value) {
        if (value == null) return "";
        StringBuilder digits = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c >= '0' && c <= '9') digits.append(c);
        }
        return digits.toString();
    }

    /** 正文只比可见内容：长短信拼接、不可见字符、换行都不该影响「是不是同一条」。 */
    private static boolean sameText(String left, String right) {
        return squash(left).equals(squash(right));
    }

    private static String squash(String value) {
        if (value == null) return "";
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) continue;
            out.append(c);
        }
        return out.toString();
    }

    private static String maskAddress(String address) {
        if (address == null || address.length() <= 4) return "****";
        return "****" + address.substring(address.length() - 4);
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
                    final int charDelay = intent.getIntExtra(Config.EXTRA_INJECT_CHAR_DELAY, 0);
                    final boolean submit = intent.getBooleanExtra(Config.EXTRA_INJECT_SUBMIT, false);
                    // 注入用的是同步等待模式，会一直阻塞到事件真正投递完成。
                    // 这里是 system_server 的主线程，卡住就直接变成系统级 ANR，所以挪到后台线程去等。
                    final BroadcastReceiver.PendingResult pending = goAsync();
                    injectHandler().post(new Runnable() {
                        @Override
                        public void run() {
                            boolean ok = false;
                            String reason = Config.INJECT_REASON_FAILED;
                            try {
                                // 延迟也睡在这条后台线程上，不占主线程
                                if (delay > 0) Thread.sleep(Math.min(delay, 5000));
                                String[] result = new String[]{Config.INJECT_REASON_FAILED};
                                ok = injectText(text, blocked, manual, charDelay, submit, result);
                                if (result[0] != null) reason = result[0];
                            } catch (Throwable throwable) {
                                logWarn("inject task failed", throwable);
                            }
                            try {
                                pending.setResultCode(ok ? Activity.RESULT_OK : Activity.RESULT_CANCELED);
                                // 原因走 resultData：App 侧据此在诊断里写清「这次为什么没填进去」，
                                // 不然用户看到的只有「没反应」
                                pending.setResultData(reason);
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
     *
     * @param blockedPackages 逗号分隔的包名，前台命中就跳过——用户在这些应用里不想被自动填。
     * @param manual 用户主动点了通知上的「填入」。这时短信前台和排除名单都不该拦他：
     *               前者只是「别把码打进短信搜索框」的自动策略，后者表达的也是「别自动填」，
     *               都不适用于一次明确的点击。
     * @param charDelay 字符之间的间隔毫秒数；有些框每收一位就校验一次，连着打会被吞掉大半。
     * @param submit 打完是否再按一次回车。只有确认是验证码框、且用户开了自动提交才会真按。
     * @param reasonOut 结果原因，回传给 App 侧做诊断展示。
     */
    private boolean injectText(String text, String blockedPackages, boolean manual,
                               int charDelay, boolean submit, String[] reasonOut) {
        if (text == null || text.isEmpty()) {
            reasonOut[0] = Config.INJECT_REASON_EMPTY;
            return false;
        }
        if (!manual && isSmsAppForeground()) {
            // 用户多半还停在短信界面看那条码，这时注入只会打进短信的搜索框
            logDebug("inject skipped: sms app is foreground");
            reasonOut[0] = Config.INJECT_REASON_SMS_FOREGROUND;
            return false;
        }
        if (!manual && isBlockedForeground(blockedPackages)) {
            logDebug("inject skipped: app is in block list");
            reasonOut[0] = Config.INJECT_REASON_BLOCKED_APP;
            return false;
        }
        // 焦点探针说「这个窗口根本没有可编辑的输入框」时就别敲了。探针没数据（null，
        // 老 ROM 或没装上）时照旧盲填——拿不到信息不等于没框，不能因此把功能关掉。
        io.github.hypercopy.sms.CodeFieldPolicy.Kind kind = currentFocusKind();
        if (kind != null && !io.github.hypercopy.sms.CodeFieldPolicy.INSTANCE.shouldFill(kind)) {
            logDebug("inject skipped: focus is not an editable field");
            reasonOut[0] = Config.INJECT_REASON_NO_FOCUS;
            return false;
        }
        try {
            KeyCharacterMap keyCharacterMap = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD);
            int mode = resolveInjectMode();
            int gap = Math.max(0, Math.min(charDelay, MAX_CHAR_DELAY_MILLIS));
            for (int i = 0; i < text.length(); i++) {
                KeyEvent[] raw = keyCharacterMap.getEvents(new char[]{text.charAt(i)});
                if (raw == null || raw.length == 0) {
                    logDebug("inject text: no key events for char at " + i);
                    continue;
                }
                if (!injectEvents(rebuildEvents(raw), mode)) {
                    logDebug("inject text: key rejected at " + i);
                    reasonOut[0] = Config.INJECT_REASON_FAILED;
                    return false;
                }
                // 间隔睡在注入专用线程上，不占 system_server 主线程
                if (gap > 0 && i < text.length() - 1) Thread.sleep(gap);
            }
            if (submit && kind != null && io.github.hypercopy.sms.CodeFieldPolicy.INSTANCE.shouldSubmit(kind)) {
                reasonOut[0] = injectEnter(mode) ? Config.INJECT_REASON_SUBMITTED : Config.INJECT_REASON_OK;
            } else {
                reasonOut[0] = Config.INJECT_REASON_OK;
            }
            return true;
        } catch (Throwable throwable) {
            logWarn("inject text failed", throwable);
            reasonOut[0] = Config.INJECT_REASON_FAILED;
            return false;
        }
    }

    /**
     * 打完再补一次回车。
     *
     * 只在「探针确认是数字/验证码框」且用户开了自动提交时才走这条路：
     * 在搜索框、聊天框里替用户按回车的后果，比多留一步让用户自己点严重得多。
     */
    private boolean injectEnter(int mode) {
        long now = SystemClock.uptimeMillis();
        return injectEvents(new KeyEvent[]{
            keyboardEvent(now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 0),
            keyboardEvent(now + 1, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, 0),
        }, mode);
    }

    /**
     * 把 `getEvents` 造出来的事件重造一遍。
     *
     * 它的 source 是 UNKNOWN，InputDispatcher 认不出是键盘输入，事件会被直接丢弃。
     * 每个事件的时间戳还必须错开：以前全用同一个 now，等于告诉系统「这些键是同时按下的」，
     * 应用侧只能自己消化，表现就是一格一格慢慢跳。
     */
    private static KeyEvent[] rebuildEvents(KeyEvent[] raw) {
        KeyEvent[] events = new KeyEvent[raw.length];
        long now = SystemClock.uptimeMillis();
        for (int i = 0; i < raw.length; i++) {
            KeyEvent source = raw[i];
            events[i] = keyboardEvent(now + i, source.getAction(), source.getKeyCode(), source.getMetaState());
        }
        return events;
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

    private static long fingerprintOf(
        java.util.List<String> rawPatterns,
        boolean matchAll,
        java.util.List<String> rawAppPatterns
    ) {
        long hash = fingerprintOf(rawPatterns, matchAll);
        if (rawAppPatterns != null) {
            for (String raw : rawAppPatterns) {
                hash = hash * 31L + (raw == null ? 0 : raw.hashCode());
            }
        }
        return hash;
    }

    /** 粗筛：没有一条触发正则命中就不必唤醒 App，直接丢掉本次剪贴板事件。 */
    private boolean shouldForwardText(String value) {
        if (triggerMatchAll) return true;
        HookTriggerIndex index = triggerIndex;
        // 索引空着（从没同步过、或规则全被删掉）时退回全量转发：宁可多唤醒一次，也别漏跳
        if (index.size == 0) return true;
        return index.matches(value);
    }

    private void sendTextIfNeeded(Context context, ClipData clipData, Object[] args, int callingUid) {
        if (context == null || clipData == null || clipData.getItemCount() == 0) return;
        // 自家写入不回流：验证码、历史里的链接、诊断报告、规则占位符都不算「用户复制」
        if (isSelfOriginatedClip(clipData)) return;
        // 打了「敏感内容」标记的复制（密码管理器普遍这么标）一律不碰：不进粗筛、不发广播、不留痕
        if (isSensitiveClip(clipData)) {
            logDebug("sensitive clip skipped");
            return;
        }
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
