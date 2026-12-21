package io.github.hypercopy.mail

/**
 * IMAP 兜底通道的节流策略。
 *
 * 原来这里是两个写死的数：定时 15 分钟、亮屏补查 1 分钟。前者在夜里也照跳（`setAndAllowWhileIdle`
 * 会唤醒设备），后者在「锁屏看一眼时间又放下」的场景下等于每隔一分钟拨一次 TLS——一次收信是
 * 一次握手 + 登录 + 选中 + 搜索 + 退出，五六个来回，比一次闹钟贵得多。
 *
 * 现在两条都按「最近有没有收到东西」自适应：
 * - 连着几轮没新邮件，说明这会儿没人给你发码，间隔翻倍往上退，最多退到 1 小时；
 * - 一旦抓到邮件就把连击清零，立刻回到最勤的节奏，不会因为退避而漏掉紧接着的第二封。
 * - 夜里（[NIGHT_START_HOUR] 起）定时轮询直接按小时计，用户凌晨收验证码的概率远低于白天。
 *
 * 这里全是纯函数：不读时间、不碰 prefs，方便单测把每个边界都跑一遍。
 */
internal object MailPollPolicy {

    /** 连续多少轮空查之后开始退避；前几轮保持原节奏，避免刚配置完就退成半小时。 */
    const val STREAK_THRESHOLD = 3

    /** 定时轮询的白天间隔（分钟）：和 v1.84 上线时一致，功能上不打折。 */
    const val DAY_INTERVAL_MINUTES = 15L

    /** 退避上限（分钟）：再久就变成「靠缘分」了，1 小时是用户还能接受的兜底频率。 */
    const val MAX_INTERVAL_MINUTES = 60L

    /** 夜间定时间隔（分钟）：整点一次就够了。 */
    const val NIGHT_INTERVAL_MINUTES = 60L

    /** 白天/夜间的分界：`[NIGHT_START_HOUR, NIGHT_END_HOUR)` 算夜里。 */
    const val NIGHT_START_HOUR = 23
    const val NIGHT_END_HOUR = 7

    /** 亮屏补查的基础冷却：2 分钟。比原来那 1 分钟松一档，用户感觉不到差别。 */
    const val OPPORTUNISTIC_BASE_MILLIS = 2 * 60_000L

    /**
     * 邮箱 App 刚弹了一条新邮件通知时的防抖。
     *
     * 这条信号比「亮屏」强得多：屏幕上真的多了一封邮件，用户的码很可能就在里面，所以它不走
     * 2–15 分钟的亮屏冷却，只留 30 秒防抖——同一条通知连弹几次（或一次进来五封营销邮件）时
     * 不至于把 IMAP 连打十几遍。
     */
    const val URGENT_DEBOUNCE_MILLIS = 30_000L

    /** 亮屏补查退避后的上限：15 分钟，正好等于白天的定时间隔，再长就纯属靠闹钟了。 */
    const val OPPORTUNISTIC_MAX_MILLIS = 15 * 60_000L

    fun isNight(hour: Int): Boolean = hour >= NIGHT_START_HOUR || hour < NIGHT_END_HOUR

    /**
     * 下一次定时轮询等多久（毫秒）。
     *
     * @param hour 本地时间的小时（0–23）
     * @param emptyStreak 连续空查轮数（0 表示上一轮抓到了邮件）
     */
    fun timerIntervalMillis(hour: Int, emptyStreak: Int): Long {
        val base = if (isNight(hour)) NIGHT_INTERVAL_MINUTES else DAY_INTERVAL_MINUTES
        val stretched = stretch(base, emptyStreak)
        return stretched * 60_000L
    }

    /**
     * 下一次定时检查大约落在什么时刻。
     *
     * 闹钟是「每轮结束再排下一轮」，所以起点就是上一轮的开始时刻；没跑过（`lastPollAt <= 0`）
     * 就没有可说的时刻。界面靠这个函数回答「它到底什么时候会查」，不然用户只能干等。
     *
     * @param lastPollAt 上一轮检查的开始时刻（毫秒）
     * @param hour 本地时间的小时（0–23）
     * @param emptyStreak 连续空查轮数
     */
    fun nextPollAtMillis(lastPollAt: Long, hour: Int, emptyStreak: Int): Long? {
        if (lastPollAt <= 0L) return null
        return lastPollAt + timerIntervalMillis(hour, emptyStreak)
    }

    /**
     * 亮屏 / 回前台补查的冷却时间（毫秒）。
     *
     * 空查连击越长，冷却越久：从 2 分钟一路涨到 15 分钟。
     */
    fun opportunisticCooldownMillis(emptyStreak: Int): Long {
        val steps = backoffSteps(emptyStreak)
        var value = OPPORTUNISTIC_BASE_MILLIS
        repeat(steps) { value *= 2 }
        return value.coerceAtMost(OPPORTUNISTIC_MAX_MILLIS)
    }

    /**
     * 一轮结束后的连击值。
     *
     * @param previous 上一轮的连击
     * @param hadMessages 这一轮是否取到了新邮件（取到就是有效活动，清零）
     */
    fun nextStreak(previous: Int, hadMessages: Boolean): Int =
        if (hadMessages) 0 else (previous + 1).coerceAtMost(30)

    /** 退避级数：阈值之前不涨，之后每轮涨一级。 */
    private fun backoffSteps(emptyStreak: Int): Int =
        (emptyStreak - STREAK_THRESHOLD + 1).coerceAtLeast(0)

    private fun stretch(base: Long, emptyStreak: Int): Long {
        var value = base
        repeat(backoffSteps(emptyStreak)) {
            value = (value * 2).coerceAtMost(MAX_INTERVAL_MINUTES)
        }
        return value
    }
}