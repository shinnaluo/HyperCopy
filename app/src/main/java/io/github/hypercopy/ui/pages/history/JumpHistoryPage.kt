package io.github.hypercopy.ui.pages.history

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hypercopy.Config
import io.github.hypercopy.R
import io.github.hypercopy.clipboard.AppClipboard
import io.github.hypercopy.data.events.EventEntry
import io.github.hypercopy.data.history.JumpHistoryEntry
import io.github.hypercopy.ui.components.EmptyPage
import io.github.hypercopy.data.events.EventKind
import io.github.hypercopy.ui.components.CategoryChip
import io.github.hypercopy.ui.components.GroupHeader
import io.github.hypercopy.ui.components.HyperSearchBar
import io.github.hypercopy.ui.components.PackageIcon
import io.github.hypercopy.ui.components.eventKindColor
import io.github.hypercopy.ui.components.eventKindLabel
import io.github.hypercopy.ui.framework.AppTimeText
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.ListRowVerticalPadding
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.toast
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 活动记录：上半部分是「最近事件」（命中/未命中/跳过/超时/监听重建），
 * 下半部分才是「成功跳转」的链接明细。一个入口把「为什么没跳」也讲清楚。
 *
 * 两段各留 100 条，以前是把 200 行一次性组合进同一个 Card，进页面必然顿一下；
 * 现在默认只铺最近 [COLLAPSED_COUNT] 条，要往前翻得自己点开。
 */
@Composable
fun JumpHistoryPage(
    entries: List<JumpHistoryEntry>,
    events: List<EventEntry>,
    modifier: Modifier = Modifier,
    topContentPadding: Dp = PagePadding,
    bottomContentPadding: Dp = 16.dp,
    onEntryClick: (JumpHistoryEntry) -> Unit = {},
    onEventClick: (EventEntry) -> Unit = {},
) {
    if (entries.isEmpty() && events.isEmpty()) {
        EmptyPage(
            title = stringResource(R.string.events_empty),
            summary = stringResource(R.string.events_empty_summary),
            modifier = modifier.padding(top = topContentPadding, bottom = bottomContentPadding),
        )
        return
    }

    var eventsExpanded by remember { mutableStateOf(false) }
    var entriesExpanded by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    // 按结果类型筛：翻「为什么没跳」的时候，先把一页成功记录滤掉
    var eventFilter by remember { mutableStateOf(EventFilter.All) }

    // 长按复制：验证码、链接、说明都能直接拿走，省得进详情再长按。
    // 走 AppClipboard 的校验版：写不进去时不弹「已复制」，免得用户以为拿走了
    val context = LocalContext.current
    val copyText: (String) -> Unit = { text ->
        if (text.isNotBlank()) {
            val ok = AppClipboard.copyVerified(
                context = context,
                text = text,
                label = Config.CLIP_LABEL_TEXT,
            )
            context.toast(if (ok) R.string.events_copy_done else R.string.clipboard_copy_failed)
        }
    }

    // 搜索只在这一页里过滤，不改动仓库里的记录：找不到就把「没有匹配」摆出来，别让用户以为记录被清空了
    val filteredEvents = remember(events, query, eventFilter) {
        val byKind = eventFilter.kinds?.let { kinds -> events.filter { it.kind in kinds } } ?: events
        if (query.isBlank()) {
            byKind
        } else {
            byKind.filter { event ->
                event.detail.contains(query, ignoreCase = true) ||
                    event.code?.contains(query, ignoreCase = true) == true
            }
        }
    }
    val filteredEntries = remember(entries, query) {
        if (query.isBlank()) {
            entries
        } else {
            entries.filter { entry ->
                entry.appLabel.contains(query, ignoreCase = true) ||
                    entry.packageName.contains(query, ignoreCase = true) ||
                    entry.ruleName.contains(query, ignoreCase = true) ||
                    entry.link.contains(query, ignoreCase = true)
            }
        }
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
        item(key = "history_search") {
            HyperSearchBar(
                query = query,
                onQueryChange = { query = it },
                label = stringResource(R.string.events_search_hint),
            )
        }
        item(key = "history_filter") {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                EventFilter.entries.forEach { filter ->
                    CategoryChip(
                        text = stringResource(filter.labelRes),
                        selected = filter == eventFilter,
                        onClick = { eventFilter = filter },
                    )
                }
            }
        }
        if (filteredEvents.isEmpty() && filteredEntries.isEmpty()) {
            item(key = "history_no_match") {
                Text(
                    text = stringResource(R.string.events_search_empty),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
                )
            }
        }
        if (filteredEvents.isNotEmpty()) {
            item { GroupHeader(topPadding = 0.dp, text = stringResource(R.string.events_section_events)) }
            item {
                Card {
                    val visible = if (eventsExpanded) filteredEvents else filteredEvents.take(COLLAPSED_COUNT)
                    visible.forEach { event ->
                        EventRow(
                            event = event,
                            timeText = AppTimeText.stamp(event.at),
                            onClick = { onEventClick(event) },
                            onCopy = copyText,
                        )
                    }
                    ExpandToggle(
                        total = filteredEvents.size,
                        expanded = eventsExpanded,
                        onToggle = { eventsExpanded = !eventsExpanded },
                    )
                }
            }
        }
        if (entries.isNotEmpty()) {
            item { GroupHeader(topPadding = 0.dp, text = stringResource(R.string.events_section_jumps)) }
            item {
                Card {
                    val visible = if (entriesExpanded) filteredEntries else filteredEntries.take(COLLAPSED_COUNT)
                    visible.forEach { entry ->
                        HistoryRow(
                            leading = { PackageIcon(packageName = entry.packageName) },
                            title = entry.appLabel.ifBlank { entry.packageName },
                            timeText = AppTimeText.stamp(entry.at),
                            lines = listOfNotNull(
                                entry.ruleName.takeIf { it.isNotBlank() },
                                entry.link.takeIf { it.isNotBlank() },
                            ),
                            onClick = { onEntryClick(entry) },
                            onLongClick = {
                                copyText(entry.link.ifBlank { entry.appLabel.ifBlank { entry.packageName } })
                            },
                        )
                    }
                    ExpandToggle(
                        total = filteredEntries.size,
                        expanded = entriesExpanded,
                        onToggle = { entriesExpanded = !entriesExpanded },
                    )
                }
            }
        }
        // 记录会自己消失，界面上得说清楚：否则用户找不到三天前那一条，只会当成丢数据
        item(key = "history_retention") {
            Text(
                text = stringResource(R.string.events_retention_hint),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp),
            )
        }
    }
}

/** 折叠时每段各铺这么多条；要往下翻的多半是刚发生的事，没必要一次铺满 100 条。 */
private const val COLLAPSED_COUNT = 20

/**
 * 活动记录的类型筛选。
 *
 * 九种事件直接铺九个胶囊太长，按用户实际会问的问题归成四组：
 * 「跳没跳成」「为什么跳过」「出错」「验证码」。
 */
private enum class EventFilter(val labelRes: Int, val kinds: Set<EventKind>?) {
    All(R.string.event_filter_all, null),
    Matched(R.string.event_filter_matched, setOf(EventKind.Matched)),
    Skipped(R.string.event_filter_skipped, setOf(EventKind.Skipped, EventKind.NoMatch)),
    Failed(
        R.string.event_filter_failed,
        setOf(EventKind.Timeout, EventKind.LaunchFailed, EventKind.PermissionLost, EventKind.MonitorStopped),
    ),
    SmsCode(R.string.event_filter_sms_code, setOf(EventKind.SmsCode)),
}


/** 只在真的还有没显示的内容时才出现；展开后给一条「收起」，省得滑回顶部。 */
@Composable
private fun ExpandToggle(total: Int, expanded: Boolean, onToggle: () -> Unit) {
    if (total <= COLLAPSED_COUNT) return
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        TextButton(
            text = if (expanded) {
                stringResource(R.string.events_show_less)
            } else {
                stringResource(R.string.events_show_all, total)
            },
            onClick = onToggle,
        )
    }
}

@Composable
private fun EventRow(
    event: EventEntry,
    timeText: String,
    onClick: () -> Unit,
    onCopy: (String) -> Unit,
) {
    val dot = @Composable {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(eventKindColor(event.kind)),
        )
    }
    // 验证码行把码本身放到标题位：翻历史时一眼就能看到六位数字，来源和时间各归各位
    val code = event.code
    // 长按优先复制码，没有码就复制那行说明（命中规则名 / 失败原因都在里面）
    val copyValue = code ?: event.detail
    if (code != null) {
        HistoryRow(
            leading = dot,
            title = code,
            timeText = timeText,
            lines = listOfNotNull(event.detail.takeIf { it.isNotBlank() }),
            onClick = onClick,
            onLongClick = { onCopy(copyValue) },
        )
    } else {
        HistoryRow(
            leading = dot,
            title = eventKindLabel(event.kind),
            timeText = timeText,
            lines = listOfNotNull(event.detail.takeIf { it.isNotBlank() }),
            onClick = null,
            onLongClick = { onCopy(copyValue) },
        )
    }
}

/**
 * 事件与跳转共用的一行：左边一个标记（圆点或应用图标），右边标题 + 时间，
 * 下面最多两行说明。两种记录本来只有左边那个标记不一样，没必要各写一份。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryRow(
    leading: @Composable () -> Unit,
    title: String,
    timeText: String,
    lines: List<String>,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val base = Modifier.fillMaxWidth()
    val inner = Modifier.padding(horizontal = CardInnerPadding, vertical = ListRowVerticalPadding)
    // 有长按就统一走 combinedClickable：以前这里只挂 clickable，长按没有任何反应
    val rowModifier = if (onClick == null && onLongClick == null) {
        base.then(inner)
    } else {
        base.combinedClickable(onClick = { onClick?.invoke() }, onLongClick = onLongClick).then(inner)
    }
    Row(modifier = rowModifier, verticalAlignment = Alignment.CenterVertically) {
        leading()
        Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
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
            lines.take(2).forEachIndexed { index, line ->
                Text(
                    text = line,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = if (index == 0) 2.dp else 0.dp),
                )
            }
        }
    }
}