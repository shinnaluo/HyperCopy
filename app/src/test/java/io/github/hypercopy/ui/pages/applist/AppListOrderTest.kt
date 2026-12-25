package io.github.hypercopy.ui.pages.applist

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 应用名单列表的排序口径：已启用的排前面，组内仍按名称。
 *
 * 这条排序很轻，但错了很难看出来：用户只会觉得「我明明开了它，怎么还在下面」。
 */
class AppListOrderTest {

    private data class App(val label: String, val packageName: String)

    private val apps = listOf(
        App("微信", "com.tencent.mm"),
        App("QQ", "com.tencent.mobileqq"),
        App("BiliPai", "com.android.purebilibili"),
        App("115生活", "com.ylmf.androidclient"),
    )

    private fun order(selected: Set<String>): List<String> =
        AppListOrder.bySelection(
            items = apps,
            isSelected = { it.packageName in selected },
            label = { it.label },
        ).map { it.packageName }

    @Test
    fun `没有启用项时仍然按名称排`() {
        assertEquals(
            listOf("com.ylmf.androidclient", "com.android.purebilibili", "com.tencent.mobileqq", "com.tencent.mm"),
            order(emptySet()),
        )
    }

    @Test
    fun `启用的置顶，组内保持名称顺序`() {
        assertEquals(
            listOf("com.tencent.mobileqq", "com.tencent.mm", "com.ylmf.androidclient", "com.android.purebilibili"),
            order(setOf("com.tencent.mm", "com.tencent.mobileqq")),
        )
    }

    @Test
    fun `全部启用时与名称顺序一致`() {
        assertEquals(
            order(emptySet()),
            order(apps.map { it.packageName }.toSet()),
        )
    }

    @Test
    fun `勾选状态不改变条目数量`() {
        assertEquals(apps.size, order(setOf("com.tencent.mm")).size)
    }
}
