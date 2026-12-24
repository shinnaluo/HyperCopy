package io.github.hypercopy.link

/**
 * 「这个网址值不值得从 WebView 里截下来」。
 *
 * 只认分享类域名：这些网址出现在谁的 WebView 里，本意都是「点开去对应的 App 看」——
 * 抖音的 `v.douyin.com`、小红书的 `xhslink.com`、B 站的 `b23.tv`、淘宝的 `m.tb.cn`、
 * 网盘分享页……它们在普通浏览器里打开体验都不如 App。
 *
 * 为什么不用「规则触发正则」来判断：hook 装在被拦截的应用进程（微信、QQ）里，
 * 那个进程读不到我们的规则配置——LSPosed 的远程 prefs 只对 system_server 和自己进程开放。
 * 所以这里放一份随包内置的域名表，不依赖任何外部配置，行为在哪个进程都一致。
 *
 * 反过来说，这也是唯一该截的：普通网页（新闻、搜索、支付页）一律放行，
 * 页面在微信里怎么打开就怎么打开，不该被我们拉出去。
 *
 * 纯字符串判断，不碰 `android.net.Uri`：这个类要被 hook 侧调用，也要能直接单测。
 */
object WebViewLinkPolicy {

    /**
     * 分享类域名。按后缀匹配，`v.douyin.com` 同时覆盖 `v.douyin.com.evil.com`？
     * 不——后缀匹配是在「host 等于它，或者 host 以 `.` + 它结尾」这两个条件上成立的，
     * 所以 `v.douyin.com.evil.com` 不匹配。
     */
    private val SHARE_HOSTS = setOf(
        // 短视频 / 社交
        "douyin.com", "iesdouyin.com", "kuaishou.com", "chenzhongtech.com",
        "xhslink.com", "xiaohongshu.com", "weibo.cn", "weibo.com", "t.cn",
        "zhihu.com", "douban.com", "coolapk.com",
        // 视频
        "b23.tv", "bili2233.cn", "bilibili.com", "v.qq.com", "iqiyi.com",
        "youku.com", "mgtv.com", "youtu.be", "youtube.com", "music.163.com",
        // 电商
        "tb.cn", "taobao.com", "tmall.com", "jd.com", "3.cn", "pinduoduo.com",
        "yangkeduo.com", "goofish.com", "1688.com",
        // 网盘
        "pan.baidu.com", "pan.quark.cn", "pan.xunlei.com", "alipan.com",
        "aliyundrive.com", "cloud.189.cn", "115.com", "115cdn.com",
        "yun.139.com", "caiyun.139.com", "123pan.com", "123684.com", "123865.com",
        // 出行 / 本地生活 / 工具
        "amap.com", "dianping.com", "meituan.com", "kuaidi100.com", "kdocs.cn",
        "xiaomi.com", "mihoyo.com", "kurogame.com",
    )

    /** 网址太长时连 host 都不值得解析：剪贴板那套上限同样适用。 */
    private const val MAX_URL_LENGTH = 4096

    fun shouldTakeOver(url: String?): Boolean {
        val trimmed = url?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.length > MAX_URL_LENGTH) return false
        val lower = trimmed.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        val host = hostOf(lower) ?: return false
        return isShareHost(host)
    }

    /** host 命中表内任意一项（含子域）就算。 */
    fun isShareHost(host: String): Boolean {
        val normalized = host.trim().trimEnd('.')
        if (normalized.isEmpty()) return false
        return SHARE_HOSTS.any { candidate ->
            normalized == candidate || normalized.endsWith(".$candidate")
        }
    }

    /** 只取 authority 里的主机名：去掉 userinfo、端口和路径。 */
    private fun hostOf(lowerUrl: String): String? {
        val schemeEnd = lowerUrl.indexOf("://")
        if (schemeEnd < 0) return null
        val start = schemeEnd + 3
        var end = lowerUrl.length
        for (index in start until lowerUrl.length) {
            val char = lowerUrl[index]
            if (char == '/' || char == '?' || char == '#') {
                end = index
                break
            }
        }
        if (end <= start) return null
        var authority = lowerUrl.substring(start, end)
        val at = authority.lastIndexOf('@')
        if (at >= 0) authority = authority.substring(at + 1)
        val colon = authority.indexOf(':')
        if (colon >= 0) authority = authority.substring(0, colon)
        return authority.ifEmpty { null }
    }
}
