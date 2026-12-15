package io.github.hypercopy

/**
 * 异常摘要：把一次失败压成一行，够定位又不刷屏。
 *
 * 以前日志和活动记录里只写 `throwable.message`，碰上 `NoClassDefFoundError: zp1`
 * 这种「消息里只有一个类名」的异常就什么都看不出来了——类初始化第一次抛的是什么、
 * 崩在哪个文件哪一行，全丢了，用户复现十次也查不出原因。
 * 这里把 cause 链一路接到底，再补上最靠前的几层栈帧。
 */
object ErrorSummary {
    private const val MAX_FRAMES = 3
    private const val MAX_CHARS = 400
    private const val MAX_DEPTH = 5
    private const val MAX_MESSAGE_CHARS = 120

    /** 「外层异常 ← 内层异常 ← 根因」，只带类型和消息。 */
    fun chain(throwable: Throwable): String = buildString {
        var cursor: Throwable? = throwable
        val seen = HashSet<Throwable>()
        var depth = 0
        while (true) {
            val current = cursor ?: break
            if (depth >= MAX_DEPTH || !seen.add(current)) break
            if (depth > 0) append(" <- ")
            append(current.javaClass.simpleName.ifBlank { current.javaClass.name })
            current.message?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { append(": ").append(it.take(MAX_MESSAGE_CHARS)) }
            cursor = current.cause
            depth++
        }
    }

    /** 链 + 最靠前的几层栈帧：活动记录、诊断自检这种只有一行的地方用。 */
    fun brief(throwable: Throwable): String {
        val frames = throwable.stackTrace.take(MAX_FRAMES).joinToString(" | ") { frame ->
            "${frame.className.substringAfterLast('.')}.${frame.methodName}:${frame.lineNumber}"
        }
        val text = if (frames.isEmpty()) chain(throwable) else "${chain(throwable)} @ $frames"
        return text.take(MAX_CHARS)
    }
}