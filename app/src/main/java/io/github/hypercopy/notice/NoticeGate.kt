package io.github.hypercopy.notice

/**
 * 「这条通知要不要记」的判断，抽成纯函数。
 *
 * 通知监听回调是全机每一条通知都会走进来的，判断必须便宜且先做最省的那种：
 * 先看开关，再看是不是自己、是不是常驻、是不是分组摘要。四条都不满足才去读 extras。
 */
object NoticeGate {

    /**
     * @param enabled 用户开了「记录通知」没有
     * @param packageName 这条通知的包名
     * @param ownPackage 本模块自己的包名（自己的通知不记，否则每记一条就多一条自己）
     * @param ongoing 常驻通知（播放器、下载进度、屏显）——会反复刷新，记下来只是噪音
     * @param groupSummary 分组摘要——真正的消息在子通知里，摘要那条是重复的
     * @param hasText 有没有可读的标题或正文
     */
    fun shouldRecord(
        enabled: Boolean,
        packageName: String,
        ownPackage: String,
        ongoing: Boolean,
        groupSummary: Boolean,
        hasText: Boolean,
    ): Boolean {
        if (!enabled) return false
        if (packageName == ownPackage) return false
        if (ongoing) return false
        if (groupSummary) return false
        return hasText
    }

    /**
     * 去重用的键。
     *
     * 聊天应用会为同一段对话反复更新同一条通知，「张三：在吗」一分钟内可能来三次；
     * 同一个键在窗口期内只记一次，既不丢消息也不会把记录刷满。
     */
    fun dedupKey(packageName: String, title: String?, body: String?): String =
        "$packageName\u0000${title.orEmpty()}\u0000${body.orEmpty()}"

    /** 窗口期内出现过同一个键就算重复。 */
    fun isDuplicate(lastSeenAt: Long?, now: Long, windowMillis: Long): Boolean =
        lastSeenAt != null && now - lastSeenAt in 0..windowMillis
}
