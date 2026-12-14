package io.github.hypercopy.notify

/**
 * 超级岛（焦点通知）只有一格。
 *
 * 系统同一时刻只让一条通知带焦点样式：跳转岛还在等你点，验证码岛一弹出来就把它顶掉了，
 * 两个按钮连同那张卡一起消失，用户回头只能重新复制一遍链接。
 *
 * 这里只记一件事——「跳转岛还要占多久」。验证码到点时先看一眼这个数：跳转岛还在，
 * 就等它走完再上岛；等不到（用户一直没点、或者跳转岛反复展开）就退化成普通通知，
 * 至少不丢内容。反过来不做：用户刚复制链接，跳转是他此刻要做的事，验证码岛让位。
 */
object FocusIslandSlot {

    /** 跳转岛占位到期的时间戳；0 表示没人占。 */
    @Volatile
    private var jumpUntil: Long = 0L

    /** 登记一次占用，取较大值：连续复制时新的那一条会把窗口往后推。 */
    fun holdJump(durationMillis: Long) {
        val until = System.currentTimeMillis() + durationMillis.coerceAtLeast(0L)
        if (until > jumpUntil) jumpUntil = until
    }

    fun releaseJump() {
        jumpUntil = 0L
    }

    /** 还剩多少毫秒；0 表示焦点位空着。 */
    fun jumpRemainingMillis(): Long {
        val until = jumpUntil
        if (until <= 0L) return 0L
        return (until - System.currentTimeMillis()).coerceAtLeast(0L)
    }

    /** 单测用：把状态清干净。 */
    fun reset() {
        jumpUntil = 0L
    }
}