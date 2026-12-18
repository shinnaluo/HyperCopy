package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「这一屏没有内容」只有一种长相：居中标题 + 一行灰色说明 +（可选）一颗主色按钮。
 *
 * 以前每个页面自己拼：有的只写一行灰字、留白拿卡片内边距顶，有的干脆什么都不显示。
 * 口径定在 `EmptyPage` / `EmptyTextBlock` 之后，页面里再手搓空态就是回退。
 */
class EmptyStateUnifiedTest {

    private fun source(path: String): String? = File(path).takeIf { it.exists() }?.readText()

    @Test
    fun `系统链接详情页的空态走统一组件`() {
        val text = source("src/main/java/io/github/hypercopy/ui/pages/system-link-detail/SystemLinkAppDetailPage.kt")
            ?: return
        // 只看「app 取不到」那一支，页面别处正常用 body2 不算回退
        val branch = text.substringAfter("val app = systemLinkApp").substringBefore("paddingValues)")
        assertTrue("应用不可用时要走 EmptyPage", branch.contains("EmptyPage("))
        assertFalse(
            "页面里不该再手写一行灰色 body2 当空态",
            branch.contains("textStyles.body2"),
        )
    }

    @Test
    fun `空态组件的标题 说明 按钮三档样式固定`() {
        val text = source("src/main/java/io/github/hypercopy/ui/components/EmptyPage.kt") ?: return
        assertTrue("标题走 title3", text.contains("style = MiuixTheme.textStyles.title3"))
        assertTrue("说明走 body2", text.contains("style = MiuixTheme.textStyles.body2"))
        assertTrue(
            "说明用次要文字色，不能跟标题同色",
            text.contains("color = MiuixTheme.colorScheme.onSurfaceVariantSummary"),
        )
        assertTrue("唯一的按钮用主色", text.contains("textButtonColorsPrimary()"))
        assertTrue("页面级留白只有 PagePadding", text.contains("padding(horizontal = PagePadding, vertical = PagePadding)"))
    }

    @Test
    fun `新增的空态标题中英文都有`() {
        listOf(
            "src/main/res/values/strings.xml",
            "src/main/res/values-en/strings.xml",
        ).forEach { path ->
            val text = source(path) ?: return@forEach
            assertTrue("$path 缺 system_link_app_unavailable_title", text.contains("system_link_app_unavailable_title"))
        }
    }
}
