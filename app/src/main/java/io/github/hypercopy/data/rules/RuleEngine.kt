package io.github.hypercopy.data.rules

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import io.github.hypercopy.withinWindow

data class RuleMatch(val rule: RuleConfig, val parameters: Map<String, String>, val intent: Intent)

/** 命中的规则；parse_and_open 时附带已解析出的参数与 Intent。 */
data class ResolvedRule(val rule: RuleConfig, val match: RuleMatch?)

/**
 * 规则 + 已编译的正则。
 *
 * 一次复制要拿 74 条规则挨个试，原来每条都要 `triggerPatterns()` 拼一次列表、再逐条查正则缓存，
 * 光分配就上百次。规则集不变时编译结果可以一直用，这里按「规则列表实例」做一次性缓存，
 * 列表换了（增删改规则）才重新编译。
 */
internal class CompiledRule(
    val rule: RuleConfig,
    /** 与 triggerPatterns() 一一对应，编译失败的位置是 null（该条永不命中）。 */
    val triggers: List<TriggerMatcher?>,
    /** 与 extractionPatterns() 一一对应，null 表示该条编译失败，跳过但保留序号。 */
    val extractions: List<Regex?>,
) {
    fun matches(text: String): Boolean {
        if (triggers.isEmpty()) return true
        return triggers.any { it != null && it.matches(text) }
    }

    fun extract(text: String): Map<String, String> = extractParameters(text, extractions)
}

/**
 * 一批规则和它的编译结果，捆成一个不可变对象。
 *
 * 以前是 `compiledSource` 和 `compiledCache` 两个 volatile 字段各写一次：编译线程刚写完 source、
 * 还没写 cache 的瞬间，另一个线程（剪贴板处理和界面各走各的线程）拿到 `source === rules` 成立，
 * 返回的却是**上一批**规则的编译结果——复制一条淘宝链接，跳去的却是上一条规则对应的 App。
 * 合成一个对象后一次赋值，要么全是新的、要么全是旧的，不会再错位。
 */
private class CompiledRules(val source: List<RuleConfig>, val rules: List<CompiledRule>)

@Volatile
private var compiledRules: CompiledRules? = null

internal fun compileRules(rules: List<RuleConfig>): List<CompiledRule> {
    compiledRules?.let { if (it.source === rules) return it.rules }
    val compiled = rules.map(::compileRule)
    // 并发时两个线程可能各编译一遍，结果等价，后写的赢；不做加锁是因为这里只是缓存
    compiledRules = CompiledRules(rules, compiled)
    return compiled
}

/**
 * 单条规则的编译结果缓存，按**实例身份**记。
 *
 * 上面按「规则列表实例」缓存，对「规则没动」这种情况是最快的，但它怕一种很常见的写法：
 * `orderRulesByUsage` 每次都 `ArrayList` 重建一遍列表。按使用排序一开，每跳一次
 * `usageVersion` 就变，下一次复制拿到的是**新列表**（里面的规则实例还是原来那些），
 * 列表身份缓存必然落空，于是每次复制都要把整库八九十条正则重新编译一遍——几十毫秒的固定开销，
 * 就压在「复制完等岛弹出来」这条路上。
 *
 * 按规则实例缓存后，重排不再触发重编；规则真被改过时是新实例，自然走新编译。
 * 用 IdentityHashMap：这里要的是「同一个对象」，不是内容相等——内容相等与否由缓存自己解决不了的
 * 地方（例如 updatedAt 不同）会白算一遍，但绝不会拿错结果。
 */
private val compiledByRule = java.util.IdentityHashMap<RuleConfig, CompiledRule>(256)
private const val COMPILED_BY_RULE_LIMIT = 512

private fun compileRule(rule: RuleConfig): CompiledRule {
    synchronized(compiledByRule) { compiledByRule[rule]?.let { return it } }
    val compiled = CompiledRule(
        rule = rule,
        triggers = rule.triggerPatterns().map(::compileTriggerMatcher),
        extractions = rule.extractionPatterns().map(::cachedRegex),
    )
    synchronized(compiledByRule) {
        // 规则库换血（导入整包）后会留下一批没人再用的实例；到上限整表清掉，
        // 比维护 LRU 简单，代价只是清空后重新编译一次
        if (compiledByRule.size >= COMPILED_BY_RULE_LIMIT) compiledByRule.clear()
        compiledByRule[rule] = compiled
    }
    return compiled
}

/**
 * 命中了、但目标 App 没装的那第一条规则。
 *
 * [resolveRuleCandidates] 遇到没装的包是直接 `continue` 的（退让链靠这个行为才成立），
 * 于是用户看到的是「复制过去什么都没发生，记录里也空着」——分不清是规则写错了，还是那个
 * App 早被卸载了。这个函数只在候选为空时补一条说明，不改变跳转决策。
 */
fun firstMissingTargetMatch(
    text: String,
    rules: List<RuleConfig>,
    packageManager: PackageManager? = null,
): RuleConfig? {
    // 没有 PackageManager 就无从判断装没装，宁可不说话也不要误报
    if (packageManager == null) return null
    return compileRules(rules).firstOrNull { compiled ->
        val rule = compiled.rule
        // 先算便宜的：正则在内存里跑，`isInstalled` 每次缓存过期（60 秒）都要跨进程问一遍。
        // 以前两件事的顺序反着来，一条谁都不匹配的链接会把整库带包名的规则挨个问一遍，
        // 一次复制白花几十次 IPC——而这一步本来就是「候选为空」时的一条说明，慢在这里最不值
        rule.enabled &&
            rule.target.packageName.isNotBlank() &&
            compiled.matches(text) &&
            !rule.target.isInstalled(packageManager)
    }?.rule
}

/**
 * 同一条链接的候选链：从命中规则往下继续试，凑出「还能跳去哪儿」。
 *
 * 运行时只要一条，[resolveRuleCandidates] 传 `limit = 1` 命中就停；但用户常常知道「这次不想去云取，想去官方 App」，
 * 而退让链只会在前一条不可用时自动往下走。这里把链摊开，交给岛上的两个按钮和候选页去选。
 *
 * 顺序、过滤条件与「只要一条」的用法完全一致（启用、触发命中、目标已安装、提取到参数），
 * 只是不再提前返回；按目标包去重，一个 App 只出现一次，[limit] 限制条数避免白跑正则。
 *
 * [isGenericBrowser] 用来区分配置里的「浏览器兜底」规则：淘宝短链同时命中「淘宝短链」和
 * `https?://` 兜底时，浏览器不是并列选项——它只是兜底，专属 App 能接就不该出现在岛上。
 * 传进来而不是在这里判包名，是因为「哪些包算通用浏览器」得问 PackageManager，属于调用方的活。
 */
fun resolveRuleCandidates(
    text: String,
    rules: List<RuleConfig>,
    packageManager: PackageManager? = null,
    limit: Int = 3,
    isGenericBrowser: (String) -> Boolean = { false },
): List<ResolvedRule> {
    if (limit <= 0) return emptyList()
    val candidates = mutableListOf<ResolvedRule>()
    val browsers = mutableListOf<ResolvedRule>()
    val seenTargets = HashSet<String>()
    for (compiled in compileRules(rules)) {
        val rule = compiled.rule
        if (!rule.enabled) continue
        if (!compiled.matches(text)) continue
        if (!rule.target.isInstalled(packageManager)) continue
        val candidate = if (rule.actionMode == RuleActionMode.ParseAndOpen) {
            val parameters = compiled.extract(text)
            // 提取不到捕获组就当没命中，继续往下找，保持原有退让行为
            if (compiled.extractions.isNotEmpty() && parameters.none { it.key.startsWith("r") }) continue
            ResolvedRule(rule, RuleMatch(rule, parameters, rule.target.toIntent(parameters + ("input" to text))))
        } else {
            ResolvedRule(rule, null)
        }
        // 同一个 App 只留第一条：同包里换页面属于规则内部的事，不该再占一个候选位
        if (!seenTargets.add(rule.target.packageName.ifBlank { rule.id })) continue
        if (isGenericBrowser(rule.target.packageName)) {
            if (browsers.size < limit) browsers += candidate
            continue
        }
        candidates += candidate
        // 已经凑够专属 App 就没必要再往下扫：浏览器兜底这时一律作废
        if (candidates.size >= limit) break
    }
    // 一条专属规则都没命中才轮到浏览器兜底，和规则库里「最后一层」的写法保持一致
    return candidates.ifEmpty { browsers }
}

/**
 * 二次分发：短链解析出来的真实地址，往往落在**另一条**规则的射程里。
 *
 * 典型链路是「t.cn 短链 → 淘宝商品」「dwz 短链 → 夸克网盘分享」：入口那条规则只负责把短链解开，
 * 真地址该由另一条规则的模板去拼深链。老逻辑解开之后还用入口规则自己拼参数，抽不到就报「解析失败」。
 *
 * 这里直接复用 [resolveRuleCandidates]，所以优先级、分组、同包去重、浏览器兜底的口径一个字都没改；
 * 唯一的过滤是「跳回自己没意义」，所以命中的还是当前这条规则时就当没发生。
 */
fun redispatchRule(
    resolvedUrl: String,
    currentRuleId: String,
    rules: List<RuleConfig>,
    packageManager: PackageManager? = null,
    isGenericBrowser: (String) -> Boolean = { false },
): RuleConfig? = resolveRuleCandidates(
    text = resolvedUrl,
    rules = rules,
    packageManager = packageManager,
    limit = 1,
    isGenericBrowser = isGenericBrowser,
).firstOrNull()?.rule?.takeIf { it.id != currentRuleId }

/**
 * 目标包是否已安装：结果缓存 60 秒。
 * 以前每次命中断言都要跨进程问 PackageManager，一轮复制会问好几次；
 * 装上/卸掉 App 后最多一分钟自动失效，不影响「云取 → 官方 → 浏览器」的退让判断。
 * 目标包没装就当作没命中、继续往下找，所以退让链不用写成一条规则。
 */
private val INSTALLED_CACHE = object : LinkedHashMap<String, Pair<Long, Boolean>>(32, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, Boolean>>): Boolean = size > 128
}

private const val INSTALLED_CACHE_TTL_MILLIS = 60_000L

/**
 * 目标 App 是否被停用（冻结）。
 *
 * 和 [isInstalled] 是两个问题：卸载了 `getApplicationInfo` 会抛，停用了它照样成功——所以冻结的
 * App 在匹配阶段被当成「装了」，候选照出、跳转照发，然后在启动那一步无声失败。系统里用户能
 * 冻结应用的地方越来越多（MIUI/HyperOS 的「暂停使用」、各类冰箱），这个状态值得单独问一次。
 *
 * 判定要两个条件同时成立，宁可漏报也别误报：
 * 1. `ApplicationInfo.enabled == false`；
 * 2. 拿不到启动 Intent（`getLaunchIntentForPackage` 对停用包返回空）。
 *
 * **只用于补一条说明，不参与匹配与排序**：把冻结当成「没装」会让退让链改道到浏览器，
 * 那是另一套优先级，不该在这里顺手改掉。
 */
fun RuleTarget.isDisabled(packageManager: PackageManager?): Boolean {
    if (packageName.isBlank() || packageManager == null) return false
    val info = runCatching { packageManager.getApplicationInfo(packageName, 0) }.getOrNull() ?: return false
    if (info.enabled) return false
    return runCatching { packageManager.getLaunchIntentForPackage(packageName) }.getOrNull() == null
}

fun RuleTarget.isInstalled(packageManager: PackageManager?): Boolean {
    if (packageName.isBlank() || packageManager == null) return true
    // 用单调时钟：用户手动改系统时间时 currentTimeMillis 会跳，
    // 往回跳一小时就等于让「已安装」判定冻结一小时
    val now = SystemClock.elapsedRealtime()
    synchronized(INSTALLED_CACHE) {
        INSTALLED_CACHE[packageName]?.let { (stampedAt, installed) ->
            if (withinWindow(now, stampedAt, INSTALLED_CACHE_TTL_MILLIS)) return installed
        }
    }
    val installed = runCatching { packageManager.getApplicationInfo(packageName, 0) }.isSuccess
    synchronized(INSTALLED_CACHE) { INSTALLED_CACHE[packageName] = now to installed }
    return installed
}

/**
 * 「只拉起 App / 某个界面」这条路的唯一实现。
 *
 * 以前有三份：`directIntent` 里两份（有组件 / 只有包名），编辑页「测试跳转」又自己拼一份
 * `Intent(ACTION_MAIN).setComponent(...)`。测试按钮存在的意义就是预测真实跳转，
 * 两边 action 不同就会出现「点测试能打开、真复制却不跳」，用户分不清是规则错还是 App 的问题。
 *
 * [action] 跟着规则里配的来，默认和 [RuleTarget.action] 一致（ACTION_VIEW）。
 */
fun launchIntentFor(
    packageName: String,
    component: String,
    action: String = Intent.ACTION_VIEW,
    packageManager: PackageManager? = null,
): Intent? {
    ComponentName.unflattenFromString(component)?.takeIf { component.isNotBlank() }?.let { explicit ->
        // 组件已经指明了落点，不再 setPackage，两者会打架
        return Intent(action).setComponent(explicit).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (packageName.isBlank()) return null
    return (packageManager?.getLaunchIntentForPackage(packageName) ?: Intent(Intent.ACTION_MAIN).apply {
        addCategory(Intent.CATEGORY_LAUNCHER)
        setPackage(packageName)
    }).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

fun RuleConfig.directIntent(text: String, packageManager: PackageManager? = null): Intent {
    val launchOnly = actionMode == RuleActionMode.DirectOpen && target.template.isBlank()
    // 指定了界面：直达那一页，不再让系统按链接去猜落点
    if (launchOnly && target.component.isNotBlank()) {
        return target.toIntent(emptyMap())
    }
    if (launchOnly && target.packageName.isNotBlank()) {
        return launchIntentFor(target.packageName, target.component, target.action, packageManager)
            ?: Intent(target.action, Uri.parse(text))
    }
    val parameters = extractParameters(text) + ("input" to text)
    val template = target.template.ifBlank { "${'$'}{input}" }
    return target.copy(template = template).toIntent(parameters)
}

fun RuleConfig.parseIntent(text: String, requireMatch: Boolean = true, extraParameters: Map<String, String> = emptyMap()): Intent? {
    if (requireMatch && !matchesInput(text)) return null
    val parameters = extractParameters(text)
    if (extractionPatterns().isNotEmpty() && parameters.none { it.key.startsWith("r") }) return null
    return target.toIntent(parameters + extraParameters + ("input" to text))
}

fun RuleConfig.matchesInput(text: String): Boolean {
    val patterns = triggerPatterns()
    if (patterns.isEmpty()) return true
    return patterns.any { pattern -> compileTriggerMatcher(pattern)?.matches(text) ?: false }
}

/**
 * 一条触发条件的匹配器。
 *
 * 以前触发条件只有「正则」一种写法，遇到「分享文案里既有链接又有访问码」只能硬写一条长正则，
 * 顺序一换、中间多一句话就漏。现在多了一种：用 `&&` 把几段串起来，表示**都出现**、顺序不限。
 */
internal sealed interface TriggerMatcher {
    fun matches(text: String): Boolean
}

/** 普通正则（已裁过首尾的 `.*`）。 */
internal class RegexTriggerMatcher(private val regex: Regex) : TriggerMatcher {
    override fun matches(text: String): Boolean = regex.containsMatchIn(text)
}

/**
 * `a && b`：每段都要出现，顺序不限、大小写不敏感。
 *
 * 各段当**字面量**看（不是正则）：写 `115cdn.com && 访问码` 就是「两个词都在」，
 * 段里的 `.` 不会变成「任意字符」。这样故意——拼给人看的条件不需要正则的复杂度。
 */
internal class AllOfTriggerMatcher(private val terms: List<String>) : TriggerMatcher {
    override fun matches(text: String): Boolean = terms.all { text.contains(it, ignoreCase = true) }
}

/**
 * 编译一条触发条件：含 `&&` 走「全部出现」，否则按正则。
 *
 * 正则写坏返回 null（该条永不命中），与老行为一致。
 */
internal fun compileTriggerMatcher(pattern: String): TriggerMatcher? {
    val terms = allOfTerms(pattern)
    if (terms != null) return AllOfTriggerMatcher(terms)
    return cachedRegex(trimTriggerWildcards(pattern))?.let(::RegexTriggerMatcher)
}

/**
 * 拆 `a && b` 的各段；不含 `&&` 返回 null（交给正则那条路）。
 *
 * 每段先裁一次首尾 `.*`，让 `.*115.com.* && 访问码` 这种照规则包习惯写的也能用。
 */
internal fun allOfTerms(pattern: String): List<String>? {
    if (!pattern.contains("&&")) return null
    val terms = pattern.split("&&")
        .map { trimTriggerWildcards(it.trim()) }
        .filter { it.isNotEmpty() }
    return terms.ifEmpty { null }
}

/**
 * 触发正则里最常见的写法是 `.*xxx.*`，而 containsMatchIn 本来就允许出现在任意位置，
 * 首尾的 `.*` 只会让引擎多做一轮回溯。这里去掉等价的首尾通配，命中结果不变、开销变小。
 * 带 `^`/`$` 锚的正则保持原样，避免改变语义。
 *
 * 惰性量词 `.*?` 必须原样留着：把 `.*?taobao` 裁成 `?taobao` 就不再是合法正则，
 * 编译失败后这条规则会静默地永不命中，界面上看起来完全正常。
 *
 * 全项目只有这一份实现：system_server 里的 hook 先拿这同一批（已裁剪的）正则粗筛，
 * 只有粗筛命中才唤醒 App。两边只要有一处改法不同，就会出现「App 里手动测试能命中、
 * 实际复制却什么也不跳」——裁剪规则一变必须连 [io.github.hypercopy.hook.HookEntry] 一起改。
 */
internal fun trimTriggerWildcards(pattern: String): String {
    if (pattern.isEmpty() || pattern.contains('^') || pattern.contains('$')) return pattern
    var trimmed = pattern
    if (trimmed.startsWith(".*") && !trimmed.startsWith(".*?") && !trimmed.startsWith(".*+")) {
        trimmed = trimmed.substring(2)
    }
    if (trimmed.endsWith(".*")) trimmed = trimmed.dropLast(2)
    return trimmed.ifEmpty { pattern }
}

fun RuleConfig.extractParameters(text: String): Map<String, String> =
    extractParameters(text, extractionPatterns().map(::cachedRegex))

/**
 * 捕获组按「第几条提取正则 + 第几个组」同时写成 `r{n}`、`r{n}_{m}` 和老的 `p{k}`，
 * 三条命名都能用，老规则不用改。null 表示那条正则编译失败，占位保留以免后面的序号错位。
 */
internal fun extractParameters(text: String, patterns: List<Regex?>): Map<String, String> {
    val values = mutableMapOf<String, String>()
    var legacyIndex = 1
    patterns.forEachIndexed { patternIndex, pattern ->
        val match = pattern?.find(text) ?: return@forEachIndexed
        match.groups.drop(1).forEachIndexed { groupIndex, group ->
            val value = group?.value ?: return@forEachIndexed
            if (groupIndex == 0) values["r${patternIndex + 1}"] = value
            values["r${patternIndex + 1}_${groupIndex + 1}"] = value
            values["p${legacyIndex++}"] = value
        }
    }
    extractAccessCode(text)?.let { values["code"] = it }
    return values
}

/**
 * 访问码/提取码：从「提取码：ab12」「密码: ab12」「?pwd=ab12」或 115 分享链接的「#ab12」后缀里取。
 * 模板里写 ${code} 就能用；没取到时占位符会被清成空串。
 */
fun extractAccessCode(text: String): String? {
    ACCESS_CODE_KEYWORD_REGEX.find(text)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { return it }
    ACCESS_CODE_FRAGMENT_REGEX.find(text)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { return it }
    return null
}

private val ACCESS_CODE_KEYWORD_REGEX = Regex(
    """(?:提取码|提取密码|访问码|访问密码|密码|pwd|password)\s*[:：=]\s*([A-Za-z0-9]{4,8})""",
    RegexOption.IGNORE_CASE,
)

/** 115 老格式：https://115.com/s/xxxx#abcd，井号后四位就是访问码。 */
private val ACCESS_CODE_FRAGMENT_REGEX = Regex(
    """115(?:cdn)?\.com/s/[A-Za-z0-9]+#([A-Za-z0-9]{4})""",
    RegexOption.IGNORE_CASE,
)

fun RuleConfig.triggerPatterns(): List<String> = triggerRegexes.ifEmpty { listOf(matchRegex) }.filter { it.isNotBlank() }

fun RuleConfig.extractionPatterns(): List<String> = extractionRegexes.ifEmpty { listOf(parameterRegex) }.filter { it.isNotBlank() }

fun RuleTarget.toIntent(parameters: Map<String, String>): Intent {
    val resolved = resolveTemplate(parameters)
    val explicit = ComponentName.unflattenFromString(component)?.takeIf { component.isNotBlank() }
    val intent = when {
        // 指定了界面又没模板：直接拉起那个页面，不带 data（带了反而会被当成链接处理）
        explicit != null && resolved.isBlank() ->
            launchIntentFor(packageName, component, action) ?: Intent(action, Uri.parse(resolved))
        type == RuleTargetType.Intent -> runCatching { Intent.parseUri(resolved, Intent.URI_INTENT_SCHEME) }
            .getOrElse { Intent(action, Uri.parse(resolved)) }
        else -> Intent(action, Uri.parse(resolved))
    }
    return intent.apply {
        if (explicit != null) {
            // 组件已经指明了落点，再 setPackage 会和组件打架
            component = explicit
        } else if (packageName.isNotBlank()) {
            setPackage(packageName)
        }
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

internal fun RuleTarget.resolveTemplate(
    parameters: Map<String, String>,
    encode: (String) -> String = Uri::encode,
): String = PLACEHOLDER_REGEX.replace(template) { match ->
    val prefix = match.groupValues[1]
    // 变量名后面可以挂变换后缀：`${r1_url_dec_b64_dec}`。先剥掉后缀再查值，
    // 查到值之后按书写顺序（从左到右）依次变换
    val (key, transforms) = splitTransforms(match.groupValues[2])
    val base = parameters[key] ?: urlPartValue(key, parameters)
    when {
        // 认不出的占位符（含变量名写错）一律清成空串，和旧的兜底行为一致
        base == null -> ""
        transforms.isNotEmpty() -> {
            val value = applyTransforms(base, transforms)
            if (prefix == "raw:") value else encode(value)
        }
        prefix == "raw:" -> base
        prefix == "url:" -> extractFirstInputUrl(base) ?: base
        prefix == "urlenc:" -> encode(extractFirstInputUrl(base) ?: base)
        key == "input" || key == "redirectUrl" || key in URL_PART_KEYS -> base
        else -> encode(base)
    }
}

/**
 * 模板里的变换后缀。
 *
 * 抄的是一墨工具的写法（`{1_url_dec_b64_dec}`）：分享链接常常被「URL 编码一层、Base64 再套一层」，
 * 例如 QQ 群分享的 `busi_data=`，不解码就永远拼不出能给目标 App 的地址。
 * 后缀可以叠，按从左到右的顺序作用，`url_dec_b64_dec` 的意思是「先 URL 解码，再 Base64 解码」。
 *
 * 之所以做成后缀而不是再加 `${b64dec:...}` 这样的前缀：前缀位已经被 `raw:` / `url:` / `urlenc:` 占了，
 * 而这两类是正交的（先解码，再决定编不编码），挤在同一个位置会没法表达「解码后再原样拼」。
 */
internal val TRANSFORM_TOKENS = listOf("url_enc", "url_dec", "b64_enc", "b64_dec")

/** 把 `r1_url_dec_b64_dec` 拆成 `r1` 与 `[url_dec, b64_dec]`；没有后缀时原样返回、变换表为空。 */
internal fun splitTransforms(key: String): Pair<String, List<String>> {
    var base = key.trim()
    val transforms = ArrayList<String>(2)
    while (true) {
        val token = TRANSFORM_TOKENS.firstOrNull { base.endsWith("_$it") } ?: break
        transforms.add(0, token)
        base = base.dropLast(token.length + 1)
    }
    return base to transforms
}

/** 依次执行变换；任何一步失败都退回上一步的值——宁可拼出原文，也不要拼出半个地址。 */
internal fun applyTransforms(value: String, transforms: List<String>): String {
    var current = value
    transforms.forEach { token ->
        current = when (token) {
            "url_dec" -> urlDecode(current) ?: current
            "url_enc" -> urlEncode(current) ?: current
            "b64_dec" -> base64Decode(current) ?: current
            "b64_enc" -> base64Encode(current) ?: current
            else -> current
        }
    }
    return current
}

/** `+` 在表单编码里代表空格，先换成 %2B 再解，否则 Base64 里的 `+` 会被吃掉。 */
private fun urlDecode(value: String): String? =
    runCatching { java.net.URLDecoder.decode(value.replace("+", "%2B"), "UTF-8") }.getOrNull()

private fun urlEncode(value: String): String? =
    runCatching { java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20") }.getOrNull()

/**
 * Base64 解码：分享参数里标准表和 URL 安全表都见过（`+`/`/` 与 `-`/`_`），
 * 补齐 padding 后两种都试一遍。解出来不是合法 UTF-8 时判失败，避免把二进制垃圾当链接拼进去。
 */
private fun base64Decode(value: String): String? {
    val compact = value.trim().replace("\r", "").replace("\n", "")
    if (compact.isEmpty()) return null
    val padded = compact + "=".repeat((4 - compact.length % 4) % 4)
    for (decoder in listOf<java.util.Base64.Decoder>(java.util.Base64.getDecoder(), java.util.Base64.getUrlDecoder())) {
        val bytes = runCatching { decoder.decode(padded) }.getOrNull() ?: continue
        val text = runCatching { java.nio.charset.StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString() }
            .getOrNull() ?: continue
        if (text.isNotEmpty()) return text
    }
    return null
}

private fun base64Encode(value: String): String? =
    runCatching { java.util.Base64.getEncoder().encodeToString(value.toByteArray(Charsets.UTF_8)) }.getOrNull()

/**
 * 链接部件占位符：`${url}` `${scheme}` `${host}` `${path}` `${query}`。
 *
 * 深链模板里经常要把原链接拆开重拼（`bdnetdisk://...&surl=${path}` 这类），
 * 以前只能整条塞 `${input}`，写不出「只要域名」「只要路径」。
 * 取值来源和 `${url:...}` 前缀一致：先拿跳转后地址，再拿剪贴板原文，从里面取第一个链接。
 */
private fun urlPartValue(key: String, parameters: Map<String, String>): String? {
    if (key !in URL_PART_KEYS) return null
    val source = parameters["redirectUrl"]?.takeIf { it.isNotBlank() }
        ?: parameters["input"]?.takeIf { it.isNotBlank() }
        ?: return ""
    val url = extractFirstInputUrl(source) ?: return ""
    if (key == "url") return url
    val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return ""
    return when (key) {
        "scheme" -> uri.scheme.orEmpty()
        "host" -> uri.host ?: uri.authority.orEmpty()
        "path" -> uri.path.orEmpty()
        "query" -> uri.query.orEmpty()
        else -> ""
    }
}

internal val URL_PART_KEYS = setOf("url", "scheme", "host", "path", "query")

/**
 * 模板 `${...}` 占位符正则：替换路径（[RuleTarget.resolveTemplate]）与保存前体检
 * （TemplatePlaceholders.templateIssues）共用同一口径，避免两处各写一份将来漂移。
 *
 * 以前是按参数逐个 fold、每个参数做两遍全串 replace，参数量一多就是十几遍整串扫描；
 * 更要命的是替换结果还会被后续参数再次扫描——剪贴板内容里带 `${r1}` 这类字样时，
 * 会被最后一遍「清空残留占位符」直接吃掉。改成一遍扫描后，插入的内容不再被二次解析。
 */
internal val PLACEHOLDER_REGEX = Regex("""\$\{(raw:|urlenc:|url:)?([^}]+)\}""")

/**
 * 正则编译缓存：38 条规则里同一批 pattern 在一次复制中会被反复匹配，
 * 每次 new Regex 都要重新编译，是单次处理的固定开销。上限 256 条，命中即复用。
 */
private val REGEX_CACHE = object : LinkedHashMap<String, Regex>(64, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Regex>): Boolean = size > 256
}

internal fun cachedRegex(pattern: String): Regex? = synchronized(REGEX_CACHE) {
    REGEX_CACHE[pattern] ?: runCatching { Regex(pattern) }.getOrNull()?.also { REGEX_CACHE[pattern] = it }
}
