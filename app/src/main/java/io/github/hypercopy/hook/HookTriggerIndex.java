package io.github.hypercopy.hook;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 一份编译好的触发索引：几十条触发正则压成「一条合并正则 + 几条带锚的」。
 *
 * 为什么不逐条 `find()`：每条都要走一遍正则引擎，规则一多就是几十倍开销；把不带锚的合成一条
 * alternation 之后通常一次就扫完。带 `^` / `$` 的没法并进 alternation（会改变锚的语义），
 * 单独留一个小数组。
 *
 * 为什么独立成类而不是塞在 [HookEntry] 里：HookEntry 要实现 Xposed 接口，在 JVM 单测里连类都加载
 * 不了；把纯逻辑挪出来才能直接测——这份索引出错的表现是「该拦的没拦 / 不该拦的拦了」，
 * 而且发生在 system_server 里，不能靠跑一遍看看。
 */
final class HookTriggerIndex {

    static final HookTriggerIndex EMPTY = new HookTriggerIndex(null, new Pattern[0], new String[0][], 0);

    private final Pattern combined;
    private final Pattern[] anchored;
    /**
     * `a && b` 这类「都得出现」的触发条件。
     *
     * 它们不能并进 alternation（那会变成「任一出现」），所以单独存一份，命中判断是每段都 contains。
     * 段一律按字面量比，不编译正则——这是 App 侧 RuleEngine
     * 的同一口径，两边不一致就会出现「App 里测试能命中、实际复制不跳」。
     */
    private final String[][] allOf;
    final int size;

    private HookTriggerIndex(Pattern combined, Pattern[] anchored, String[][] allOf, int size) {
        this.combined = combined;
        this.anchored = anchored;
        this.allOf = allOf;
        this.size = size;
    }

    static HookTriggerIndex compile(List<String> rawPatterns) {
        if (rawPatterns == null || rawPatterns.isEmpty()) return EMPTY;
        List<Pattern> compiled = new ArrayList<>();
        List<Pattern> anchoredList = new ArrayList<>();
        List<String[]> allOfList = new ArrayList<>();
        StringBuilder union = new StringBuilder();
        for (String raw : rawPatterns) {
            if (raw == null || raw.trim().isEmpty()) continue;
            String[] terms = allOfTerms(raw);
            if (terms != null) {
                allOfList.add(terms);
                continue;
            }
            String pattern = trimWildcards(raw);
            try {
                Pattern item = Pattern.compile(pattern);
                compiled.add(item);
                if (pattern.indexOf('^') >= 0 || pattern.indexOf('$') >= 0) {
                    anchoredList.add(item);
                } else {
                    if (union.length() > 0) union.append('|');
                    union.append("(?:").append(pattern).append(')');
                }
            } catch (Throwable ignored) {
                // 单条正则写坏了不该拖垮整份索引：其余规则照旧生效，这条只是永远不命中
            }
        }
        if (compiled.isEmpty() && allOfList.isEmpty()) return EMPTY;
        return new HookTriggerIndex(
            union.length() > 0 ? Pattern.compile(union.toString()) : null,
            anchoredList.toArray(new Pattern[0]),
            allOfList.toArray(new String[0][]),
            compiled.size() + allOfList.size()
        );
    }

    boolean matches(String value) {
        if (value == null || value.isEmpty()) return false;
        if (combined == null && anchored.length == 0 && allOf.length == 0) return false;
        try {
            if (combined != null && combined.matcher(value).find()) return true;
            for (Pattern pattern : anchored) {
                if (pattern.matcher(value).find()) return true;
            }
            for (String[] terms : allOf) {
                if (containsAll(value, terms)) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** 每段都出现（顺序不限、大小写不敏感）。 */
    private static boolean containsAll(String value, String[] terms) {
        for (String term : terms) {
            if (!containsIgnoreCase(value, term)) return false;
        }
        return true;
    }

    private static boolean containsIgnoreCase(String value, String term) {
        if (term.isEmpty()) return true;
        int max = value.length() - term.length();
        for (int i = 0; i <= max; i++) {
            if (value.regionMatches(true, i, term, 0, term.length())) return true;
        }
        return false;
    }

    /**
     * 拆 `a && b` 的各段；不含 `&&` 返回 null（走正则那条路）。
     */
    static String[] allOfTerms(String raw) {
        if (raw == null || raw.indexOf("&&") < 0) return null;
        String[] parts = raw.split("&&");
        List<String> terms = new ArrayList<>();
        for (String part : parts) {
            String term = trimWildcards(part.trim());
            if (!term.isEmpty()) terms.add(term);
        }
        return terms.isEmpty() ? null : terms.toArray(new String[0]);
    }

    /**
     * 去掉规则包里常见的 `.*xxx.*` 包裹。
     *
     * 那层 `.*` 是给人看的「前后随便」，对 `find()` 毫无意义，留着只是让这条正则无法并进
     * alternation。带锚的（`^` / `$`）碰不得，原样返回。
     */
    static String trimWildcards(String pattern) {
        if (pattern.isEmpty() || pattern.indexOf('^') >= 0 || pattern.indexOf('$') >= 0) return pattern;
        String trimmed = pattern;
        if (trimmed.startsWith(".*")) trimmed = trimmed.substring(2);
        if (trimmed.endsWith(".*")) trimmed = trimmed.substring(0, trimmed.length() - 2);
        return trimmed.isEmpty() ? pattern : trimmed;
    }
}
