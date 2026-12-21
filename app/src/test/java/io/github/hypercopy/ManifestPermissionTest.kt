package io.github.hypercopy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 把「模块到底要了哪些权限」钉成一份清单。
 *
 * 这不是为了好看：依赖清单合并已经偷偷塞过东西——ML Kit 的 datatransport 会带进来
 * `ACCESS_NETWORK_STATE`，而我们一张图都不上传，那条权限没有任何调用方，
 * 只能在 manifest 里用 `tools:node="remove"` 按名删掉。合并进来的东西不会出现在
 * 手写的 manifest 里，人眼审代码永远看不到。
 *
 * 所以这里守两件事：手写清单不许无声增加；自己声明的四个能力权限必须仍是
 * `signature`（否则任何 App 都能冒充 hook 进程发广播，把剪贴板内容灌进来）。
 */
class ManifestPermissionTest {

    private val manifest = File("src/main/AndroidManifest.xml").readText()

    private fun declaredPermissions(): Set<String> =
        Regex("""<uses-permission([^>]*)>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(manifest)
            .filterNot { it.groupValues[1].contains("tools:node=\"remove\"") }
            .mapNotNull { Regex("""android:name="([^"]+)"""").find(it.groupValues[1])?.groupValues?.get(1) }
            .toSet()

    @Test
    fun `权限清单就是这十二条，多加一条必须写进测试`() {
        assertEquals(
            setOf(
                // 云规则下载、老式 http 短链跟一次 301
                "android.permission.INTERNET",
                // 规则里要按包名判「目标 App 装没装」、应用选择器要列出全部桌面图标
                "android.permission.QUERY_ALL_PACKAGES",
                // 超级岛 / 通知兜底
                "android.permission.POST_NOTIFICATIONS",
                // Shizuku 剪贴板监控是一个前台服务
                "android.permission.FOREGROUND_SERVICE",
                "android.permission.FOREGROUND_SERVICE_SPECIAL_USE",
                // 系统广播收验证码，是 system_server 通道之外的兜底
                "android.permission.RECEIVE_SMS",
                "android.permission.RECEIVE_BOOT_COMPLETED",
                "io.github.hypercopy.permission.CLEAR_CLIPBOARD",
                "io.github.hypercopy.permission.SYNC_TRIGGERS",
                "io.github.hypercopy.permission.WRITE_CLIPBOARD",
                "io.github.hypercopy.permission.INJECT_TEXT",
                // 提取到验证码后删掉这条短信，得借 system_server 的身份去写短信库
                "io.github.hypercopy.permission.DELETE_SMS",
            ),
            declaredPermissions(),
        )
    }

    @Test
    fun `自己声明的能力权限必须是 signature 级`() {
        val declared = Regex("""<permission\b(.*?)/>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(manifest)
            .map { it.groupValues[1] }
            .toList()
        assertEquals("五个能力权限一个都不能少", 5, declared.size)
        declared.forEach {
            assertTrue("必须是 signature，否则普通 App 能冒充 hook 进程", it.contains("protectionLevel=\"signature\""))
            assertTrue(it.contains("io.github.hypercopy.permission."))
        }
    }

    @Test
    fun `不上传任何数据的权限不许被依赖悄悄带回来`() {
        // ML Kit 的 datatransport 会在合并清单里塞这条，只能按名删
        assertTrue(
            "ACCESS_NETWORK_STATE 必须继续被 remove，否则装出来的包会多一条我们从不用的权限",
            Regex("""<uses-permission[^>]*ACCESS_NETWORK_STATE[^>]*tools:node="remove"[^>]*>""", RegexOption.DOT_MATCHES_ALL)
                .containsMatchIn(manifest),
        )
    }
}
