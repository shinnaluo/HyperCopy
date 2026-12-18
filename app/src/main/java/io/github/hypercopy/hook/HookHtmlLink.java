package io.github.hypercopy.hook;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从富文本剪贴板里抠出「用户真正复制的那条链接」。
 *
 * 以前 hook 侧遇到只有 HTML 的剪贴板，直接把整篇 HTML 当文本转发给 App：注释写的是
 * 「至少还能从中抽出链接」，代码其实一行都没抽。App 收到这段 HTML 后再找「第一个 http(s) 链接」，
 * 抠到的往往是 {@code <html xmlns="http://www.w3.org/1999/xhtml">} 这种命名空间地址，
 * 于是复制一段富文本、跳去一个根本不存在的页面；顺带每次还往广播里塞最多 16 KB 的标签。
 *
 * 这里只做一件事：优先取 {@code href="..."}，取不到再退回全文里第一个不是命名空间的网页链接。
 * 纯正则、不碰 Android，可以在 JVM 单测里直接跑。
 */
final class HookHtmlLink {

    /** 属性里的链接：单双引号都认，顺序按出现先后。 */
    private static final Pattern HREF = Pattern.compile("(?i)href\\s*=\\s*[\"']([^\"']+)[\"']");

    /** 任何位置的 http(s) 链接，用来兜底没有 href 的片段（纯文本 + 内联样式那种）。 */
    private static final Pattern WEB_URL = Pattern.compile("(?i)https?://[^\\s\"'<>]+");

    private static final Pattern WEB_PREFIX = Pattern.compile("(?i)^https?://");

    private HookHtmlLink() {
    }

    /**
     * @return 抠到的链接；什么都没有时返回 null，调用方按原来的方式退回（整段 HTML）。
     */
    static String firstWebUrl(String html) {
        if (html == null || html.isEmpty()) return null;
        Matcher href = HREF.matcher(html);
        while (href.find()) {
            String candidate = unescape(trimTail(href.group(1)));
            if (WEB_PREFIX.matcher(candidate).lookingAt()) return candidate;
        }
        Matcher url = WEB_URL.matcher(html);
        while (url.find()) {
            String candidate = trimTail(url.group());
            // HTML 文档头的命名空间不是用户要打开的页面，别把它当成链接
            if (isNamespace(candidate)) continue;
            return candidate;
        }
        return null;
    }

    /** 末尾的标点不属于链接：中文标点也算，从网页复制时常被句号、括号包住。 */
    private static String trimTail(String value) {
        if (value == null) return "";
        int end = value.length();
        while (end > 0 && isTrailingPunctuation(value.charAt(end - 1))) {
            end--;
        }
        return value.substring(0, end);
    }

    private static boolean isTrailingPunctuation(char c) {
        return c == '.' || c == ',' || c == ';' || c == ':' || c == '!'
                || c == ')' || c == ']' || c == '}'
                || c == '\uFF0C' || c == '\u3002' || c == '\uFF1B' || c == '\uFF1A'
                || c == '\uFF01' || c == '\uFF1F' || c == '\uFF09' || c == '\u300B'
                || c == '\u300D' || c == '\u300F' || c == '\u3009' || c == '\uFF3D';
    }

    private static boolean isNamespace(String url) {
        return url.startsWith("http://www.w3.org/") || url.startsWith("https://www.w3.org/");
    }

    /** 属性里最常见的就是 `&amp;`，不解开的话跳过去的参数是错的。 */
    private static String unescape(String value) {
        if (value.indexOf('&') < 0) return value;
        return value
                .replace("&amp;", "&")
                .replace("&#38;", "&")
                .replace("&quot;", "\"")
                .replace("&#39;", "'");
    }
}
