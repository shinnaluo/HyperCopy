package io.github.hypercopy.clipboard.handling

import io.github.hypercopy.Config
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 名单两种模式对「来源不明」的处理必须相反。
 *
 * 以前两条监听链路对「不明」的表达不一样：hook 送字面量 `unknown`（非空，白名单会挡），
 * Shizuku 取不到前台包时是空串（被 `source.isBlank() -> false` 放过去）。同一个「取不到来源」，
 * 换个监听方式结论相反——白名单在 Shizuku 下等于没设。
 */
class AppListPolicyTest {

    private val list = setOf("com.taobao.taobao", "com.tencent.mm")

    @Test
    fun `白名单只放行名单里的来源`() {
        assertFalse(skip("com.taobao.taobao", Config.APP_LIST_WORK_MODE_WHITELIST))
        assertTrue(skip("com.example.other", Config.APP_LIST_WORK_MODE_WHITELIST))
    }

    @Test
    fun `白名单下来源不明按不处理算`() {
        assertTrue(skip("", Config.APP_LIST_WORK_MODE_WHITELIST))
        assertTrue(skip("unknown", Config.APP_LIST_WORK_MODE_WHITELIST))
    }

    @Test
    fun `黑名单只挡名单里的来源 不明照常处理`() {
        assertTrue(skip("com.taobao.taobao", Config.APP_LIST_WORK_MODE_BLACKLIST))
        assertFalse(skip("com.example.other", Config.APP_LIST_WORK_MODE_BLACKLIST))
        // 黑名单是「这些别管」：来源不明谈不上命中，没理由为它把功能关掉
        assertFalse(skip("", Config.APP_LIST_WORK_MODE_BLACKLIST))
        assertFalse(skip("unknown", Config.APP_LIST_WORK_MODE_BLACKLIST))
    }

    @Test
    fun `未知模式一律按不挡处理`() {
        // 老版本存下来的值、或以后新模式：认不出就别拦，功能不能用比拦错更糟
        assertFalse(skip("com.taobao.taobao", "off"))
        assertFalse(skip("", "off"))
    }

    private fun skip(source: String, mode: String): Boolean = shouldSkipByAppList(source, mode, list)
}
