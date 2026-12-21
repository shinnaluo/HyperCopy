package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 清单里的权限只许有这几条，且每条都得说得出用途。
 *
 * 这个模块装在被 hook 的 App 旁边、还带着 Shizuku / root 能力，「多要一个权限」的代价
 * 比普通应用大得多：审核的人只会看到一长串 uses-permission，不会去翻代码。所以把当前
 * 这份名单钉住——以后要加权限，必须同时改这里并写清为什么，不能顺手就加。
 *
 * 自定义的那几个（`io.github.hypercopy.permission.*`）是给广播用的：hook 在 system_server
 * 里注册接收器时把它当 broadcastPermission（要求发送方持有），App 侧发广播时当
 * receiverPermission（要求接收方持有）。uid 1000 在 `checkComponentPermission` 里直接放行，
 * 所以系统进程能收、别的应用收不到——这也是它们必须是 signature 的原因。
 */
class ManifestPermissionAuditTest {

    private fun manifest(): String? {
        val file = File("src/main/AndroidManifest.xml")
        return if (file.exists()) file.readText() else null
    }

    /** 当前这份名单的用途：INTERNET=IMAP 收信；QUERY_ALL_PACKAGES=图标/名称/能否处理链接；其余见下方注释。 */
    private val expectedPermissions = setOf(
        // 邮箱验证码的 IMAP 连接
        "android.permission.INTERNET",
        // 应用图标、应用名、resolveActivity：Android 11+ 不加就查不到别的应用
        "android.permission.QUERY_ALL_PACKAGES",
        // 岛 / 通知：Android 13+ 要用户授权
        "android.permission.POST_NOTIFICATIONS",
        // Shizuku 剪贴板监听的前台服务
        "android.permission.FOREGROUND_SERVICE",
        "android.permission.FOREGROUND_SERVICE_SPECIAL_USE",
        // 没有 system_server 通道时，用系统短信广播兜底
        "android.permission.RECEIVE_SMS",
        // 开机 / 覆盖安装后重排 IMAP 轮询与监听
        "android.permission.RECEIVE_BOOT_COMPLETED",
        // 自定义：广播收发双方的身份校验（见类注释）
        "io.github.hypercopy.permission.CLEAR_CLIPBOARD",
        "io.github.hypercopy.permission.SYNC_TRIGGERS",
        "io.github.hypercopy.permission.WRITE_CLIPBOARD",
        "io.github.hypercopy.permission.INJECT_TEXT",
        // 删短信：system_server 侧接收器，签名权限防别人冒充
        "io.github.hypercopy.permission.DELETE_SMS",
    )

    @Test
    fun `申请的系统权限就是这份名单，多一条都要先复审`() {
        val text = manifest() ?: return
        val declared = Regex("""<uses-permission android:name="([^"]+)"""")
            .findAll(text)
            .map { it.groupValues[1] }
            .toSet()
        assertEquals(expectedPermissions, declared)
    }

    @Test
    fun `依赖塞进来的网络状态权限按名删掉`() {
        val text = manifest() ?: return
        assertTrue(
            "ML Kit 的 datatransport 会把 ACCESS_NETWORK_STATE 合并进来，模块自己既不判网也不上传，应 tools:node=remove",
            Regex(
                """<uses-permission\s+android:name="android\.permission\.ACCESS_NETWORK_STATE"\s+tools:node="remove"\s*/>""",
            ).containsMatchIn(text),
        )
    }

    @Test
    fun `自定义权限一律 signature 级别`() {
        val text = manifest() ?: return
        val blocks = Regex("""<permission\s+android:name="([^"]+)"\s+android:protectionLevel="([^"]+)"""")
            .findAll(text)
            .associate { it.groupValues[1] to it.groupValues[2] }
        assertEquals(5, blocks.size)
        blocks.forEach { (name, level) ->
            assertEquals("$name 必须是 signature，否则别的应用也能收这些广播", "signature", level)
        }
    }

    @Test
    fun `自定义权限都真的用在了配置里`() {
        val config = File("src/main/java/io/github/hypercopy/Config.kt")
        if (!config.exists()) return
        val text = config.readText()
        listOf(
            "PERMISSION_CLEAR_CLIPBOARD",
            "PERMISSION_SYNC_TRIGGERS",
            "PERMISSION_WRITE_CLIPBOARD",
            "PERMISSION_INJECT_TEXT",
            "PERMISSION_DELETE_SMS",
        ).forEach { constant ->
            assertTrue("$constant 应当有对应的 Config 常量", text.contains("const val $constant"))
        }
    }

    /**
     * 真正装进 APK 的是**合并后**的清单，源码清单只是「我主动要的那几条」。
     * 依赖库能往里塞权限——`ACCESS_NETWORK_STATE` 就是这么进来的（ML Kit 的 datatransport
     * 用来上传前判网），当初只能靠人工发现、再加 `tools:node="remove"` 按名删掉。
     * 上面几条只读源码清单，这一层它看不见，所以合并结果单独钉一遍：
     * 再多一条系统权限，或者少一条我们自己的，都得先停下来复审。
     */
    private fun mergedSource(): String? {
        val root = File("build/intermediates")
        if (!root.exists()) return null
        val candidates = root.walkTopDown()
            .filter { it.isFile && it.name == "AndroidManifest.xml" && it.path.contains("merged_manifest") }
            .toList()
        val picked = candidates.firstOrNull { it.path.contains("${File.separator}debug${File.separator}") }
            ?: candidates.firstOrNull()
        return picked?.readText()
    }

    private fun mergedPermissions(text: String): Set<String> =
        Regex("""<uses-permission[^>]*android:name="([^"]+)"""")
            .findAll(text)
            .map { it.groupValues[1] }
            .toSet()

    private val expectedSystemPermissions: Set<String> =
        expectedPermissions.filter { it.startsWith("android.permission.") }.toSet()

    @Test
    fun `合并清单不许比源码清单多要系统权限`() {
        val text = mergedSource() ?: return
        val declared = mergedPermissions(text)
        assertFalse(
            "ACCESS_NETWORK_STATE 又被合并进来了：模块不判网也不上传，应保留 tools:node=\"remove\"",
            declared.contains("android.permission.ACCESS_NETWORK_STATE"),
        )
        assertEquals(
            "合并清单里的系统权限必须与源码清单一致，多出来的多半是依赖库塞的",
            expectedSystemPermissions,
            declared.filter { it.startsWith("android.permission.") }.toSet(),
        )
    }

    @Test
    fun `合并清单里的非系统权限都点得出出处`() {
        val text = mergedSource() ?: return
        val others = mergedPermissions(text).filterNot { it.startsWith("android.permission.") }.toSet()
        val known = expectedPermissions.filterNot { it.startsWith("android.permission.") }.toSet() + setOf(
            // Shizuku 库自带：App 侧要调 Shizuku 就得声明
            "moe.shizuku.manager.permission.API_V23",
            // AGP 给 registerReceiver(..., RECEIVER_NOT_EXPORTED) 自动生成的签名级权限
            "io.github.hypercopy.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
        )
        assertEquals(
            "出现了没登记的权限：是新依赖塞进来的，还是我们自己加的？确认后写进这份名单再放行",
            known,
            others,
        )
    }
}
