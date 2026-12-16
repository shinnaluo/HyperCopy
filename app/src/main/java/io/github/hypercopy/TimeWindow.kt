package io.github.hypercopy

/**
 * 两个时间戳的间隔是不是还在「多久算新鲜」的窗口内。
 *
 * 全项目所有「多久之内算同一次」的判断都走这里，不要各写一份 `now - then < window`：
 * 那样写等于默认 `now` 一定不小于 `then`，而时间是可以往回走的——用户手动改系统时间、
 * 换时区后校时、单调时钟因为重启被打回 0，都会让差值变成负数。负数永远小于窗口，
 * 于是「重复 / 新鲜 / 已缓存」全部成立：验证码被当重复吞掉、规则同步被永久跳过、
 * 前台包缓存永远不会过期。这些后果一个都不报错，只是功能悄悄不工作了。
 *
 * 语义：`until` 之前算新鲜；刚好等于窗口就已经过期（半开区间）。
 */
internal fun withinWindow(now: Long, then: Long, windowMillis: Long): Boolean =
    now >= then && now - then < windowMillis
