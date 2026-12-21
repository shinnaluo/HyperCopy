package io.github.hypercopy.mail

/**
 * 判断一封邮件值不值得当场提码。
 *
 * 兜底通道是会翻「最近 7 天、最多 10 封」的，里面难免躺着几天前的验证码。把旧码写进剪贴板
 * 比什么都不做更糟——用户会拿着一个过期码去填，然后反复确认「为什么总是错的」。
 *
 * 所以只有「够新」的邮件才派发。日期解析不出来（[sentAt] 为 0）时放行：宁可偶尔多提一次，
 * 也不能把正常邮件全挡在门外；而正常 QQ 邮件几乎都带 `Date:`。
 */
object MailRecency {

    /**
     * @param sentAt 邮件发出时间（epoch 毫秒），0 表示未知
     * @param now 当前时间（epoch 毫秒）
     * @param windowMinutes 允许的最大延迟，超过就当旧邮件
     */
    fun isFresh(sentAt: Long, now: Long, windowMinutes: Long): Boolean {
        if (sentAt <= 0L) return true
        // 时钟漂移或服务器时间比本机快时会出现「未来邮件」，一并放行
        if (sentAt > now) return true
        return now - sentAt <= windowMinutes * 60_000L
    }

    /**
     * 这一轮允许的最大邮件年龄。
     *
     * 基础窗口就是「码还可能有用」的那 30 分钟。但轮询会退避：白天最多 1 小时、夜间也是 1 小时
     * （见 [MailPollPolicy]）。一封邮件完全可能正好落在上一轮之后、下一轮才被看到，那时它已经
     * 五十几分钟了，按 30 分钟判就必然被当成过期丢掉——用户那边看到的就是「邮件收到了，
     * 模块一声不响」。
     *
     * 所以窗口补上本轮实际间隔，并且最多翻一倍：退避到 1 小时就是 60 分钟，再久仍然算旧邮件，
     * 「把几天前的旧码写进剪贴板」这条底线没破。
     */
    fun windowMinutes(baseMinutes: Long, intervalMinutes: Long): Long {
        if (baseMinutes <= 0L) return baseMinutes
        return (baseMinutes + intervalMinutes.coerceAtLeast(0L)).coerceAtMost(baseMinutes * 2)
    }
}