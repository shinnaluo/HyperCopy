package io.github.hypercopy.hook;

import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Enumeration;

/**
 * 「先试已知混淆名，再按短类名扫一遍 dex」——找 aicr 里那个被混淆过的类。
 *
 * 这套办法原来在 [CopyDirectHook] 和 [CopyDirectCue] 里各抄了一份，四十来行几乎逐字相同：
 * 试名字、拿 `pathList.dexElements`、逐个 `dexFile.entries()`、限时三秒、扫不到返回 null。
 * 两份的唯一差别是「这个名字是不是我要的类」的判据和日志头，所以把判据做成回调、其余收进来。
 *
 * 为什么要扫而不是只认混淆名：混淆名换一版 aicr 就可能变，扫描是为了将来某版改了名字还能自己找到；
 * 找不到也只是这一版不接管，不影响任何别的功能。
 */
final class CopyDirectDexScan {

    /** 只扫名字短的类：R8 混淆出来的名字都很短，长名的一定不是它，省掉几千次反射。 */
    private static final int MAX_SCAN_NAME_LENGTH = 6;
    private static final long SCAN_BUDGET_MILLIS = 3000L;

    /** 拿一个类名去试：是目标类就返回它，不是（或加载失败）就返回 null。 */
    interface Matcher {
        Class<?> match(ClassLoader classLoader, String name);
    }

    private CopyDirectDexScan() {}

    /**
     * @param knownNames 已知混淆名，先按顺序试
     * @param matcher    判据，由调用方决定「这个名字对应的类是不是我要的」
     * @param what       日志用的一句话，比如 `copy direct`——两个 hook 的日志要分得开
     */
    static Class<?> find(ClassLoader classLoader, String[] knownNames, Matcher matcher, String what) {
        for (String name : knownNames) {
            Class<?> candidate = matcher.match(classLoader, name);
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
                    Class<?> candidate = matcher.match(classLoader, name);
                    if (candidate != null) return candidate;
                }
            }
        } catch (Throwable throwable) {
            Log.d("HyperCopy", what + " dex scan unavailable", throwable);
        }
        return null;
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
