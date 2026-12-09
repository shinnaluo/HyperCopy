package io.github.hypercopy.ui.pages.history

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hypercopy.R
import io.github.hypercopy.data.events.EventEntry
import io.github.hypercopy.data.history.JumpHistoryEntry
import io.github.hypercopy.ui.components.PackageIcon
import io.github.hypercopy.ui.components.eventKindColor
import io.github.hypercopy.ui.components.eventKindLabel
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.PagePadding
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 活动记录：上半部分是「最近事件」（命中/未命中/跳过/超时/监听重建），
 * 下半部分才是「成功跳转」的链接明细。一个入口把「为什么没跳」也讲清楚。
 */
@Composable
fun JumpHistoryPage(
    entries: List<JumpHistoryEntry>,
    events: List<EventEntry>,
    modifier: Modifier = Modifier,
    topContentPadding: Dp = PagePadding,
    bottomContentPadding: Dp = 16.dp,
    onEntryClick: (JumpHistoryEntry) -> Unit = {},
) {
    val timeFormatter = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }

    if (entries.isEmpty() && events.isEmpty()) {
        Column(
            modifier = modifier.fillMaxSize().padding(top = topContentPadding, bottom = bottomContentPadding),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.events_empty),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = stringResource(R.string.events_empty_summary),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = PagePadding,
            top = topContentPadding,
            end = PagePadding,
            bottom = bottomContentPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (events.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.events_section_events)) }
            item {
                Card {
                    events.forEach { event ->
                        EventRow(event = event, timeText = timeFormatter.format(Date(event.at)))
                    }
                }
            }
        }
        if (entries.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.events_section_jumps)) }
            item {
                Card {
                    entries.forEach { entry ->
                        JumpHistoryRow(
                            entry = entry,
                            timeText = timeFormatter.format(Date(entry.at)),
                            onClick = { onEntryClick(entry) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.title3,
        modifier = Modifier.padding(start = 4.dp),
    )
}

@Composable
private fun EventRow(event: EventEntry, timeText: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = CardInnerPadding, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(eventKindColor(event.kind)),
        )
        Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = eventKindLabel(event.kind),
                    style = MiuixTheme.textStyles.headline1,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = timeText,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            if (event.detail.isNotBlank()) {
                Text(
                    text = event.detail,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun JumpHistoryRow(entry: JumpHistoryEntry, timeText: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = CardInnerPadding, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PackageIcon(packageName = entry.packageName)
        Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = entry.appLabel.ifBlank { entry.packageName },
                    style = MiuixTheme.textStyles.headline1,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = timeText,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Text(
                text = entry.ruleName.ifBlank { entry.packageName },
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
            if (entry.link.isNotBlank()) {
                Text(
                    text = entry.link,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}