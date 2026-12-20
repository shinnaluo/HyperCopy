package io.github.hypercopy

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 诊断页四张卡的「结论行」配色守卫。
 *
 * 同一页里剪贴板链路那张卡早就把失败标成 `StatusColors.Danger`，另外几张卡的结论行却一律
 * `onSurfaceVariantSummary`——「正常」「没接管」「有 45 条重复」在视觉上完全一样，
 * 用户得逐字读才知道有没有毛病。这里钉住三件事：配色只有一个入口；
 * 真出问题（没接管）用 Bad；只是打了折扣（会被系统拦、有重复）用 Warn 而不是 Danger。
 */
class DiagnosticsVerdictColorTest {

    private val raw: String = File(
        "src/main/java/io/github/hypercopy/ui/pages/diagnostics/DiagnosticsCards.kt",
    ).let { if (it.exists()) it.readText() else "" }

    // 注释里写着「以前是全灰」，会把断言带偏，先剥掉再查
    private val source: String = raw
        .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("//[^\\n]*"), "")

    @Test
    fun `结论行只能走 diagnosticColor`() {
        assertTrue(
            "配色入口丢了，说明又被写回四份裸 onSurfaceVariantSummary",
            source.contains("internal fun diagnosticColor(level: DiagnosticLevel): Color"),
        )
        assertTrue(source.contains("DiagnosticLevel.Warn -> StatusColors.WarningText"))
        assertTrue(source.contains("DiagnosticLevel.Bad -> StatusColors.Danger"))
        // 四张卡的结论行（超级岛 / 规则库 / 静态体检汇总 / 复制直达）
        val used = Regex("diagnosticColor\\(").findAll(source).count()
        assertTrue("结论行调用点变少了（现在 $used 处）", used >= 5)
    }

    @Test
    fun `级别要按轻重分开，别一律 Danger`() {
        assertTrue(
            "「会被系统拦」是打了折扣但仍能用，标 Danger 会误报成故障",
            source.contains("if (blocked == true) DiagnosticLevel.Warn else DiagnosticLevel.Neutral"),
        )
        assertTrue(
            "「确认没接管」才是真问题；「读不到状态」是页面没连上服务，不能一起标红",
            source.contains("if (state == null && service != null) DiagnosticLevel.Bad else DiagnosticLevel.Neutral"),
        )
        assertTrue(
            "规则库有重复也要标出来",
            source.contains("if (duplicateExtras.isEmpty()) DiagnosticLevel.Neutral else DiagnosticLevel.Warn"),
        )
    }
}
