package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 对外可见的组件只许是这份名单里的这几个。
 *
 * 这个模块带着 root 能力，还常驻在 system_server 里：
 * 任何一个 Activity / Receiver 被标成 `exported="true"`，都等于给全机应用开了一个新入口。
 * 现在这份名单里每一个都有非导不可的理由（见下方注释），加人先改这里就得先想清楚。
 *
 * `exported="false"` 的一律保持，避免「顺手改成 true 调试」之后忘了改回来。
 */
class ManifestExportSurfaceTest {

    private fun manifest(): String? {
        val file = File("src/main/AndroidManifest.xml")
        return if (file.exists()) file.readText() else null
    }

    private data class Component(val kind: String, val name: String, val exported: String?)

    private fun components(text: String): List<Component> =
        Regex("""<(activity|activity-alias|receiver|service|provider)\b([^>]*)>""")
            .findAll(text)
            .map { match ->
                val attrs = match.groupValues[2]
                Component(
                    kind = match.groupValues[1],
                    name = Regex("""android:name="([^"]+)"""").find(attrs)?.groupValues?.get(1).orEmpty(),
                    exported = Regex("""android:exported="([^"]+)"""").find(attrs)?.groupValues?.get(1),
                )
            }
            .toList()

    /**
     * 每个都必须导出：桌面入口、hook 回传剪贴板、系统短信/开机广播、系统菜单入口。
     *
     * `QuickEntryActivity` 是后加的一个：系统菜单（文本选择 / 分享面板）只能唤起导出的组件，
     * 不导出这个菜单项根本不会出现。它只读 `EXTRA_PROCESS_TEXT` / `EXTRA_TEXT` 两段文字，
     * 不做别的动作，也没有对外的返回数据。
     *
     * `LinkInterceptActivity` 是点链接拦截的落点：hook 换掉的是发起方 App 那次 `startActivity`
     * 的 Intent，uid 仍是发起方，系统按「调用方能不能启动这个组件」校验，不导出会被直接拒掉
     * （表现为点了链接什么都不发生，日志里一条 SecurityException）。它只从 extra 里读一个
     * http/https 链接，别的输入一律丢弃。
     *
     * `LinkProbeReceiver` 是点链接判定的诊断落点：广播由 system_server 里的 hook 发出，
     * 系统进程不持本应用自定义权限，签名级权限挡不住伪造也挡不住它，所以只能导出。
     * 它只往诊断流水里写一条记录（结论、来源包、站点、extras 键名），不触发任何动作。
     *
     * `LinkInterceptRetryReceiver` 是改道的兜底通道：hook 从 system_server 起透明页被拒时，
     * 退回让本应用进程起。它只接受一个 http/https 链接和一个来源包名，交回同一条透明页链路。
     */
    private val expectedExported = setOf(
        ".ui.framework.MainActivity",
        ".ui.framework.MainActivityAlias",
        ".clipboard.handling.QuickEntryActivity",
        ".clipboard.handling.LinkInterceptActivity",
        ".clipboard.handling.ClipboardTextReceiver",
        ".sms.SmsCodeReceiver",
        ".startup.BootReceiver",
        ".link.LinkProbeReceiver",
        ".link.LinkInterceptRetryReceiver",
    )

    @Test
    fun `导出的组件就是这份名单`() {
        val text = manifest() ?: return
        val exported = components(text).filter { it.exported == "true" }.map { it.name }.toSet()
        assertEquals(expectedExported, exported)
    }

    @Test
    fun `其余组件一律不导出`() {
        val text = manifest() ?: return
        val others = components(text).filter { it.name !in expectedExported }
        assertTrue("清单里应当还有别的组件", others.isNotEmpty())
        others.forEach { component ->
            assertEquals("${component.name} 不该导出", "false", component.exported)
        }
    }
}
