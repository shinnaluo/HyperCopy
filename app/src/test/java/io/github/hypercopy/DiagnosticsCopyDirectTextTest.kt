package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 诊断页那行「没接管」不许把三件事说成一件。
 *
 * 复制直达这张卡有三种读不到状态的原因，用户要动的完全不是同一处：
 * ① 服务没连上——这一页自己读不到东西，跟 hook 挂没挂上无关；
 * ② 连上了但 hook 从没写回——作用域没勾、进程没注入；
 * ③ 写回了但不是 `ok` 开头——hook 装了但失败，原因在括号里。
 *
 * 以前 ① 和 ② 共用一句「没接管：……LSPosed 里要勾上小米澎湃 AI 引擎」，于是在模块服务
 * 都没连上的时候，页面也在教用户去改一个没问题的设置。
 */
class DiagnosticsCopyDirectTextTest {

    private val card = File("src/main/java/io/github/hypercopy/ui/pages/diagnostics/DiagnosticsCards.kt")
        .takeIf { it.exists() }?.readText().orEmpty()

    @Test
    fun `服务未连接要单独说一句`() {
        assertTrue(
            "服务未连接必须先判，否则会落到「没接管」那句上",
            card.contains("service == null -> stringResource(R.string.diagnostics_copy_direct_disconnected)"),
        )
        // 顺序很重要：state 优先（有状态就是有状态），其次才是服务未连接
        val stateAt = card.indexOf("state != null -> stringResource(R.string.diagnostics_copy_direct_state")
        val nullAt = card.indexOf("service == null -> stringResource(R.string.diagnostics_copy_direct_disconnected)")
        val noneAt = card.indexOf("else -> stringResource(R.string.diagnostics_copy_direct_none)")
        assertTrue("三态顺序应为 state → 服务未连接 → 没接管", stateAt in 0 until nullAt && nullAt < noneAt)
    }

    @Test
    fun `两种语言都要有这条文案`() {
        listOf("values", "values-en").forEach { dir ->
            val source = File("src/main/res/$dir/strings.xml").readText()
            assertTrue("$dir 缺 diagnostics_copy_direct_disconnected", source.contains("name=\"diagnostics_copy_direct_disconnected\""))
        }
    }
}
