package io.github.hypercopy.link

/**
 * 「点链接」判定结论的取值。
 *
 * 判定发生在 system_server 的 hook 里，App 只看得见「接管成功」的那一刻；不成功时
 * 不同原因（没命中规则 / 被排除 / 被口径挡下）表现一模一样，用户只能说「还是不行」。
 * 所以 hook 每判一次就把结论推过来，诊断页照原样显示。
 *
 * 这些值是跨进程契约（hook 侧 Java 也在用），改名字要两边一起改。
 */
object LinkProbeVerdict {
    /** 接管成功。 */
    const val OK = "ok"

    /** 拿到了地址，但没有一条规则认得它（连浏览器兜底都没命中）。 */
    const val NO_RULE = "no-rule"

    /** 规则认得，但被其它口径（scheme / 动作 / 超长）挡下。 */
    const val POLICY = "policy"

    /** 命中「这个应用里这条链接别管」。 */
    const val EXCLUDED = "excluded"
}
