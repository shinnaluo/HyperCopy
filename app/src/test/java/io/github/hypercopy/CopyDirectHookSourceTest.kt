package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 复制直达这套逻辑读源文件守着。
 *
 * 这里的东西没法在 JVM 单测里真跑：它 hook 的是厂商 App 的混淆类，只能在真机上验。
 * 所以把「一旦改错就会静默失效」的几条约束钉在源码结构上——它们同时是给人看的规则说明。
 */
class CopyDirectHookSourceTest {

    private fun source(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    private val hook = source("src/main/java/io/github/hypercopy/hook/CopyDirectHook.java")
    private val bridge = source("src/main/java/io/github/hypercopy/hook/CopyDirectBridge.kt")
    private val entry = source("src/main/java/io/github/hypercopy/hook/HookEntry.java")
    private val scope = source("src/main/resources/META-INF/xposed/scope.list")

    @Test
    fun `作用域里必须有澎湃AI引擎`() {
        // 没有这一行，模块在那个进程里根本不加载，功能再对也不会生效
        assertTrue(scope.lines().map { it.trim() }.contains("com.xiaomi.aicr"))
    }

    @Test
    fun `作用域以 scope list 为准`() {
        // staticScope=false 时框架不照 scope.list 下发，那一行等于没写：
        // 系统框架能用是因为用户手动勾过，澎湃 AI 引擎没人勾就一次都没被注入过。
        val prop = source("src/main/resources/META-INF/xposed/module.prop")
        assertTrue(prop.contains("staticScope=true"))
    }

    @Test
    fun `入口在包加载时只认自己的目标包`() {
        assertTrue(entry.contains("onPackageLoaded"))
        assertTrue(entry.contains("CopyDirectHook.isTargetProcess("))
        // 只比 equals 的话，进程名带 `:子进程` 后缀就整条链路静默失效
        assertTrue(hook.contains("startsWith(TARGET_PACKAGE + \":\")"))
    }

    @Test
    fun `包加载之外还有一次挂载机会`() {
        // onPackageLoaded 那一刻 Application 还没建好；厂商 App 里有些类要等 Application 起来才可达
        assertTrue(entry.contains("onPackageReady"))
        assertTrue(hook.contains("synchronized boolean install("))
    }

    @Test
    fun `进没进 aicr 进程能从 App 侧看见`() {
        // logcat 会被刷、探针文件在别人沙盒里；写进自家 prefs 才是用户不用 root 也能读到的那一份
        assertTrue(entry.contains("CopyDirectHook.noteProcess("))
        assertTrue(hook.contains("已进入进程"))
        assertTrue(hook.contains("writeStateUnlessOk"))
    }

    @Test
    fun `系统没认出文本时也要能补一个气泡`() {
        // 系统内置清单里没有这个 App，它会给 target_code != 0；这时候气泡照样在（页面上的
        // 「打开链接」），只是没人换目标。所以不能在这里提前 return，得交给 f() 造一个成功结果，
        // 造不出来才放行——判断落在 f() 的返回值上，而不是提前猜系统要不要气泡。
        assertTrue(hook.contains("target_code"))
        assertTrue(hook.contains("pack.invoke(null, decision.getTitle()"))
        assertTrue(hook.contains("f() 没能造出成功结果，放行系统结果"))
        // 规则没命中仍然原样放行：不能凭空给每条复制都塞一个气泡
        assertTrue(hook.contains("规则没命中，放行系统结果"))
    }

    @Test
    fun `改写失败一律原样放行`() {
        assertTrue(hook.contains("catch (Throwable throwable)"))
        assertTrue(hook.contains("return original;"))
    }

    @Test
    fun `匹配走的是同一份规则引擎`() {
        // 自己另写一套匹配，早晚和 App 里的结果不一致（候选顺序、退让链、浏览器兜底都算在内）
        assertTrue(bridge.contains("resolveRuleCandidates("))
        assertTrue(bridge.contains("rulesFromJson("))
    }

    @Test
    fun `图标落在系统自己认的目录和 authority 上`() {
        assertTrue(bridge.contains("action_copy_direct_icon"))
        assertTrue(bridge.contains("HceFileProvider"))
    }

    @Test
    fun `规则快照由 App 推、hook 只读`() {
        val sync = source("src/main/java/io/github/hypercopy/data/rules/RuleSnapshotSync.kt")
        assertTrue(sync.contains("Config.KEY_RULES_SNAPSHOT"))
        assertTrue(sync.contains("rulesToJson("))
        // hook 侧不许自己读规则文件（跨 uid 读不到），只读 prefs 快照
        assertEquals(false, hook.contains("filesDir"))
    }

    @Test
    fun `hook 每一步都留可外部读取的痕迹`() {
        // App 侧跨进程读状态本身就可能读不到，真机排查只能靠日志和那个探针文件
        assertTrue(hook.contains("CopyDirectProbe.mark("))
        assertTrue(hook.contains("install: 已挂上"))
        val probe = source("src/main/java/io/github/hypercopy/hook/CopyDirectProbe.java")
        assertTrue(probe.contains("hypercopy_probe.log"))
        assertTrue(probe.contains("getExternalCacheDir"))
    }

    @Test
    fun `系统有没有调用过入口也要留痕`() {
        // 「hook 挂上了」和「系统真的走这条路」是两件事。只有前者时，状态写着 ok、
        // 气泡却一动不动，谁也说不清是没注入还是注入了没被调用。所以入口第一枪必须落一条。
        val hook = source("src/main/java/io/github/hypercopy/hook/CopyDirectHook.java")
        assertTrue(hook.contains("Config.KEY_COPY_DIRECT_CALL"))
        assertTrue(hook.contains("noteCalled(module, targetCode, requested)"))
        val status = source("src/main/java/io/github/hypercopy/data/settings/CopyDirectStatus.kt")
        assertTrue(status.contains("fun called("))
        val card = source("src/main/java/io/github/hypercopy/ui/pages/diagnostics/DiagnosticsCards.kt")
        assertTrue(card.contains("CopyDirectStatus.called("))
    }

    @Test
    fun `不是复制直达模式就不改写系统气泡`() {
        val hook = source("src/main/java/io/github/hypercopy/hook/CopyDirectHook.java")
        // hook 常驻 aicr 进程，跟 App 侧选的模式无关；不设这道闸门，
        // 用户选回超级岛时系统气泡照样被改成规则目标，两套 UI 同时出现且各说各的。
        assertTrue(hook.contains("Config.KEY_JUMP_NOTIFICATION_MODE"))
        assertTrue(hook.contains("boolean requested = rewriteRequested(module)"))
        assertTrue(hook.contains("if (!requested) return original;"))
    }

    @Test
    fun `气泡目标由 cue 决定，不能只挂 handler`() {
        // pm4.b 只是上游结账：气泡最终写进去的包名来自 cue 的 copy_text_jump_app_package。
        // 只挂 handler 会得到最难查的一种失败——hook 装上了、日志也有，气泡却一动不动。
        val cue = source("src/main/java/io/github/hypercopy/hook/CopyDirectCue.java")
        assertTrue(cue.contains("COPY_TEXT_JUMP_APP_PACKAGE_KEY"))
        assertTrue(cue.contains("COPY_TEXT_CUE_TITLE_KEY"))
        assertTrue(cue.contains("COPY_TEXT_JUMP_APP_NAME_KEY"))
        assertTrue(entry.contains("CopyDirectCue.install("))
    }

    @Test
    fun `选了复制直达就不再发岛`() {
        val coordinator = source("src/main/java/io/github/hypercopy/clipboard/jump/PendingJumpCoordinator.kt")
        // 以前要先问一句 CopyDirectStatus.isActive：读不到就降级发岛，
        // 于是系统气泡和我们的岛同时出现。这个判断必须消失，不是改条件。
        // 现在整条分派交给纯函数 jumpDelivery（见 JumpDeliveryTest），协调器只按结果走。
        assertTrue(coordinator.contains("jumpDelivery(configured)"))
        assertTrue(coordinator.contains("JumpDelivery.Silent"))
        assertEquals(false, coordinator.contains("CopyDirectStatus"))
    }
}
