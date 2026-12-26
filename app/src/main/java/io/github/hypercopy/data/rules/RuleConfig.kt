package io.github.hypercopy.data.rules

import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class RuleConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val category: RuleCategory = RuleCategory.Link,
    val enabled: Boolean = true,
    val actionMode: RuleActionMode = RuleActionMode.ParseAndOpen,
    val matchRegex: String,
    val parameterRegex: String,
    val triggerRegexes: List<String> = emptyList(),
    val extractionRegexes: List<String> = emptyList(),
    val parseAfterRedirect: Boolean = false,
    val target: RuleTarget,
    val clearClipboardAfterJump: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    /** 规则内容最后一次变化的毫秒时间戳；0 表示没记录（老规则包）。 */
    val updatedAt: Long = 0L,
    /** 所属分组（平台），为空时按规则名/包名自动推断。组内顺序就是优先级。 */
    val groupKey: String? = null,
    /**
     * 优先级层级，1 起。同一层可以放多个候选 App（如「云取」「云溪」都是第一优先级）：
     * 层内按顺序找一个已安装的，都没装才落到下一层。0 表示未显式指定，按顺序逐条成层。
     */
    val priority: Int = 0,
    /**
     * 这条规则跳到目标 App 时用小窗打开（默认全屏）。
     *
     * 系统超级岛的按钮只投递点击、拿不到长按，所以「点按全屏、长按小窗」在系统层做不出来；
     * 按规则配是最接近的粒度——同一个 App 从不同规则跳进来可以是两种开法。
     * 写进规则包时只在为 true 时落一个 `smallWindow` 字段，老规则包读出来是 false，行为不变。
     */
    val smallWindow: Boolean = false,
)

enum class RuleCategory(val value: String) {
    Link("link"),
    Text("text"),
    Address("address"),
    Express("express"),
}

enum class RuleActionMode(val value: String) {
    ParseAndOpen("parse_and_open"),
    DirectOpen("direct_open"),
    WebViewResolveAndOpen("webview_resolve_and_open"),
}

data class RuleTarget(
    val type: RuleTargetType,
    val template: String,
    val packageName: String = "",
    val action: String = Intent.ACTION_VIEW,
    /**
     * 直达界面：`包名/类名`（ComponentName.flattenToString 的形态）。
     *
     * 只写包名时，跳转由目标 App 自己决定落在哪个页面；写上组件就能钉到某个页面，
     * 例如 115 的云下载页。老规则包没有这个字段，读出来是空串，行为不变。
     */
    val component: String = "",
)

enum class RuleTargetType(val value: String) {
    Url("url"),
    Intent("intent"),
}

fun RuleConfig.toJson(): JSONObject = JSONObject()
    .put("id", id)
    .put("name", name)
    .put("category", category.value)
    .put("enabled", enabled)
    .put("actionMode", actionMode.value)
    .put("matchRegex", matchRegex)
    .put("parameterRegex", parameterRegex)
    .put("triggerRegexes", triggerRegexes.toJsonArray())
    .put("extractionRegexes", extractionRegexes.toJsonArray())
    .put("parseAfterRedirect", parseAfterRedirect)
    .also { json -> if (clearClipboardAfterJump) json.put("clearClipboardAfterJump", true) }
    .also { json -> if (!groupKey.isNullOrBlank()) json.put("groupKey", groupKey) }
    .also { json -> if (priority > 0) json.put("priority", priority) }
    .also { json -> if (smallWindow) json.put("smallWindow", true) }
    .put("target", target.toJson())
    .put("createdAt", createdAt)
    .also { json -> if (updatedAt > 0) json.put("updatedAt", updatedAt) }

private fun List<String>.toJsonArray(): JSONArray = JSONArray().also { array ->
    filter { it.isNotBlank() }.forEach { array.put(it) }
}

fun RuleTarget.toJson(): JSONObject = JSONObject()
    .put("type", type.value)
    .put("template", template)
    .put("packageName", packageName)
    .put("action", action)
    .also { json -> if (component.isNotBlank()) json.put("component", component) }

fun ruleConfigFromJson(json: JSONObject): RuleConfig {
    val category = ruleCategoryFromValue(json.optString("category"))
    return RuleConfig(
        id = json.optString("id", UUID.randomUUID().toString()),
        name = json.optString("name", ""),
        category = category,
        enabled = json.optBoolean("enabled", true),
        actionMode = normalizedActionMode(category, ruleActionModeFromValue(json.optString("actionMode"))),
        matchRegex = json.optString("matchRegex"),
        parameterRegex = json.optString("parameterRegex"),
        triggerRegexes = json.optStringArray("triggerRegexes"),
        extractionRegexes = json.optStringArray("extractionRegexes"),
        parseAfterRedirect = json.optBoolean("parseAfterRedirect", false),
        target = ruleTargetFromJson(json.optJSONObject("target") ?: JSONObject()),
        clearClipboardAfterJump = json.optBoolean("clearClipboardAfterJump", false),
        createdAt = json.optLong("createdAt", System.currentTimeMillis()),
        updatedAt = json.optLong("updatedAt", 0L),
        groupKey = json.optString("groupKey").takeIf { it.isNotBlank() },
        priority = json.optInt("priority", 0),
        smallWindow = json.optBoolean("smallWindow", false),
    )
}

/**
 * 「先用无头 WebView 解析一跳」只对链接类规则有意义——编辑页一直只让链接类选它，
 * 保存时也一直是「非链接一律落回直接打开」。但这条规矩以前只写在保存那一处：
 * 规则包、备份导入、老版本数据里若带着「文本类 + WebView 解析」，运行时按 actionMode
 * 照跑（真的拿 WebView 去加载一段普通文字），编辑页打开却显示「直接打开」，
 * 用户看到的和实际执行的不是一回事。现在读写两侧共用这一个判断。
 */
fun normalizedActionMode(category: RuleCategory, actionMode: RuleActionMode): RuleActionMode =
    if (category == RuleCategory.Link) actionMode else RuleActionMode.DirectOpen

private fun JSONObject.optStringArray(name: String): List<String> {
    val array = optJSONArray(name) ?: return emptyList()
    return buildList {
        for (index in 0 until array.length()) {
            val value = array.optString(index)
            if (value.isNotBlank()) add(value)
        }
    }
}

fun ruleCategoryFromValue(value: String): RuleCategory = when (value) {
    RuleCategory.Text.value -> RuleCategory.Text
    RuleCategory.Address.value -> RuleCategory.Address
    RuleCategory.Express.value -> RuleCategory.Express
    else -> RuleCategory.Link
}

fun ruleActionModeFromValue(value: String): RuleActionMode = when (value) {
    RuleActionMode.DirectOpen.value -> RuleActionMode.DirectOpen
    RuleActionMode.WebViewResolveAndOpen.value -> RuleActionMode.WebViewResolveAndOpen
    else -> RuleActionMode.ParseAndOpen
}

fun ruleTargetFromJson(json: JSONObject): RuleTarget {
    val type = when (json.optString("type")) {
        RuleTargetType.Intent.value -> RuleTargetType.Intent
        else -> RuleTargetType.Url
    }
    val target = RuleTarget(
        type = type,
        template = json.optString("template"),
        packageName = json.optString("packageName"),
        action = json.optString("action", Intent.ACTION_VIEW),
        component = json.optString("component"),
    )
    // 解析的时候就把「钉着别的 App 的界面」清掉：规则包、备份、云端规则、磁盘上的老规则
    // 全从这里进内存，一处收口比导入/导出/体检各修一遍可靠——这也是导出侧的清理，
    // 因为导出写的是内存里这份解析结果
    return if (target.componentFitsPackage()) target else target.copy(component = "")
}

/**
 * 把目标换成另一个 App，顺手处理掉只对旧 App 成立的「钉住界面」。
 *
 * [RuleTarget.component] 的写法是 `包名/类名`，钉的是某个 App 里的某一页（比如 115 的云下载页）。
 * 规则原来钉着 A 的那一页，用户把目标换成 B 之后若还留着 A 的组件，
 * [launchIntentFor] 是「组件优先、不再 setPackage」，结果就是换了应用还是打开 A，
 * 而列表上早已显示 B —— 看起来像「批量换应用没生效」。
 *
 * 编辑页选包名时一直是这个口径（选到的包名和原来不同就把类名清空），
 * 批量换应用、补候选应用这两条批量路径按同一条规矩来。
 */
fun RuleTarget.forPackage(packageName: String): RuleTarget {
    if (this.packageName == packageName) return this
    return copy(packageName = packageName, component = component.takeIf { componentFitsPackage(packageName) }.orEmpty())
}

/**
 * 这条规则钉的界面是不是落在它自己的目标包里。
 *
 * `component` 写成 `包名/类名`。包名和组件前缀对不上（A 的页面挂在 B 的规则上）时，
 * [launchIntentFor] 会优先按组件启动 —— 起的是 A；A 没装就直接 ActivityNotFound，
 * 而规则列表上写的是 B，用户看不出问题出在数据上。这种残留在老版本批量换应用时会产生，
 * 再通过规则包导出传到别的设备，所以在解析规则的那一处统一清掉，别指望每个入口各自兜。
 */
internal fun RuleTarget.componentFitsPackage(packageName: String = this.packageName): Boolean =
    component.isNotBlank() && packageName.isNotBlank() && component.substringBefore('/') == packageName

/** 规则包当前格式版本：2 起带 schemaVersion 与每条规则的 updatedAt，方便做增量更新。 */
const val RULES_SCHEMA_VERSION = 2

fun rulesToJson(rules: List<RuleConfig>): String {
    val root = JSONObject()
    val items = JSONArray()
    rules.forEach { items.put(it.toJson()) }
    return root
        .put("schemaVersion", RULES_SCHEMA_VERSION)
        .put("version", RULES_SCHEMA_VERSION)
        .put("rules", items)
        .toString(2)
}

fun rulesFromJson(text: String): List<RuleConfig> {
    if (text.isBlank()) return emptyList()
    val trimmed = text.trim()
    if (trimmed.startsWith("[")) return rulesFromJsonArray(JSONArray(trimmed))

    val root = JSONObject(trimmed)
    val items = root.optJSONArray("rules") ?: return listOf(ruleConfigFromJson(root))
    return rulesFromJsonArray(items)
}

private fun rulesFromJsonArray(items: JSONArray): List<RuleConfig> {
    return buildList {
        for (index in 0 until items.length()) {
            val item = items.optJSONObject(index) ?: continue
            add(ruleConfigFromJson(item))
        }
    }
}

/**
 * 按顺序推导每一条规则的生效优先级层号（1 起）。
 * 优先用显式 priority；没写的规则先按内置 App 顺序推导（[DefaultRuleGroups.inferTier]），
 * 仍然推不出来（普通组）就沿用当前层，所以同一个组里的多条规则默认是并列候选。
 */
fun List<RuleConfig>.effectivePriorities(): List<Int> {
    var current = 1
    return map { rule ->
        val explicit = rule.priority
        val inferred = if (explicit > 0) explicit else DefaultRuleGroups.inferTier(rule.groupKey, rule)
        current = if (inferred > 0) inferred else current
        current
    }
}
