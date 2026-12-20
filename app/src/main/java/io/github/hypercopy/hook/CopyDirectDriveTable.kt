package io.github.hypercopy.hook

import java.util.Locale

/**
 * 内置网盘域名表：不依赖规则库、不依赖 App 侧任何设置的那一条路。
 *
 * 为什么要有一份内置表，而不是全靠规则快照：
 * 规则快照是 App 侧异步推过来的，进程刚起、用户刚开过复制直达、云端规则还没落盘时都可能为空。
 * 一旦为空，气泡就会原样落回系统的「获取小米浏览器应用」。HyperEnhance 之所以在这台机器上
 * 稳定生效，就是因为它压根不查规则库——只认域名。
 *
 * 所以这里照它的思路补一条底线：域名命中、目标已安装，就直接接管；规则库命中时优先用规则库。
 */
internal object CopyDirectDriveTable {

    class Target(val packageName: String, val label: String, val iconRes: String)

    /**
     * 域名后缀 → 目标 App。
     *
     * 只收「分享链接一定属于某个具体 App」的站点；蓝奏云这类没有客户端的刻意不写死，
     * 免得把本来就该用浏览器打开的链接塞给别的 App。
     */
    private val RULES: List<Pair<String, Target>> = listOf(
        "pan.quark.cn" to Target("com.quark.browser", "夸克网盘", "app_icon_com_quark_browser"),
        "quark.cn" to Target("com.quark.browser", "夸克网盘", "app_icon_com_quark_browser"),
        "pan.baidu.com" to Target("com.baidu.netdisk", "百度网盘", "notification_icon_baiduwangpan"),
        "yun.baidu.com" to Target("com.baidu.netdisk", "百度网盘", "notification_icon_baiduwangpan"),
        "pan.xunlei.com" to Target("com.xunlei.downloadprovider", "迅雷", "notification_icon_xunlei"),
        "pan.123pan.com" to Target("com.mfcloudcalculate.networkdisk", "123云盘", "notification_icon_website"),
        "www.123pan.com" to Target("com.mfcloudcalculate.networkdisk", "123云盘", "notification_icon_website"),
        "123684.com" to Target("com.mfcloudcalculate.networkdisk", "123云盘", "notification_icon_website"),
        "123865.com" to Target("com.mfcloudcalculate.networkdisk", "123云盘", "notification_icon_website"),
        "123912.com" to Target("com.mfcloudcalculate.networkdisk", "123云盘", "notification_icon_website"),
        "www.aliyundrive.com" to Target("com.alicloud.databox", "阿里云盘", "notification_icon_website"),
        "www.alipan.com" to Target("com.alicloud.databox", "阿里云盘", "notification_icon_website"),
        "cloud.189.cn" to Target("com.cn21.ecloud", "天翼云盘", "notification_icon_website"),
    )

    private val URL = Regex("""(?i)https?://[^\s"'<>，。；、）)\]]+""")

    /** 文本里第一个 http(s) 链接；没有就返回 null。 */
    fun firstUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val match = URL.find(text) ?: return null
        return match.value.trimEnd('.', ',', '，', '。')
    }

    /** 从一段文本（或一条 URL）里认出目标 App。 */
    fun lookup(text: String?): Target? {
        val url = if (text != null && text.startsWith("http", true)) text else firstUrl(text)
        if (url.isNullOrBlank()) return null
        val host = hostOf(url)?.lowercase(Locale.ROOT) ?: return null
        if (host.isEmpty()) return null
        return RULES.firstOrNull { (suffix, _) ->
            host == suffix || host.endsWith(".$suffix")
        }?.second
    }

    private fun hostOf(url: String): String? = runCatching {
        java.net.URI(url).host
    }.getOrNull()
}
