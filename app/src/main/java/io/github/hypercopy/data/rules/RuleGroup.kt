package io.github.hypercopy.data.rules

import io.github.hypercopy.data.AtomicWrite

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 规则分组：一个分组通常对应一个平台（B站、百度网盘、淘宝…），组内顺序就是跳转优先级。 */
data class RuleGroupDef(
    val id: String,
    val name: String,
    val categoryId: String,
    val sort: Int = 0,
)

/** 分组类别：网盘类 / 媒体类 / 购物类 …，只影响分组在列表里的先后与分区标题。 */
data class RuleCategoryDef(
    val id: String,
    val name: String,
    val sort: Int = 0,
)

data class RuleGroupConfig(
    val categories: List<RuleCategoryDef>,
    val groups: List<RuleGroupDef>,
) {
}

/**
 * 内置分组表与自动归类规则。
 *
 * 归类顺序：先看规则名（「百度网盘（云取）」里带平台名，归到百度网盘组），再看包名。
 * 这样同一个平台的「云取 → 官方 App」会落在同一组，组内第一条即当前生效目标，
 * 也是「一键更换该平台跳转应用」要替换的那一条。
 */
object DefaultRuleGroups {
    const val UNGROUPED = "other"

    /** 网盘类合并后统一挂在这个组下：一条「云取 → 官方网盘 → 浏览器」的优先级链。 */
    const val NETDISK_CHAIN = "netdisk"

    private data class Pattern(
        val id: String,
        val name: String,
        val categoryId: String,
        val keywords: List<String>,
        val packages: List<String>,
    )

    val categories: List<RuleCategoryDef> = listOf(
        RuleCategoryDef("netdisk", "网盘类", 10),
        RuleCategoryDef("media", "媒体类", 20),
        RuleCategoryDef("shopping", "购物类", 30),
        RuleCategoryDef("social", "社交类", 40),
        RuleCategoryDef("tool", "工具类", 50),
        RuleCategoryDef("other", "其他", 90),
    )

    private val patterns: List<Pattern> = listOf(
        Pattern("netdisk.baidu", "百度网盘", "netdisk", listOf("百度网盘"), listOf("com.baidu.netdisk")),
        Pattern("netdisk.quark", "夸克网盘", "netdisk", listOf("夸克"), listOf("com.quark.clouddrive", "com.quark.browser")),
        Pattern("netdisk.aliyun", "阿里云盘", "netdisk", listOf("阿里云盘"), listOf("com.alicloud.databox")),
        // 磁力/电驴必须排在 netdisk.115 之前，否则「115磁力链接」「115电驴链接」会被名字里的「115」抢走，
        // 并进网盘链条被标成第二优先级。
        // 归在网盘类下：磁力/电驴本来就是一条独立的下载链（115 → 云取 → 迅雷），
        // 和「网盘：云取 → 官方」并列，不该藏进工具类。groupKey 仍用 tool.magnet，老规则不用迁移。
        Pattern("tool.magnet", "磁力 / 电驴", "netdisk", listOf("磁力", "电驴"), listOf()),
        Pattern("netdisk.115", "115", "netdisk", listOf("115"), listOf("com.ylmf.androidclient")),
        Pattern("netdisk.xunlei", "迅雷云盘", "netdisk", listOf("迅雷"), listOf("com.xunlei.downloadprovider")),
        Pattern("netdisk.cmcc", "中国移动云盘", "netdisk", listOf("移动云盘"), listOf("com.chinamobile.mcloud")),
        Pattern("netdisk.123", "123网盘", "netdisk", listOf("123网盘", "123 网盘"), listOf("com.mfcloudcalculate.networkdisk")),
        Pattern("netdisk.tianyi", "天翼云盘", "netdisk", listOf("天翼"), listOf("com.cn21.ecloud")),
        Pattern("netdisk.onedrive", "OneDrive", "netdisk", listOf("OneDrive"), listOf("com.microsoft.skydrive")),
        Pattern("netdisk.gdrive", "Google 云端硬盘", "netdisk", listOf("Google Drive", "谷歌云盘"), listOf("com.google.android.apps.docs")),
        Pattern("netdisk.dropbox", "Dropbox", "netdisk", listOf("Dropbox"), listOf("com.dropbox.android")),
        Pattern("netdisk.mega", "MEGA", "netdisk", listOf("MEGA"), listOf("mega.privacy.android.app")),
        Pattern("netdisk.yunget", "云取", "netdisk", listOf("云取 App"), listOf("com.yunget.app")),

        Pattern(
            "media.bilibili", "B站类", "media", listOf("B站", "bilibili", "哔哩"),
            listOf("com.example.piliplus", "tv.danmaku.bili", "com.bilibili.app.in"),
        ),
        Pattern("media.tencent", "腾讯视频", "media", listOf("腾讯视频"), listOf("com.tencent.qqlive")),
        Pattern("media.iqiyi", "爱奇艺", "media", listOf("爱奇艺"), listOf("com.qiyi.video")),
        Pattern("media.youku", "优酷", "media", listOf("优酷"), listOf("com.youku.phone")),
        Pattern("media.mgtv", "芒果TV", "media", listOf("芒果"), listOf("com.hunantv.imgo.activity")),
        Pattern("media.netease", "网易云音乐", "media", listOf("网易云"), listOf("com.netease.cloudmusic")),
        Pattern("media.douyin", "抖音", "media", listOf("抖音"), listOf("com.ss.android.ugc.aweme", "com.ss.android.ugc.aweme.lite")),
        Pattern("media.kuaishou", "快手", "media", listOf("快手"), listOf("com.smile.gifmaker")),
        Pattern("media.weibo", "微博", "media", listOf("微博"), listOf("com.sina.weibo")),
        Pattern("media.xhs", "小红书", "media", listOf("小红书"), listOf("com.xingin.xhs")),
        Pattern("media.zhihu", "知乎", "media", listOf("知乎"), listOf("com.zhihu.android")),
        Pattern("media.youtube", "YouTube", "media", listOf("YouTube"), listOf("com.google.android.youtube")),
        Pattern("media.ximalaya", "喜马拉雅", "media", listOf("喜马拉雅"), listOf("com.ximalaya.ting.android")),
        // 「QQ音乐」必须排在社交的 QQ 之前：推断按列表顺序，先命中谁就归谁
        Pattern("media.qqmusic", "QQ音乐", "media", listOf("QQ音乐"), listOf("com.tencent.qqmusic")),
        Pattern("media.kugou", "酷狗音乐", "media", listOf("酷狗"), listOf("com.kugou.android")),
        Pattern("media.fanqie", "番茄小说", "media", listOf("番茄小说", "番茄畅听"), listOf("com.dragon.read")),
        Pattern("media.migu", "咪咕视频", "media", listOf("咪咕视频"), listOf("com.cmcc.cmvideo")),

        Pattern("shopping.taobao", "淘宝", "shopping", listOf("淘宝", "淘口令"), listOf("com.taobao.taobao")),
        Pattern("shopping.tmall", "天猫", "shopping", listOf("天猫"), listOf("com.tmall.wireless")),
        Pattern("shopping.jd", "京东", "shopping", listOf("京东"), listOf("com.jingdong.app.mall")),
        Pattern("shopping.pdd", "拼多多", "shopping", listOf("拼多多"), listOf("com.xunmeng.pinduoduo")),
        Pattern("shopping.idlefish", "闲鱼", "shopping", listOf("闲鱼"), listOf("com.taobao.idlefish")),
        // 美团外卖与美团共用 dpurl.cn，靠规则名里的「外卖」区分，所以必须排在美团前面
        Pattern(
            "shopping.meituan_waimai", "美团外卖", "shopping", listOf("外卖"),
            listOf("com.sankuai.meituan.takeoutnew"),
        ),
        Pattern("shopping.meituan", "美团", "shopping", listOf("美团"), listOf("com.sankuai.meituan")),
        Pattern("shopping.dianping", "大众点评", "shopping", listOf("点评"), listOf("com.dianping.v1")),
        Pattern("shopping.cainiao", "菜鸟", "shopping", listOf("菜鸟"), listOf("com.cainiao.wireless")),
        Pattern("shopping.1688", "1688", "shopping", listOf("1688"), listOf("com.alibaba.wireless")),
        Pattern("shopping.vipshop", "唯品会", "shopping", listOf("唯品会"), listOf("com.achievo.vipshop")),
        Pattern("shopping.dewu", "得物", "shopping", listOf("得物"), listOf("com.shizhuang.duapp")),
        Pattern("shopping.hema", "盒马", "shopping", listOf("盒马"), listOf("com.wudaokou.hippo")),
        Pattern("shopping.dingdong", "叮咚买菜", "shopping", listOf("叮咚买菜"), listOf("com.yaya.sell")),

        Pattern("social.telegram", "Telegram", "social", listOf("Telegram"), listOf("nu.gpu.nagram", "org.telegram.messenger")),
        Pattern("social.x", "X", "social", emptyList(), listOf("com.twitter.android")),
        Pattern("social.tieba", "百度贴吧", "social", listOf("贴吧"), listOf("com.baidu.tieba")),
        Pattern("social.mi", "小米社区", "social", listOf("小米社区"), listOf("com.xiaomi.vipaccount")),
        Pattern("social.wechat", "微信", "social", listOf("微信"), listOf("com.tencent.mm")),
        Pattern("social.qq", "QQ", "social", listOf("QQ"), listOf("com.tencent.mobileqq")),
        Pattern("social.douban", "豆瓣", "social", listOf("豆瓣"), listOf("com.douban.frodo")),

        Pattern("tool.uc", "UC 浏览器", "tool", listOf("UC浏览器", "UC 浏览器"), listOf("com.UCMobile")),
        Pattern("tool.browser", "浏览器", "tool", listOf("浏览器"), listOf("com.microsoft.emmx", "com.android.chrome")),
        Pattern("tool.coolapk", "酷安", "tool", listOf("酷安"), listOf("com.coolapk.market")),
        Pattern("tool.express", "快递100", "shopping", listOf("快递"), listOf("com.Kingdee.Express")),
        Pattern("tool.amap", "高德地图", "tool", listOf("高德"), listOf("com.autonavi.minimap")),
        // 关键词避开单独的「百度」：网盘、贴吧都带这两个字，靠包名兜住搜索 App
        Pattern("tool.baidu", "百度", "tool", listOf("百度APP", "百度搜索", "百度一下"), listOf("com.baidu.searchbox")),
        Pattern("tool.baidumap", "百度地图", "tool", listOf("百度地图"), listOf("com.baidu.BaiduMap")),
        Pattern("tool.railway", "铁路12306", "tool", listOf("12306"), listOf("com.MobileTicket")),
        Pattern("tool.ctrip", "携程", "tool", listOf("携程"), listOf("ctrip.android.view")),
        Pattern("tool.fliggy", "飞猪", "tool", listOf("飞猪"), listOf("com.taobao.trip")),
        Pattern("tool.qunar", "去哪儿", "tool", listOf("去哪儿"), listOf("com.Qunar")),
        Pattern("other.kurobbs", "库街区", "other", listOf("库街区"), listOf("com.kurogame.kjq")),
        Pattern("other.miyoushe", "米游社", "other", listOf("米游社"), listOf("com.mihoyo.hyperion")),
        Pattern("other", "其他", "other", emptyList(), emptyList()),
    )

    fun defaultGroups(): List<RuleGroupDef> = patterns.mapIndexed { index, pattern ->
        RuleGroupDef(pattern.id, pattern.name, pattern.categoryId, index)
    }

    /**
     * 包名 → 内置中文名，只用于「应用没装」时的界面显示。
     *
     * 以前没装就退回规则名括号里的内容，可括号里经常写的是「（第二优先级）」这种备注，
     * 结果列表上直接显示成「第三优先级」。这里先按内置表兜底，括号别名只当最后手段。
     */
    fun displayNameForPackage(packageName: String): String? {
        if (packageName.isBlank()) return null
        val pattern = patterns.firstOrNull { packageName in it.packages } ?: return null
        return pattern.name.ifBlank { null }
    }

    /**
     * 组内按 App 分层的固定顺序，靠前的就是第一优先级。
     * 例：B站 = PiliPlus → 官方 → 国际版；抖音 = 抖音 → 抖音极速版。
     */
    private val packageOrders: Map<String, List<String>> = mapOf(
        "media.bilibili" to listOf("com.example.piliplus", "tv.danmaku.bili", "com.bilibili.app.in"),
        "media.douyin" to listOf("com.ss.android.ugc.aweme", "com.ss.android.ugc.aweme.lite"),
        // 磁力/电驴是自己一条三层链：115 → 云取 → 迅雷。以前这条链只认规则里存下来的 priority，
        // 规则包不带 priority（手写、别人给的）就整组塌成并列，跳转顺序全看数组谁在前
        "tool.magnet" to listOf(IRON_PACKAGE, YUNGET_PACKAGE, XUNLEI_PACKAGE),
    )

    fun priorityOrderOf(groupKey: String?): List<String> = groupKey?.let { packageOrders[it] }.orEmpty()

    private const val IRON_PACKAGE = "com.ylmf.androidclient"
    private const val YUNGET_PACKAGE = "com.yunget.app"
    private const val XUNLEI_PACKAGE = "com.xunlei.downloadprovider"
    private val BROWSER_PACKAGES = setOf("com.microsoft.emmx", "com.android.chrome")

    /**
     * 「云取」这层聚合解析 App 认两种写法：包名，或者规则名里带「云取」。
     *
     * 两处判定（内置层推导、网盘链合并）以前各抄一份，改一处漏一处就会出现
     * 「列表说它在第二层、合并时又当成第一层」。统一收到这里。
     */
    fun isCloudFetchRule(rule: RuleConfig): Boolean =
        rule.target.packageName == YUNGET_PACKAGE || rule.name.contains("云取")

    /**
     * 网盘链的「浏览器兜底」层：Chrome / Edge，或者规则名里写了浏览器。
     *
     * 这个判定原来是两份：内置层推导 [inferTier] 里一份，[RuleRepository] 读规则时
     * 合并旧网盘分组又抄一份。改一处漏一处就会让列表上的层号和合并后的顺序对不上，
     * 所以和 [isCloudFetchRule] 一样统一收到这里。
     */
    fun isBrowserFallback(rule: RuleConfig): Boolean =
        rule.target.packageName in BROWSER_PACKAGES ||
            rule.name.contains("浏览器") ||
            rule.name.contains("Edge", ignoreCase = true)

    /**
     * 内置优先级层：不看规则文件里存的 priority，纯按「组 + 包名」推导，导入/重装后也能自愈。
     * - 有固定 App 顺序的组（B站、抖音）：按顺序表位置分层，表外的排最后。
     * - 网盘链：聚合解析（云取）= 1 → 官方网盘 = 2 → 浏览器兜底 = 3。
     * - 其余组返回 0，表示「没有内置层，按现有顺序并列」。
     */
    fun inferTier(groupKey: String?, rule: RuleConfig): Int {
        val order = priorityOrderOf(groupKey)
        if (order.isNotEmpty()) {
            val index = order.indexOf(rule.target.packageName)
            return if (index >= 0) index + 1 else order.size + 1
        }
        val isNetdisk = groupKey == NETDISK_CHAIN || groupKey?.startsWith("$NETDISK_CHAIN.") == true
        if (!isNetdisk) return 0
        return when {
            isCloudFetchRule(rule) -> 1
            isBrowserFallback(rule) -> 3
            else -> 2
        }
    }

    /** 根据规则名与包名推断所属分组。网盘类统一归到同一条优先级链里。 */
    fun inferGroupKey(rule: RuleConfig): String {
        for (pattern in patterns) {
            if (pattern.keywords.any { rule.name.contains(it, ignoreCase = true) }) return chainGroupOf(pattern.id)
        }
        val packageName = rule.target.packageName
        if (packageName.isNotBlank()) {
            for (pattern in patterns) {
                if (pattern.packages.any { it.equals(packageName, ignoreCase = true) }) return chainGroupOf(pattern.id)
            }
        }
        return UNGROUPED
    }

    /**
     * 内置 id → 内置组名。只用来「按名字认回用户自己那份分组表里同名的组」：
     * 用户把组删掉又新建过一个同名组时，id 会换掉，[inferGroupKey] 吐出来的老 id 就对不上了。
     */
    fun builtinNameOf(groupKey: String): String? =
        patterns.firstOrNull { chainGroupOf(it.id) == groupKey }?.name?.takeIf { it.isNotBlank() }

    /** 网盘各平台不再各占一组，统一并到 NETDISK_CHAIN 下按优先级分层。 */
    private fun chainGroupOf(patternId: String): String =
        if (patternId.startsWith("netdisk.")) NETDISK_CHAIN else patternId
}

/**
 * 保证兜底分组「其他」在表里。
 *
 * 规则没挂组（`groupKey` 为 null，或者指向一个已经被删掉的组）时，列表按
 * [DefaultRuleGroups.UNGROUPED] 归堆。归堆这一步只在渲染时兜底，分组表里若没有这个组，
 * `groupedRuleItems` 就按分组表遍历、永远碰不到这一堆——这些规则在库里好好的、运行时照旧生效，
 * 界面上却一条都不显示，页面上也不会有空态提示（规则集本身不空）。
 *
 * 分组表里能少掉这个组有两条路：分组管理里可以删任何一组（包括「其他」），
 * 以及从别的设备导入一份当初就这么丢过的分组表。两条都在读的时候补回来，比事后修数据稳。
 *
 * 顺带把「大类认不出来」的分组也挪回兜底大类（[remapUnknownCategories]）：
 * 两个毛病都是「表里的指向不存在，渲染时整批不显示」。
 */
internal fun ensureFallbackGroup(config: RuleGroupConfig): RuleGroupConfig {
    val fixed = remapUnknownCategories(config)
    if (fixed.groups.any { it.id == DefaultRuleGroups.UNGROUPED }) return fixed
    // 大类跟着分组表走：正常都有「其他」这一大类，万一没有就落到第一个大类，总比挂一个不存在的大类强
    val categoryId = fallbackCategoryOf(fixed)
    val sort = (fixed.groups.filter { it.categoryId == categoryId }.maxOfOrNull { it.sort } ?: 0) + 10
    val name = DefaultRuleGroups.builtinNameOf(DefaultRuleGroups.UNGROUPED) ?: "其他"
    return fixed.copy(
        groups = fixed.groups + RuleGroupDef(DefaultRuleGroups.UNGROUPED, name, categoryId, sort),
    )
}

/** 认不出来的大类落到哪儿：优先「其他」大类，其次排在最前的大类。 */
private fun fallbackCategoryOf(config: RuleGroupConfig): String =
    config.categories.firstOrNull { it.id == DefaultRuleGroups.UNGROUPED }?.id
        ?: config.categories.minByOrNull { it.sort }?.id
        ?: DefaultRuleGroups.UNGROUPED

/**
 * 分组挂的大类不存在时，把它挪到兜底大类。
 *
 * 和上一处的「其他」是同一类毛病，只是高一层：列表是「大类 → 分组」两层遍历渲染的，
 * 分组的大类认不出来，这一整组连同组里的规则就一起不显示了——库里还在、运行时照旧生效。
 * 走到这里的两条路都是外来数据：整包导入一份别处来的分组表（`importText` 整份覆盖，不做校验），
 * 或者手工改过 `rule_groups.json`。规则包那条路早在 [RuleGroupRepository.merge] 里做过同样的兜底，
 * 这里补齐整包恢复这一侧。
 */
internal fun remapUnknownCategories(config: RuleGroupConfig): RuleGroupConfig {
    val known = config.categories.map { it.id }.toSet()
    if (known.isEmpty() || config.groups.all { it.categoryId in known }) return config
    val fallback = fallbackCategoryOf(config)
    if (fallback !in known) return config
    return config.copy(
        groups = config.groups.map { group ->
            if (group.categoryId in known) group else group.copy(categoryId = fallback)
        },
    )
}

/**
 * 分组的持久化：`rule_groups.json` 存在就按用户的改动来，不存在则用内置表初始化。
 * 只做「读全量、写全量」，改名/加组/删组都由 UI 直接改这份配置。
 */
class RuleGroupRepository(private val context: Context) {
    fun read(): RuleGroupConfig {
        val file = context.filesDir.resolve(FILE_NAME)
        if (!file.exists()) {
            return ensureFallbackGroup(
                RuleGroupConfig(DefaultRuleGroups.categories, DefaultRuleGroups.defaultGroups()),
            )
        }
        val parsed = AtomicWrite.read(file) { text -> runCatching { parse(text) }.getOrNull() }
        return ensureFallbackGroup(
            if (parsed == null || parsed.groups.isEmpty()) {
                RuleGroupConfig(DefaultRuleGroups.categories, DefaultRuleGroups.defaultGroups())
            } else {
                parsed
            },
        )
    }

    /**
     * 导出分组配置。
     *
     * 分组存在独立文件 `rule_groups.json` 里，规则那一份 JSON 只记 `groupKey` 字符串；
     * 整包备份如果只带规则，换机后规则就全成了「未分组」，自定义的分组名和顺序也一起丢。
     */
    fun exportText(): String = toJson(read()).toString()

    /**
     * 导入分组配置。整份覆盖，不是合并：分组是有序列表，合并会留下两份同名同 id 的组。
     * 文件读不出来返回 false，调用方据此决定是「整包成功」还是「只恢复了设置和规则」。
     */
    fun importText(text: String): Boolean = runCatching {
        val config = parse(text)
        if (config.groups.isEmpty()) return false
        persist(config)
        true
    }.getOrDefault(false)

    /**
     * 合并规则包里带的分组：只补本地没有的（同 id 或同名都算有），已有的名字和顺序一概不动。
     *
     * 跟 [importText] 的整份覆盖不一样：规则包是「增量合并」语义，对方设备上的分组表
     * 不该被一份分享包整体顶掉。新组接在本大类末尾（sort 取当前最大值 +10，留出插空余量），
     * 大类认不出来就落到「其他」，总比挂着一个不存在的大类强。
     *
     * @return 真正新建的组数
     */
    fun merge(newGroups: List<RuleGroupDef>): Int {
        if (newGroups.isEmpty()) return 0
        val config = read()
        val pending = RuleTransfer.pendingGroups(newGroups, config.groups)
        if (pending.isEmpty()) return 0
        val knownCategories = config.categories.map { it.id }.toSet()
        val nextSort = config.groups.groupBy { it.categoryId }
            .mapValues { (_, groups) -> groups.maxOf { it.sort } }
            .toMutableMap()
        val added = pending.map { group ->
            val categoryId = if (group.categoryId in knownCategories) group.categoryId else DefaultRuleGroups.UNGROUPED
            val sort = (nextSort[categoryId] ?: 0) + 10
            nextSort[categoryId] = sort
            group.copy(categoryId = categoryId, sort = sort)
        }
        persist(config.copy(groups = config.groups + added))
        return added.size
    }

    fun persist(config: RuleGroupConfig) {
        AtomicWrite.write(context.filesDir.resolve(FILE_NAME), toJson(config).toString(2))
    }

    /** 改分组名。id 不存在或新名为空返回 false。 */
    fun rename(groupId: String, name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return false
        val config = read()
        if (config.groups.none { it.id == groupId }) return false
        persist(
            config.copy(
                groups = config.groups.map { group ->
                    if (group.id == groupId) group.copy(name = trimmed) else group
                },
            ),
        )
        return true
    }

    /**
     * 删分组。组里的规则不删：`groupKey` 指向不存在的组时，列表本来就按「未分组」兜底。
     */
    fun delete(groupId: String): Boolean {
        val config = read()
        if (config.groups.none { it.id == groupId }) return false
        persist(config.copy(groups = config.groups.filterNot { it.id == groupId }))
        return true
    }

    /**
     * 在同一大类里前后挪一位。
     *
     * 挪完把这一类的 sort 重新压平：内置表的 sort 是带间隔的，直接交换两个 sort 值
     * 会和第三组的间隔撞上，顺序就变得不确定。
     */
    fun move(groupId: String, delta: Int): Boolean {
        val config = read()
        val target = config.groups.firstOrNull { it.id == groupId } ?: return false
        val sameCategory = config.groups.filter { it.categoryId == target.categoryId }.sortedBy { it.sort }
        val index = sameCategory.indexOfFirst { it.id == groupId }
        val swapIndex = index + delta
        if (index < 0 || swapIndex !in sameCategory.indices) return false
        val reordered = sameCategory.toMutableList()
        val tmp = reordered[index]
        reordered[index] = reordered[swapIndex]
        reordered[swapIndex] = tmp
        val newSorts = reordered.mapIndexed { position, group -> group.id to position }.toMap()
        persist(
            config.copy(
                groups = config.groups.map { group ->
                    newSorts[group.id]?.let { group.copy(sort = it) } ?: group
                },
            ),
        )
        return true
    }

    private fun toJson(config: RuleGroupConfig): JSONObject {
        val root = JSONObject().put("version", 1)
        root.put("categories", JSONArray().also { array ->
            config.categories.forEach { category ->
                array.put(
                    JSONObject()
                        .put("id", category.id)
                        .put("name", category.name)
                        .put("sort", category.sort),
                )
            }
        })
        root.put("groups", JSONArray().also { array ->
            config.groups.forEach { group ->
                array.put(
                    JSONObject()
                        .put("id", group.id)
                        .put("name", group.name)
                        .put("categoryId", group.categoryId)
                        .put("sort", group.sort),
                )
            }
        })
        return root
    }

    /**
     * 把已有分组对齐到内置表：内置表调整了某个组的大类或名称（例如「快递100」从工具类挪到购物类），
     * 老设备的 `rule_groups.json` 也会跟着变，不需要重新导入规则。
     */
    fun realignBuiltins(): Boolean {
        val config = read()
        val builtins = DefaultRuleGroups.defaultGroups().associateBy { it.id }
        var changed = false
        val groups = config.groups.map { group ->
            val builtin = builtins[group.id] ?: return@map group
            if (builtin.categoryId == group.categoryId) {
                group
            } else {
                changed = true
                group.copy(categoryId = builtin.categoryId, name = builtin.name)
            }
        }
        if (!changed) return false
        persist(config.copy(groups = groups))
        return true
    }

    private fun parse(text: String): RuleGroupConfig {
        val root = JSONObject(text)
        val categories = root.optJSONArray("categories")?.let { array ->
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    add(
                        RuleCategoryDef(
                            id = item.optString("id"),
                            name = item.optString("name"),
                            sort = item.optInt("sort", index),
                        ),
                    )
                }
            }
        }.orEmpty()

        val groups = root.optJSONArray("groups")?.let { array ->
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    add(
                        RuleGroupDef(
                            id = item.optString("id"),
                            name = item.optString("name"),
                            categoryId = item.optString("categoryId"),
                            sort = item.optInt("sort", index),
                        ),
                    )
                }
            }
        }.orEmpty()

        return RuleGroupConfig(
            categories = categories.ifEmpty { DefaultRuleGroups.categories },
            groups = groups,
        )
    }

    companion object {
        const val FILE_NAME = "rule_groups.json"
    }
}