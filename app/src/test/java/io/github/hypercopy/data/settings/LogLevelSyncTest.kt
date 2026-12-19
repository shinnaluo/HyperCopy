package io.github.hypercopy.data.settings

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 拨日志级别一下，不该卡。
 *
 * 这条路径的代价全在 `syncLogLevelToLsposed` 里：`getRemotePreferences` 一次 binder、
 * `commit` 再一次，而它是在设置页开关的 `onCheckedChange` 里同步跑的主线程代码。
 * LSPosed 的 remote prefs 是跨进程的，卡几十毫秒很常见——用户看到的就是开关按下去顿一下。
 *
 * 同步给 hook 侧本来就没有时效要求（它只要在下一次打日志前写到就够了），所以必须丢到
 * `AppIoScope` 上；但两次快速切换会并发写同一份 remote prefs，得串行，否则 hook 可能停在旧级别。
 */
class LogLevelSyncTest {

    private val repositoryPath = "src/main/java/io/github/hypercopy/data/settings/SettingsRepository.kt"

    private fun lines(): List<String>? {
        val file = File(repositoryPath)
        if (!file.exists()) return null
        return file.readLines().filterNot {
            val trimmed = it.trimStart()
            trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")
        }
    }

    private fun body(lines: List<String>, signature: String, nextSignature: String): String {
        val start = lines.indexOfFirst { it.contains(signature) }
        if (start < 0) return ""
        val rest = lines.drop(start + 1)
        val end = rest.indexOfFirst { it.contains(nextSignature) }
        return (if (end < 0) rest else rest.take(end)).joinToString("\n")
    }

    @Test
    fun `日志级别同步不在主线程上跑`() {
        val lines = lines() ?: return
        val text = body(lines, "fun persistLogLevel(", "fun syncLogLevelToLsposed(")
        assertTrue("没找到 persistLogLevel 的函数体", text.isNotBlank())
        val launchAt = text.indexOf("AppIoScope.launch")
        assertTrue("日志级别同步要挂在 AppIoScope 上，不能留在拨开关的那一帧里", launchAt >= 0)
        // 挂上 AppIoScope 之后，函数体里第一次出现 syncLogLevelToLsposed 必须在那个 launch 之后
        val callAt = text.indexOf("syncLogLevelToLsposed(")
        assertTrue(
            "persistLogLevel 里还在 launch 之前直接调 syncLogLevelToLsposed，主线程照样要吃两次 binder",
            callAt > launchAt,
        )
    }

    @Test
    fun `连续切换时写入串行`() {
        val lines = lines() ?: return
        val text = body(lines, "fun persistLogLevel(", "fun syncLogLevelToLsposed(")
        assertTrue("推送没加串行锁，连点两次开关时后发的可能先落，hook 停在旧级别", text.contains("withLock"))
    }
}
