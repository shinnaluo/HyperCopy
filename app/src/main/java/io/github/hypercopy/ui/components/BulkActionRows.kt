package io.github.hypercopy.ui.components

/**
 * 批量动作按钮怎么分行。
 *
 * 多选条里的动作最多四个（启用 / 停用 / 批量换应用 / 移动）。原来四个挤在一行、各自
 * `weight(1f)` 等宽，360dp 屏上每个只剩七十多 dp：中文「批量换应用」五个字、英文
 * 「App for all」比这还长，要么折成两行把按钮撑高，要么被截断成「批量换…」。
 *
 * 改成一行最多两个：每个按钮拿到半屏宽度，任何文案都放得下，顺序也稳定
 * （启用/停用一行，换应用/移动一行）。
 */
internal const val BULK_ACTIONS_PER_ROW = 2

/** 把动作按 [perRow] 个一行切开；空列表返回空列表。 */
internal fun <T> bulkActionRows(items: List<T>, perRow: Int = BULK_ACTIONS_PER_ROW): List<List<T>> {
    if (items.isEmpty()) return emptyList()
    if (perRow <= 0) return listOf(items)
    return items.chunked(perRow)
}
