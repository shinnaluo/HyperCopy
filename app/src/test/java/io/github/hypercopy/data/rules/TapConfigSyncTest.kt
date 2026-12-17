package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 点击拦截那份精简表的拍平逻辑。
 *
 * 这张表是 App 进程算出来、宿主进程照着用的：这里少一行，宿主那边就静默少一个候选——
 * 不报错、不打日志，只能靠这里守住。
 *
 * 只测拍平不测序列化：单测里 `org.json` 是 android.jar 的桩，所有方法返回 null，
 * 真去 put 一下就 NPE 了。
 */
class TapConfigSyncTest {

    private fun rule(
        name: String,
        pkg: String,
        regex: String = "^https?://m\\.tb\\.cn/",
        category: RuleCategory = RuleCategory.Link,
        enabled: Boolean = true,
        component: String = "",
        triggers: List<String> = emptyList(),
    ) = RuleConfig(
        name = name,
        category = category,
        enabled = enabled,
        matchRegex = regex,
        parameterRegex = "",
        triggerRegexes = triggers,
        target = RuleTarget(
            type = RuleTargetType.Url,
            template = "taobao://item?url={url}",
            packageName = pkg,
            component = component,
        ),
    )

    @Test
    fun `only enabled link rules with a package are exported`() {
        val entries = TapConfigSync.tapRuleEntries(
            listOf(
                rule("淘宝短链", "com.taobao.taobao"),
                rule("停用的", "com.taobao.taobao", enabled = false),
                rule("文本类", "com.taobao.taobao", category = RuleCategory.Text),
                rule("没包名", "  "),
                rule("没正则", "com.taobao.taobao", regex = ""),
            ),
        ) { it }
        assertEquals(1, entries.size)
        assertEquals("淘宝短链", entries[0].name)
        assertEquals(listOf("com.taobao.taobao"), entries[0].apps.map { it.packageName })
    }

    @Test
    fun `trigger regexes are carried over, match regex is the fallback`() {
        val withTriggers = TapConfigSync.tapRuleEntries(
            listOf(rule("淘宝短链", "com.taobao.taobao", triggers = listOf("^https?://m\\.tb\\.cn/", "^https?://e\\.tb\\.cn/"))),
        ) { it }
        assertEquals(2, withTriggers[0].patterns.size)

        val fallback = TapConfigSync.tapRuleEntries(listOf(rule("只有 matchRegex", "com.taobao.taobao"))) { it }
        assertEquals(listOf("^https?://m\\.tb\\.cn/"), fallback[0].patterns)
    }

    @Test
    fun `app label falls back to the package name`() {
        val entries = TapConfigSync.tapRuleEntries(listOf(rule("淘宝短链", "com.taobao.taobao"))) { null }
        assertEquals("com.taobao.taobao", entries[0].apps[0].label)
        assertTrue(entries[0].apps[0].component.isEmpty())

        val labelled = TapConfigSync.tapRuleEntries(listOf(rule("淘宝短链", "com.taobao.taobao"))) { "淘宝" }
        assertEquals("淘宝", labelled[0].apps[0].label)

        val blank = TapConfigSync.tapRuleEntries(listOf(rule("淘宝短链", "com.taobao.taobao"))) { "  " }
        assertEquals("com.taobao.taobao", blank[0].apps[0].label)
    }

    @Test
    fun `component is kept when the rule pins one`() {
        val entries = TapConfigSync.tapRuleEntries(
            listOf(rule("115 云下载", "com.ylmf.androidclient", component = "com.ylmf.androidclient/.WebDownActivity")),
        ) { "115生活" }
        assertEquals("com.ylmf.androidclient/.WebDownActivity", entries[0].apps[0].component)
    }

    @Test
    fun `empty rule list yields empty entries`() {
        assertTrue(TapConfigSync.tapRuleEntries(emptyList()) { it }.isEmpty())
    }
}