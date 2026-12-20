package io.github.hypercopy.hook;

import android.app.Application;
import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileWriter;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 复制直达在 `com.xiaomi.aicr` 进程里到底走到哪一步。
 *
 * 这个模块的常规日志受设置里的日志级别管，现场排查时用户基本不会开；
 * 而复制直达失败时最难回答的问题恰恰是「hook 到底装上没有、装上了又被调用没有」——
 * A 端（HyperCopy App）跨进程读状态本身就可能读不到，拿不到就得干猜。
 *
 * 所以这里写两处，都只写不读、不参与任何决策：
 * <ul>
 *   <li>`Log.w`：级别够高，`logcat -s HyperCopy` 不依赖任何设置就能看见；</li>
 *   <li>aicr 自己的 `externalCacheDir/hypercopy_probe.log`：日志缓冲区会被刷掉，
 *       文件不会。有 root 就能 `cat`，路径是
 *       `/sdcard/Android/data/com.xiaomi.aicr/cache/hypercopy_probe.log`。</li>
 * </ul>
 *
 * 文件超过 64 KB 就整个删掉重来——这是个排查用的探针，不是账本。
 */
final class CopyDirectProbe {

    private static final String TAG = "HyperCopy";
    private static final String FILE_NAME = "hypercopy_probe.log";
    private static final long MAX_BYTES = 64L * 1024L;

    /** 探针要落盘就得有个 Context；同一进程里拿一次就够。 */
    private static volatile Context cachedContext;

    private CopyDirectProbe() {}

    static void mark(String line) {
        Log.w(TAG, "[copy-direct] " + line);
        try {
            Context context = context();
            if (context == null) return;
            File dir = context.getExternalCacheDir();
            if (dir == null) return;
            if (!dir.exists() && !dir.mkdirs()) return;
            File file = new File(dir, FILE_NAME);
            if (file.length() > MAX_BYTES) file.delete();
            FileWriter writer = new FileWriter(file, true);
            try {
                writer.write(new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(new Date())
                    + "  " + line + "\n");
            } finally {
                writer.close();
            }
        } catch (Throwable ignored) {
            // 探针写不进去不影响接管本身，也不该在复制路径上抛出去
        }
    }

    /**
     * 拿当前进程的 Application。
     *
     * `onPackageLoaded` 和处理器回调都在 App 进程里跑，那时 `ActivityThread.currentApplication()`
     * 一般已经有值；万一还是 null（进程刚起），这次就不落盘，只留日志。
     */
    private static Context context() {
        Context context = cachedContext;
        if (context != null) return context;
        try {
            Class<?> threadClass = Class.forName("android.app.ActivityThread");
            Method current = threadClass.getDeclaredMethod("currentApplication");
            current.setAccessible(true);
            Object application = current.invoke(null);
            if (application instanceof Application) {
                cachedContext = (Application) application;
                return cachedContext;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
