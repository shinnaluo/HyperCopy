package io.github.hypercopy.sms

/**
 * 判定「当前焦点是不是一个能收验证码的输入框」。
 *
 * 用户明确不要无障碍服务——无障碍会掉线，而且掉线了没人知道。替代方案是借 system_server
 * 里 `InputMethodManagerService` 的输入会话回调（[io.github.hypercopy.hook.HookEntry] 里挂着），
 * 每次焦点变化都能拿到那个输入框的 `EditorInfo`，等价于「知道用户现在点在哪个框上」，
 * 但走的是系统进程内的既有链路，不存在掉线这回事。
 *
 * 这里只做**纯计算**：所有 Android 常量都按位复制过来，不 import `InputType`，
 * 于是 JVM 单测能直接跑（`unitTests.isReturnDefaultValues` 下 android 类是桩）。
 *
 * 判定的口径是「宽松填、严格提交」：
 * - 拿不到任何信息（老 ROM、探针没装上）时返回 [Kind.Unknown]，调用方按原来的盲填行为走，
 *   绝不因为探针缺失就把功能卡死；
 * - 明确没有输入框（inputType 为 0）时返回 [Kind.None]，这一条比原来强——原来的实现不看焦点，
 *   用户停在列表页也会往里敲字符；
 * - 只有数字/电话类或文案里带 OTP 字样的框才算 [Kind.Number] / [Kind.Worded]，这两种才允许自动提交；
 * - 其余（普通文本框、搜索框、密码框）归 [Kind.Other]，照填不误，但不提交。
 */
object CodeFieldPolicy {

    /** 输入框类型，按「能不能填」和「能不能替你按提交」两件事分层。 */
    enum class Kind {
        /** 探针没有拿到任何信息，调用方按旧行为处理。 */
        Unknown,

        /** 明确没有可编辑的输入框（`inputType == 0`）。 */
        None,

        /** 数字类／电话类输入框，验证码框的绝大多数形态。 */
        Number,

        /** 文案里带 otp / code / 验证码 这类字样的输入框。 */
        Worded,

        /** 能收字，但明显不是验证码框（搜索、聊天、密码框）。 */
        Other,
    }

    /** 与 `android.text.InputType.TYPE_MASK_CLASS` 同值；这里复制成常量，避免单测里去碰 android 桩。 */
    private const val MASK_CLASS = 0x0000000F

    private const val CLASS_TEXT = 0x00000001
    private const val CLASS_NUMBER = 0x00000002
    private const val CLASS_PHONE = 0x00000003

    /**
     * 认框的关键词。
     *
     * 只收「几乎只会出现在验证码框上」的词：`code` 单独一个词太泛（邮编 postcode、优惠码 promo code
     * 也算），所以要求带 otp / verify / 验证码 这类限定，或者 `code` 出现在 `privateImeOptions`
     * 这种开发者手写的字段里——那里写 code 的一定是在说验证码。
     */
    private val STRONG_WORDS = arrayOf(
        "otp",
        "one-time",
        "onetime",
        "verif",
        "verification",
        "验证码",
        "校验码",
        "动态码",
        "确认码",
        "安全码",
    )

    private val SOFT_WORDS = arrayOf("code", "passcode", "token", "sms")

    /**
     * @param inputType `EditorInfo.inputType`；负数表示「没拿到」（探针没触发或没装上）。
     * @param hint      `EditorInfo.hintText`，可能为 null。
     * @param fieldId   `EditorInfo.fieldId`，可能为 null。
     * @param imeOptions `EditorInfo.privateImeOptions`，可能为 null。
     */
    fun kindOf(
        inputType: Int,
        hint: String?,
        fieldId: String?,
        imeOptions: String?,
    ): Kind {
        // 负数是我们自己的「没拿到」哨兵，与 InputType.TYPE_NULL(0) 区分开：
        // 0 是「明确没有输入框」，负数才是「不知道」
        if (inputType < 0) return Kind.Unknown
        if (inputType == 0) return Kind.None

        val text = buildString {
            hint?.let { append(it) }
            append(' ')
            fieldId?.let { append(it) }
            append(' ')
            imeOptions?.let { append(it) }
        }.lowercase()

        if (STRONG_WORDS.any { text.contains(it) }) return Kind.Worded
        if (SOFT_WORDS.any { text.contains(it) }) return Kind.Worded

        return when (inputType and MASK_CLASS) {
            CLASS_NUMBER, CLASS_PHONE -> Kind.Number
            CLASS_TEXT -> Kind.Other
            // 其他 class（日期、时间这类不可任意输入的）按「收不了字」处理
            else -> Kind.Other
        }
    }

    /** 值不值得往里敲。`Unknown` 一律放行——探针没数据时不能替用户做决定。 */
    fun shouldFill(kind: Kind): Boolean = kind != Kind.None

    /**
     * 能不能替用户按提交。
     *
     * 只有明确是数字框或 OTP 框才提交：在搜索框、聊天框里替用户按回车，后果比不提交严重得多。
     */
    fun shouldSubmit(kind: Kind): Boolean = kind == Kind.Number || kind == Kind.Worded
}
