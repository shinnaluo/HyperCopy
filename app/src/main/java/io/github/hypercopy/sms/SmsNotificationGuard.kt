package io.github.hypercopy.sms

/**
 * 「这条通知该不该撤」的判断，抽成纯函数。
 *
 * 放在这里而不是直接写在监听器里，是为了能单测：三个条件必须同时成立才动手，
 * 少判一个就会撤掉别人的通知——短信应用还会弹话费提醒、流量预警。
 */
object SmsNotificationGuard {

    /**
     * @param enabled 用户开了「拦掉短信应用的通知」没有
     * @param defaultSmsPackage 系统当前的默认短信应用，读不到时为 null
     * @param packageName 这条通知的包名
     * @param matchesMessage 这条通知的内容是否就是刚处理的那条短信（带着刚认出的码，
     *        或者正文就是刚被拦下的那条）
     * @param knownSmsPackages 默认短信应用读不到时用来兜底的短信应用包名表
     */
    fun shouldSuppress(
        enabled: Boolean,
        defaultSmsPackage: String?,
        packageName: String,
        matchesMessage: Boolean,
        knownSmsPackages: Collection<String> = SmsPackages.known,
    ): Boolean {
        if (!enabled) return false
        // 通知内容必须对得上刚处理的那条短信。这一条是「不误撤」的主保险：
        // 对不上就说明不是这条短信的通知，一律不碰
        if (!matchesMessage) return false
        if (!defaultSmsPackage.isNullOrEmpty()) return packageName == defaultSmsPackage
        // 系统答不出默认短信应用：按已知包名表兜底，否则这个开关在那种 ROM 上永远不生效
        return knownSmsPackages.any { it.equals(packageName, ignoreCase = true) }
    }
}
