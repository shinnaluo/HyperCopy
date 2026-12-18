package io.github.hypercopy.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.StateTagCornerRadius
import io.github.hypercopy.ui.framework.StateTagFontSize
import io.github.hypercopy.ui.framework.StateTagPaddingHorizontal
import io.github.hypercopy.ui.framework.StateTagPaddingVertical
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 行上的状态小标签（「已停用」「部分停用」「部分选中」）。
 *
 * 以前它是 `RuleRows.kt` 里的私有实现，尺寸也写死在那边：字号 11sp、圆角 6dp、
 * 内边距 6/1dp 全是裸值，而全 App 其它字号都走 `AppDimens`。提出来之后，
 * 文案由调用方给，样式只有这一份，两套规则行不会再长得不一样。
 */
@Composable
fun RowStateTag(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        fontSize = StateTagFontSize,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        maxLines = 1,
        modifier = modifier
            .padding(start = SpacingXs)
            .clip(RoundedCornerShape(StateTagCornerRadius))
            .background(MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.12f))
            .padding(horizontal = StateTagPaddingHorizontal, vertical = StateTagPaddingVertical),
    )
}
