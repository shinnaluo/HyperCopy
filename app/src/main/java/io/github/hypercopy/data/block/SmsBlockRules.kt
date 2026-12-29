package io.github.hypercopy.data.block

import android.content.Context
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.AtomicWrite
import org.json.JSONArray
import org.json.JSONObject

/** 一条黑名单按什么比对。 */
enum class BlockTarget {
    /** 完整号码（11 位手机号这种，要一模一样）。 */
    Sender,

    /** 号段前缀：`1069` 这类营销短号的整段都在这个前缀下。 */
    Segment,

    /** 号码命中正则（各运营商的长号格式差异太大时的兜底）。 */
    SenderRegex,

    /** 正文命中正则（「退订回T」这类营销尾巴）。 */
    ContentRegex,
}

/** 命中之后做什么。 */
enum class BlockAction {
    /** 只记一条拦截记录，短信照常进系统、照常量验证码。 */
    Record,

    /** 记一条，并且不再往下走（不提取验证码、不弹通知）。 */
    Skip,
}

/**
 * 一条拦截规则。
 *
 * [pattern] 的含义随 [target] 变：号码、号段前缀、正则三种都是**针对发送方**或正文，
 * 比对前统一把号码里的空格、`+86`、横线去掉，否则同一条规则在「1069 0000」和「+8610690000」上表现不一样。
 */
data class SmsBlockRule(
    val id: String,
    val target: BlockTarget,
    val pattern: String,
    val action: BlockAction = BlockAction.Skip,
    val enabled: Boolean = true,
    /** 规则备注，只给人看。 */
    val note: String = "",
)

/**
 * 短信拦截配置。
 *
 * [senders] 是白名单：号码或号段在里面就一律放行，哪怕同时命中了黑名单。
 * 白名单优先是刻意的——把银行、公司短号误拦掉，用户会以为「验证码收不到了」，
 * 而少拦一条营销短信最多只是多看一眼通知。
 */
data class SmsBlockConfig(
    val enabled: Boolean = false,
    val rules: List<SmsBlockRule> = emptyList(),
    val whitelist: List<String> = emptyList(),
)

/** 命中的结果。 */
data class SmsBlockHit(val rule: SmsBlockRule, val action: BlockAction)

/**
 * 拦截规则存一份 JSON（不是列表），整份读、整份写。
 *
 * 规则和验证码规则不一样：它只有几条到几十条，写盘只在页面改规则/恢复备份时发生；
 * 读在短信进门的热路径上（[SmsIntake.wanted] 和 [SmsIntake.handle] 各读一次），所以
 * 首次读或写盘成功之后走进程内缓存，不再每条短信重复读文件、解析 JSON。用一份对象文件
 * 最省事，也免得再引一套「分组/排序」的基础设施。
 */
class SmsBlockRepository(private val context: Context) {

    fun read(): SmsBlockConfig {
        CACHE?.let { return it }
        synchronized(CACHE_LOCK) {
            CACHE?.let { return it }
            val file = context.filesDir.resolve(FILE_NAME)
            val parsed = AtomicWrite.read(file) { text -> runCatching { parse(JSONObject(text)) }.getOrNull() }
            val loaded = parsed ?: SmsBlockConfig()
            CACHE = loaded
            return loaded
        }
    }

    /** 整体覆盖写。写入失败返回 false，调用方要如实告诉用户，不要假装存上了；失败时旧缓存保留。 */
    @Synchronized
    fun write(config: SmsBlockConfig): Boolean {
        val ok = runCatching {
            AtomicWrite.write(context.filesDir.resolve(FILE_NAME), toJson(config).toString())
        }.onFailure { HyperLog.w(TAG, "write block config failed: ${it.message}") }
            .getOrDefault(false)
        if (ok) CACHE = config
        return ok
    }

    private fun parse(json: JSONObject): SmsBlockConfig {
        val rules = mutableListOf<SmsBlockRule>()
        json.optJSONArray("rules")?.let { array ->
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val pattern = item.optString("pattern")
                if (pattern.isBlank()) continue
                rules += SmsBlockRule(
                    id = item.optString("id").ifBlank { "block-$index" },
                    target = runCatching { BlockTarget.valueOf(item.optString("target", "Sender")) }
                        .getOrDefault(BlockTarget.Sender),
                    pattern = pattern,
                    action = runCatching { BlockAction.valueOf(item.optString("action", "Skip")) }
                        .getOrDefault(BlockAction.Skip),
                    enabled = item.optBoolean("enabled", true),
                    note = item.optString("note"),
                )
            }
        }
        val whitelist = buildList {
            json.optJSONArray("whitelist")?.let { array ->
                for (index in 0 until array.length()) {
                    array.optString(index).takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        }
        return SmsBlockConfig(
            enabled = json.optBoolean("enabled", false),
            rules = rules,
            whitelist = whitelist,
        )
    }

    private fun toJson(config: SmsBlockConfig): JSONObject = JSONObject().apply {
        put("enabled", config.enabled)
        put(
            "rules",
            JSONArray().apply {
                config.rules.forEach { rule ->
                    put(
                        JSONObject().apply {
                            put("id", rule.id)
                            put("target", rule.target.name)
                            put("pattern", rule.pattern)
                            put("action", rule.action.name)
                            put("enabled", rule.enabled)
                            if (rule.note.isNotBlank()) put("note", rule.note)
                        },
                    )
                }
            },
        )
        put("whitelist", JSONArray().apply { config.whitelist.forEach { put(it) } })
    }

    /**
     * 整份拦截配置导出成 JSON，给整包备份用。
     *
     * 它存在 filesDir 里、不在 prefs 里，所以整包备份不带这一段的话，
     * 换机之后黑名单、白名单、关键词规则会一起消失——用户还得凭记忆重配一遍。
     */
    fun exportJson(): JSONObject = runCatching {
        JSONObject(context.filesDir.resolve(FILE_NAME).readText())
    }.getOrElse { toJson(read()) }

    /**
     * 用备份里那一段覆盖本地。解析不出来就原样返回 false，不动本地文件——
     * 宁可这次恢复跳过这一段，也不能把用户现存的拦截规则写成空。
     */
    fun importJson(root: JSONObject): Boolean = runCatching {
        // 复用 write(config)：写盘成没成要如实返回，不能把 AtomicWrite.write 的 false 丢掉，
        // 否则磁盘满/只读时这一段也被算作「已恢复」，坏段数不进 failedSections
        write(parse(root))
    }.onFailure { HyperLog.w(TAG, "import block config failed: ${it.message}") }
        .getOrDefault(false)

    private companion object {
        const val FILE_NAME = "hypercopy_sms_block.json"
        const val TAG = HyperLog.TAG

        /**
         * 进程内共享一份缓存：本类在通知监听常驻、拦截设置页、整包备份各会被 new 一个实例，
         * 挂实例缓存的话页面改完规则、监听侧要等进程重启才生效，跟「下一条短信就用新规则」相反。
         * 写盘成功才更新缓存；读盘解析不出就先缓存空配置，等下一次写盘刷新。
         */
        @Volatile
        private var CACHE: SmsBlockConfig? = null

        private val CACHE_LOCK = Any()
    }
}