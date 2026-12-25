package io.github.hypercopy.ui.pages.applist

/**
 * 应用名单列表的排序：**已启用的排前面**，组内仍按名称排。
 *
 * 为什么要有这条：名单长起来以后（几百个应用），打开页面滑三屏才找到自己刚开的那个，
 * 想确认「我现在到底拦了哪几个」得从头翻。置顶之后已选的都在最上面，勾一个就往上跳一行，
 * 未选的照原样留在下面。
 *
 * 为什么写成纯函数：`AppListPage` 是 Compose 页面，在 JVM 单测里跑不起来；排序这种
 * 「结果对不对一眼就能验」的逻辑放这儿，可以直接断言，也顺手挡住「以后有人顺手按包名重排」。
 */
internal object AppListOrder {

    /**
     * @param isSelected 这一项当前是否启用
     * @param label 用于组内排序的名称
     */
    fun <T> bySelection(items: List<T>, isSelected: (T) -> Boolean, label: (T) -> String): List<T> =
        items.sortedWith(
            compareByDescending<T> { isSelected(it) }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { label(it) },
        )
}
