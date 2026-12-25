package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 诊断卡上写着的「hook 收到配置没有」，报告里也得有。
 *
 * 点链接拦截的判定跑在 system_server，App 这边唯一能在不点链接的前提下判断链路是死是活的
 * 就是那条回执。卡片上有，报告里漏掉时，抄出去的同一段文字会同时对应两种完全不同的状况：
 * 一种是「配置进去了、只是还没点过链接」，另一种是「模块没勾选 / 改完没重启，hook 里还是空的」。
 * 拿到报告的人只能回一句「你再点一次链接试试」，而诊断卡本来就是为省掉这个动作而做的。
 */
class DiagnosticsReportAckSourceTest {

    private fun source(path: String): String =
        File("src/main/java/io/github/hypercopy/$path").takeIf { it.exists() }?.readText().orEmpty()

    private val page = source("ui/pages/diagnostics/DiagnosticsPage.kt")
    private val detail = source("ui/pages/diagnostics/DiagnosticsDetailCards.kt")

    @Test
    fun `报告里有回执这一行`() {
        listOf(
            "linkAckAt: Long",
            "linkAckEnabled: Boolean",
            "linkAckPackages: Int",
            "linkAckExclusions: Int",
        ).forEach { assertTrue("buildReportText 缺少参数：$it", page.contains(it)) }
        listOf(
            "R.string.diagnostics_report_ack_missing",
            "R.string.diagnostics_report_ack_stale",
            "R.string.diagnostics_report_ack_synced",
        ).forEach { assertTrue("报告缺少分支：$it", page.contains(it)) }
    }

    @Test
    fun `开关关着但 hook 还开着时也要报`() {
        // 这一条是最要紧的：开关关掉、hook 那边还留着「开着」的一份，链接照旧被接管，
        // 报告若只写「没开启」，看报告的人会当成一切正常。判定条件里必须带上 hook 自己的开关。
        assertTrue(page.contains("linkInterceptEnabled || (linkAckAt > 0L && linkAckEnabled)"))
    }

    @Test
    fun `不一致的判定口径与诊断卡一致`() {
        // 卡片按「开关 + 名单应用数 + 排除条数」三项比，报告少比一项就会出现
        // 卡片标黄、报告写「已同步」的自相矛盾
        assertTrue(page.contains("linkAckPackages != linkInterceptApps"))
        assertTrue(page.contains("linkAckExclusions != linkInterceptExclusions"))
        // 名单里一个应用都没配时，回执也是「0 个」——不按条数比会把这种情况误判成正常
        assertTrue(detail.contains("readLinkInterceptExclusions().values.sumOf { it.size }"))
    }

    @Test
    fun `调用处真的把回执传进去了`() {
        listOf(
            "LinkInterceptAck.read(context)",
            "linkAckAt = linkAck?.at ?: 0L",
            "linkAckEnabled = linkAck?.enabled ?: false",
            "linkAckPackages = linkAck?.packages ?: 0",
            "linkAckExclusions = linkAck?.exclusions ?: 0",
            "linkInterceptExclusions = linkExclusions",
        ).forEach { assertTrue("调用处没有传 $it", detail.contains(it)) }
    }
}
