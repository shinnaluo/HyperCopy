package io.github.hypercopy.ui.framework

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * 全 App 统一的间距刻度。
 *
 * 页面左右留白固定 12dp，卡片内容左右固定 14dp，
 * 这样所有页面（首页、规则、云规则、设置、诊断）的文字都落在同一条 26dp 竖线上。
 */
val PagePadding = 12.dp

/** 卡片内容区的左右内边距。 */
val CardInnerPadding = 14.dp

/** 状态色只在这里定义一次，页面里不要再写十六进制。 */
object StatusColors {
    val Success = Color(0xFF36D167)
    val Warning = Color(0xFFE07000)
    val Danger = Color(0xFFFF5A52)
}