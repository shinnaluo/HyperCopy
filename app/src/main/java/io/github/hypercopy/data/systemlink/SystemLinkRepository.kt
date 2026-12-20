package io.github.hypercopy.data.systemlink

import android.content.Context
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.clipboard.privileged.IntentAmStartCommand
import io.github.hypercopy.clipboard.privileged.PrivilegedShell
import io.github.hypercopy.clipboard.privileged.ShellResult
import io.github.hypercopy.data.rules.normalizeInputUrl
import io.github.hypercopy.data.packageLabel
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.withinWindow
import java.util.concurrent.ConcurrentHashMap

data class SystemLinkApp(
    val packageName: String,
    val label: String,
    val linkHandlingAllowed: Boolean,
    val domains: List<SystemLinkDomain>,
)

data class SystemLinkDomain(
    val host: String,
    val enabled: Boolean,
    val state: String,
)

data class AndroidUser(
    val id: Int,
    val name: String,
)

class SystemLinkRepository(private val context: Context) {
    private val tag = HyperLog.TAG
    private val settingsRepository = SettingsRepository(context.applicationContext)

    fun readApps(userId: Int): List<SystemLinkApp> {
        val output = runFirstSuccessful("pm get-app-links --user $userId")
        HyperLog.d(tag, "pm get-app-links output length=${output.length} head=${output.take(500)}")
        val apps = parseApps(output, userId)
        HyperLog.d(tag, "system link apps parsed user=$userId count=${apps.size}")
        return apps
            .sortedWith(compareBy<SystemLinkApp> { it.label }.thenBy { it.packageName })
    }

    /**
     * 系统用户列表。
     *
     * 「有几个用户、各自已装没装」是候选页和岛上按钮都要问的事。以前每次问都 fork 一次
     * `su -c pm list users`（Shizuku 模式是 fork app_process），一进候选页就要付这笔钱，
     * 而那一次恰好是界面首帧——页面在等一个 shell 进程，用户看到的是白屏几百毫秒。
     * 通知发出时后台线程已经问过一遍，这里留 30 秒（和装包检查同一个口径）就够了：
     * 用户列表不会在两秒内变，真加了分身重新进一次页面也就刷新了。
     */
    fun readUsers(): List<AndroidUser> {
        val now = System.currentTimeMillis()
        usersCache?.takeIf { usersCacheFresh(it.checkedAt, now) }?.let { return it.users }
        val output = runFirstSuccessful("pm list users", "cmd user list")
        val users = Regex("UserInfo\\{(\\d+):([^:}]*)[:}]")
            .findAll(output)
            .mapNotNull { match ->
                val id = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                AndroidUser(id, match.groupValues[2].trim())
            }
            .distinctBy { it.id }
            .sortedBy { it.id }
            .toList()
        val result = if (users.any { it.id == 0 }) users else listOf(AndroidUser(0, "")) + users
        HyperLog.d(tag, "system users detected: ${result.joinToString { "${it.id}:${it.name}" }}")
        usersCache = UsersCacheEntry(result, now)
        return result
    }

    fun setDomainEnabled(userId: Int, packageName: String, host: String, enabled: Boolean): Boolean {
        val value = if (enabled) "true" else "false"
        val result = runFirstSuccessfulResult(
            "pm set-app-links-user-selection --user $userId --package ${IntentAmStartCommand.shellQuote(packageName)} $value ${IntentAmStartCommand.shellQuote(host)}",
        )
        HyperLog.d(tag, "set domain link user=$userId package=$packageName host=$host enabled=$enabled code=${result.exitCode}")
        return result.exitCode == 0
    }

    fun setLinkHandlingAllowed(userId: Int, packageName: String, enabled: Boolean): Boolean {
        val result = runFirstSuccessfulResult(
            "pm set-app-links-allowed --user $userId --package ${IntentAmStartCommand.shellQuote(packageName)} $enabled",
        )
        HyperLog.d(tag, "set app link allowed user=$userId package=$packageName enabled=$enabled code=${result.exitCode}")
        return result.exitCode == 0
    }

    fun openLink(userId: Int, url: String): Boolean = openLinkWithReason(userId, url) == null

    /**
     * 把一个链接交给系统打开：成功返回 null，失败返回真正的原因。
     *
     * userId < 0 表示「没配分身、跟随当前用户」：这种情况必须**不带** `--user`，
     * 因为 `am start --user -1` 会被 am 直接判非法（现场表现就是「启动失败」，
     * 而且以前无论真的什么原因失败，界面都写死成 `no url found`，越看越糊涂）。
     */
    fun openLinkWithReason(userId: Int, url: String): String? {
        val target = normalizeInputUrl(url)
        if (target.isBlank()) return context.getString(R.string.system_link_error_empty)
        val command = buildString {
            append("am start")
            if (userId >= 0) append(" --user ").append(userId)
            append(" -a android.intent.action.VIEW -c android.intent.category.BROWSABLE -d ")
            append(shellQuote(target))
        }
        val result = PrivilegedShell.run(settingsRepository, command)
        val started = result.output.contains("Starting", ignoreCase = true) ||
            result.output.contains("Warning: Activity not started", ignoreCase = true)
        HyperLog.d(tag, "am start user=$userId code=${result.exitCode} started=$started output=${result.output.take(200)}")
        if (result.exitCode == 0 && started) return null
        val detail = result.output.lineSequence().firstOrNull { it.isNotBlank() }?.trim()
        val base = context.getString(R.string.system_link_error_am_exit, result.exitCode)
        return if (detail.isNullOrBlank()) base else "$base：${detail.take(80)}"
    }

    fun isPackageInstalledForUser(userId: Int, packageName: String): Boolean {
        val cacheKey = "$userId:$packageName"
        val now = System.currentTimeMillis()
        packageInstallCache[cacheKey]?.takeIf { now - it.checkedAt < PACKAGE_INSTALL_CACHE_MILLIS }?.let { return it.installed }
        val result = runFirstSuccessfulResult("pm path --user $userId ${IntentAmStartCommand.shellQuote(packageName)}")
        val installed = result.exitCode == 0 && result.output.contains("package:")
        packageInstallCache[cacheKey] = PackageInstallCacheEntry(installed, now)
        HyperLog.d(tag, "check package user=$userId package=$packageName code=${result.exitCode} hasPackage=$installed")
        return installed
    }

    private fun runFirstSuccessful(vararg commands: String): String {
        return runFirstSuccessfulResult(*commands).output
    }

    private fun runFirstSuccessfulResult(vararg commands: String): ShellResult {
        commands.forEach { command ->
            val result = PrivilegedShell.run(settingsRepository, command)
            if (result.exitCode == 0) return result
        }
        return ShellResult(-1, "")
    }

    private fun parseApps(output: String, userId: Int): List<SystemLinkApp> {
        val apps = mutableListOf<SystemLinkApp>()
        var packageName = ""
        val domainLines = mutableListOf<String>()
        var inTargetUser = false
        var inSelectionState = false

        fun flush() {
            if (packageName.isBlank()) return
            val domains = parseDomains(domainLines.joinToString("\n"))
            if (domains.isNotEmpty()) {
                apps += SystemLinkApp(
                    packageName = packageName,
                    label = context.packageLabel(packageName),
                    linkHandlingAllowed = parseLinkHandlingAllowed(domainLines),
                    domains = domains,
                )
            }
            domainLines.clear()
            inTargetUser = false
            inSelectionState = false
        }

        output.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            val detectedPackageName = rawLine.extractPackageHeader()
            if (detectedPackageName != null) {
                flush()
                packageName = detectedPackageName
                inTargetUser = false
                inSelectionState = false
                return@forEach
            }
            if (line == "Domain verification state:") {
                inTargetUser = false
                inSelectionState = false
                return@forEach
            }
            if (line.startsWith("User ") && line.endsWith(":")) {
                inTargetUser = line.removePrefix("User ").removeSuffix(":").toIntOrNull() == userId
                inSelectionState = false
                return@forEach
            }
            if (line == "Selection state:") {
                inSelectionState = inTargetUser
                return@forEach
            }
            if (line.startsWith("Verification link handling allowed:")) {
                if (inTargetUser) domainLines += line
                return@forEach
            }
            if (line == "Disabled:" || line == "Enabled:") {
                if (inTargetUser) domainLines += line
                return@forEach
            }
            if (line.contains('.') && (line.contains(':') || inSelectionState)) {
                domainLines += line
            }
        }
        flush()
        return apps
    }

    private fun parseDomains(output: String): List<SystemLinkDomain> {
        var selectionEnabled: Boolean? = null
        var inSelectionList = false
        val domains = linkedMapOf<String, SystemLinkDomain>()
        output.lineSequence()
            .map { it.trim() }
            .forEach { line ->
                when (line) {
                    "Enabled:" -> {
                        selectionEnabled = true
                        inSelectionList = true
                        return@forEach
                    }
                    "Disabled:" -> {
                        selectionEnabled = false
                        inSelectionList = true
                        return@forEach
                    }
                }
                if (line.startsWith("Verification link handling allowed:")) return@forEach
                val normalized = line.removePrefix("*").trim()
                val parts = normalized.split(Regex("\\s+"), limit = 2)
                val host = parts.getOrNull(0).orEmpty().trimEnd(':')
                val state = if (inSelectionList) selectionEnabled?.let { if (it) "selected" else "disabled" }.orEmpty()
                else parts.getOrNull(1)?.trim()?.trimStart(':')?.trim().orEmpty()
                if (!host.contains('.') || host.equals("Domains", true)) return@forEach
                if (state.isBlank()) return@forEach
                val existing = domains[host]
                if (existing?.state?.isVerifiedSystemLinkState() == true && inSelectionList) return@forEach
                val displayState = if (state.isVerifiedSystemLinkState()) "verified" else state
                val domain = SystemLinkDomain(host = host, enabled = displayState.isSystemLinkEnabled(), state = displayState)
                domains[host] = when {
                    inSelectionList -> domain
                    existing == null -> domain
                    else -> existing
                }
            }
        return domains.values
            .sortedBy { it.host }
            .toList()
    }

    private fun parseLinkHandlingAllowed(lines: List<String>): Boolean {
        return lines.firstOrNull { it.startsWith("Verification link handling allowed:") }
            ?.substringAfter(':')
            ?.trim()
            ?.equals("true", ignoreCase = true)
            ?: true
    }

    private fun String.isSystemLinkEnabled(): Boolean {
        val value = lowercase()
        return value.contains("verified") || value.contains("approved") || value.contains("selected") || value.contains("enabled")
    }

    private fun String.isVerifiedSystemLinkState(): Boolean = equals("verified", ignoreCase = true)

    private fun String.extractPackageHeader(): String? {
        val indent = takeWhile { it.isWhitespace() }.length
        if (indent > APP_HEADER_MAX_INDENT) return null
        val line = trim().removePrefix("Package:").trim().trimEnd(':').trim()
        val packageName = line.substringBefore(' ').trim()
        val suffix = line.removePrefix(packageName).trim()
        if (!PACKAGE_NAME_REGEX.matches(packageName)) return null
        if (suffix.isNotEmpty() && !UUID_REGEX.matches(suffix)) return null
        return packageName
    }

    private fun shellQuote(value: String): String = IntentAmStartCommand.shellQuote(value)

    private companion object {
        const val APP_HEADER_MAX_INDENT = 4
        val PACKAGE_NAME_REGEX = Regex("""[A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z0-9_]+)+""")
        val UUID_REGEX = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")
        const val PACKAGE_INSTALL_CACHE_MILLIS = 30_000L
        val packageInstallCache = ConcurrentHashMap<String, PackageInstallCacheEntry>()

        /** 用户列表缓存，口径见 [usersCacheFresh]。 */
        @Volatile
        var usersCache: UsersCacheEntry? = null
    }

    private data class PackageInstallCacheEntry(val installed: Boolean, val checkedAt: Long)

    private data class UsersCacheEntry(val users: List<AndroidUser>, val checkedAt: Long)
}

/** 用户列表缓存能不能用：和装包检查同样 30 秒，多问一次 shell 不值得。 */
internal const val USERS_CACHE_TTL_MILLIS = 30_000L

internal fun usersCacheFresh(checkedAt: Long, now: Long): Boolean =
    withinWindow(now, checkedAt, USERS_CACHE_TTL_MILLIS)
