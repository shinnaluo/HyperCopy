package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ATMS 的三层 `startActivity*` 是同一根链条，一次点击只能判一次。
 *
 * AOSP 里 `startActivity(...)` 的方法体只有一句 `return startActivityAsUser(...)`，
 * `public startActivityAsUser(...)` 又只是转给带 `validateIncomingUser` 的私有重载；这三层
 * 都带 Intent 形参，于是都被 hook 上。不做重入保护的话，用户点一次链接要跑三遍判定：
 * 未命中时往 App 发三条一模一样的探针广播，诊断页「最近判定」只留 6 条，一次点击占掉一半。
 *
 * 这条在真机上表现为「诊断页里全是同一条」，看不出是 bug，所以钉在源码上。
 */
class LinkHookSingleDecisionSourceTest {

    private val hook: String = File("src/main/java/io/github/hypercopy/hook/HookEntry.java")
        .takeIf { it.exists() }
        ?.readText()
        .orEmpty()

    @Test
    fun `拦截器里有线程内的重入计数`() {
        assertTrue(hook.contains("LINK_INTERCEPT_DEPTH"))
        assertTrue(hook.contains("ThreadLocal.withInitial(() -> new int[1])"))
    }

    @Test
    fun `内层重载直接放行不再判定`() {
        assertTrue(hook.contains("if (depth[0] > 0) return chain.proceed();"))
    }

    @Test
    fun `计数在判定前加一、在 finally 里减回`() {
        val increment = hook.indexOf("depth[0]++;")
        val decision = hook.indexOf("redirect = buildLinkRedirectIntent(")
        val decrement = hook.indexOf("depth[0]--;")
        assertTrue("应先把计数加上再判定", increment in 0 until decision)
        assertTrue("减回必须放在 finally 里", decrement > decision && hook.contains("} finally {\n                        depth[0]--;"))
    }
}
