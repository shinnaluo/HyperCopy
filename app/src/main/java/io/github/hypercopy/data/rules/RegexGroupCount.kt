package io.github.hypercopy.data.rules

/**
 * 一条正则有几个捕获组；编译不过返回 null（调用方自己决定是跳过判定还是当 0）。
 *
 * 这段实现原本有两份：`TemplatePlaceholders` 里一份私有的（返回 `Int?`，正则写不通时
 * 跳过体检，免得对用户乱报），`ui.pages.rules.RuleEditorHelpers` 里一份 `internal` 的
 * （返回 `Int`，写不通当 0，因为编辑器那边「正则都编译不过」已由 `isValidRegex` 先报过一次）。
 * 两处算的是同一件事，改一处忘另一处就是两边结论打架——比如以后给正则加上选项或改用
 * `Pattern.compile`，漏改的那份会静默给出错误的组数。这里收成一处，语义差异交给调用方
 * 用 `?: 0` 决定。
 */
internal fun captureGroupCountOrNull(pattern: String): Int? =
    runCatching { Regex(pattern).toPattern().matcher("").groupCount() }.getOrNull()
