package io.github.hypercopy.hook;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 从 `startActivity` 的 Intent extras 里认出「这次要打开的网页」。
 *
 * 为什么需要它：微信、QQ 这类应用点聊天里的链接时，并不发 `ACTION_VIEW`，而是起自己的
 * 网页容器 Activity，把地址塞进 extras（微信是 `rawUrl`，QQ 是 `url`）。这种跳转的
 * `Intent.getData()` 永远是空的，只看 data 就永远拦不到——用户看到的正是「微信里点 GitHub
 * 链接，还在微信内置浏览器里打开」。
 *
 * 取法是有序的：先按已知的键名试（`rawUrl` → `url` → …），再退回「任意一个看起来就是网页
 * 链接的字符串」。第二步只在前面全落空时才会走到，所以不会因为某个 App 顺手塞了个
 * 帮助页地址就顶掉真正的链接。
 *
 * 纯字符串判断，不碰 Android：`Bundle` 的开包由 hook 侧做完再递进来，这里可以逐条单测。
 */
final class HookExtraUrl {

    /** 整条链接的长度上限，和剪贴板那份口径一致：再长的东西不是「网页地址」。 */
    private static final int MAX_URL_LENGTH = 4096;

    /** 只认整串就是网页链接的值。 */
    private static final Pattern WEB_URL = Pattern.compile("(?i)^https?://\\S+$");

    /**
     * 已知的键名，按「更可信」排序。
     *
     * `rawUrl` 排第一是因为微信的网页容器用它装用户点的那条原始地址；`url` 则是最常见的通用名。
     * hook 侧会先按这张表直接取值，再扫其余键——extras 里键一多，靠「遍历到第几个」去撞
     * 很可能正好错过真正的那个。
     */
    static final String[] PREFERRED_KEYS = {
        "rawUrl", "raw_url", "url", "webUrl", "web_url", "openUrl", "targetUrl",
        "jumpUrl", "shareUrl", "pageUrl", "linkUrl", "webpage",
    };

    private HookExtraUrl() {
    }

    /**
     * @param extras 已展开成「键 → 字符串值」的 extras；非字符串的值由调用方过滤掉
     * @return 看起来要打开的网页地址；没有就返回 null，调用方按原样放行
     */
    static String pickUrl(Map<String, String> extras) {
        return pickUrl(extras, null);
    }

    /**
     * 顶层 extras 之外再看一层内嵌 Bundle。
     *
     * 有些客户端不把地址平铺在 Intent extras 里，而是塞进一个 Bundle（`putExtra(name, bundle)`）。
     * 只看顶层就等于完全不认这种写法，而表现和「没拿到 URL」一模一样。
     * 顺序仍是顶层已知键 → 内嵌已知键 → 顶层任意 → 内嵌任意：顶层能给出答案时内嵌根本不参与。
     *
     * @param nested 内嵌 Bundle 展开后的键值表，可为 null
     */
    static String pickUrl(Map<String, String> extras, List<Map<String, String>> nested) {
        if (extras == null || extras.isEmpty()) return pickUrlFromNested(nested);
        for (String key : PREFERRED_KEYS) {
            String url = normalize(extras.get(key));
            if (url != null) return url;
        }
        String nestedPreferred = pickPreferredFromNested(nested);
        if (nestedPreferred != null) return nestedPreferred;
        for (Map.Entry<String, String> entry : extras.entrySet()) {
            String url = normalize(entry.getValue());
            if (url != null) return url;
        }
        return pickUrlFromNested(nested);
    }

    private static String pickPreferredFromNested(List<Map<String, String>> nested) {
        if (nested == null || nested.isEmpty()) return null;
        for (Map<String, String> bundle : nested) {
            if (bundle == null || bundle.isEmpty()) continue;
            for (String key : PREFERRED_KEYS) {
                String url = normalize(bundle.get(key));
                if (url != null) return url;
            }
        }
        return null;
    }

    private static String pickUrlFromNested(List<Map<String, String>> nested) {
        if (nested == null || nested.isEmpty()) return null;
        for (Map<String, String> bundle : nested) {
            if (bundle == null || bundle.isEmpty()) continue;
            for (Map.Entry<String, String> entry : bundle.entrySet()) {
                String url = normalize(entry.getValue());
                if (url != null) return url;
            }
        }
        return null;
    }

    /**
     * 把一个候选值整理成「可以拿去跳的网页地址」，不是就返回 null。
     *
     * 空格和换行必须排除：extras 里更常见的是整段正文（分享出去的聊天记录、新闻摘要），
     * 它们中间夹着一条链接，但整段并不是链接，拿去跳只会打开一个 404。
     */
    static String normalize(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_URL_LENGTH) return null;
        if (trimmed.indexOf(' ') >= 0 || trimmed.indexOf('\n') >= 0 || trimmed.indexOf('\r') >= 0) return null;
        if (!WEB_URL.matcher(trimmed).matches()) return null;
        return trimmed;
    }
}
