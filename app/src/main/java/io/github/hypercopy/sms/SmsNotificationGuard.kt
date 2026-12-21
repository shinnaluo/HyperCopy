package io.github.hypercopy.sms

/**
 * 「这条通知该不该撤」的判断，抽成纯函数。
 *
 * 放在这里而不是直接写在监听器里，是为了能单测：三个条件必须同时成立才动手，
 * 少判一个就会撤掉别人的通知——短信应用还会弹话费提醒、流量预警。
 */
object SmsNotificationGuard {

    /**
     * @param enabled 用户开了「拦掉短信应用通知」没有
     * @param defaultSmsPackage 系统当前的默认短信应用，读不到时为 null
     * @param packageName 这条通知的包名
     * @param hasRecentCode 通知正文里是否带着刚提取出来的那个码
     */
    fun shouldSuppress(
        enabled: Boolean,
        defaultSmsPackage: String?,
        packageName: String,
        hasRecentCode: Boolean,
    ): Boolean {
        if (!enabled) return false
        if (defaultSmsPackage.isNullOrEmpty()) return false
        if (packageName != defaultSmsPackage) return false
        return hasRecentCode
    }
}
