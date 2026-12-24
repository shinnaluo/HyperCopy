package io.github.hypercopy.ui.pages.history

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import io.github.hypercopy.clipboard.AppClipboard
import io.github.hypercopy.Config
import io.github.hypercopy.data.events.EventEntry
import io.github.hypercopy.data.events.EventKind
import io.github.hypercopy.data.events.RecordStats
import io.github.hypercopy.data.events.isCodeMiss
import io.github.hypercopy.data.events.summarizeRecords
import io.github.hypercopy.data.history.JumpHistoryEntry
import io.github.hypercopy.data.history.JumpResult
import io.github.hypercopy.R
import io.github.hypercopy.ui.components.LoadingPage
import io.github.hypercopy.ui.components.CategoryChip
import io.github.hypercopy.ui.components.EmptyPage
import io.github.hypercopy.ui.components.EmptyTextBlock
import io.github.hypercopy.ui.components.eventKindColor
import io.github.hypercopy.ui.components.eventKindLabel
import io.github.hypercopy.ui.components.GroupHeader
import io.github.hypercopy.ui.components.PackageIcon
import io.github.hypercopy.ui.framework.AppTimeText
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.ListRowVerticalPadding
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.pageContentPadding
import io.github.hypercopy.ui.framework.toast
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.unit.dp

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
    /** 两份记录还在盘上读：先摆一个转圈，别让「没有记录」抢先闪一下。 */
    loading: Boolean = false,
    modifier: Modifier = Modifier,
    topContentPadding: Dp = PagePadding,
    bottomContentPadding: Dp = PageBottomInset,
    onRetryEntry: (JumpHistoryEntry) -> Unit = {},
) {
    if (loading && entries.isEmpty() && events.isEmpty()) {
        LoadingPage(modifier = modifier.padding(top = topContentPadding))
        return
    }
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
    // 分类筛选：验证码、短信、未识别各是一类，以前只有「全部 / 未识别」两档，
    // 短信记录进来以后不分就没法只看短信（一天几十条会把码挤下去）
    var filter by remember { mutableStateOf(RecordFilter.All) }
    val stats = remember(events) { summarizeRecords(events, System.currentTimeMillis()) }
    val visibleEvents = remember(events, filter) { events.filter { filter.accepts(it) } }

    // 这一页就是「偶尔翻一眼」：不搜、不删、不导出，只往下看。
    // 记录本身 3 天自动过期，界面上留一句说明就够。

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
            context.toast(if (ok) R.string.action_copied else R.string.clipboard_copy_failed)
        }
    }

    // 点击和长按在这页是同一件事：把这条记录的链接拿走。以前点击走 Activity 里另一套复制
    // （另一个 toast、另一个失败文案），长按走这里的 copyText——同一个动作两处实现，
    // 两边的文案还会各自演化。现在两条手势都走这一处，说法只剩一种。
    val copyLink: (JumpHistoryEntry) -> Unit = { entry ->
        val text = historyCopyText(entry.link)
        if (text != null) copyText(text) else context.toast(R.string.events_copy_no_link)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = pageContentPadding(top = topContentPadding, bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(SpacingMd),
    ) {
        if (events.isNotEmpty()) {
            item { StatsCard(stats) }
            item { GroupHeader(topPadding = 0.dp, text = stringResource(R.string.events_section_events)) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(SpacingSm)) {
                    RecordFilter.entries.forEach { option ->
                        CategoryChip(
                            text = stringResource(option.labelRes),
                            selected = filter == option,
                            onClick = {
                                filter = option
                                // 筛出来的多半只有几条，还留着「展开」的状态会让人以为列表被切了
                                eventsExpanded = false
                            },
                        )
                    }
                }
            }
            item {
                Card {
                    if (visibleEvents.isEmpty()) {
                        // 筛空了也要说一句：不然一块空白 Card 看起来像加载失败。
                        // 和规则页同一个形态：给一次「回到全部」，省得用户自己回头去点 chips。
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(
                                horizontal = CardInnerPadding,
                                vertical = ListRowVerticalPadding,
                            ),
                        ) {
                            EmptyTextBlock(
                                title = stringResource(filter.emptyTitleRes),
                                summary = stringResource(filter.emptyHintRes),
                                actionLabel = stringResource(R.string.events_filter_all),
                                onAction = { filter = RecordFilter.All },
                            )
                        }
                    }
                    val visible = if (eventsExpanded) visibleEvents else visibleEvents.take(COLLAPSED_COUNT)
                    visible.forEach { event ->
                        EventRow(
                            event = event,
                            timeText = AppTimeText.stamp(event.at),
                            onCopy = copyText,
                        )
                    }
                    ExpandToggle(
                        total = visibleEvents.size,
                        expanded = eventsExpanded,
                        onToggle = { eventsExpanded = !eventsExpanded },
                    )
                }
            }
        }
        // 只看验证码/未识别时把跳转明细整段收起来：那部分是「跳没跳成」，和码无关，
        // 留着只会把要看的几行挤到屏幕外面
        if (filter == RecordFilter.All && entries.isNotEmpty()) {
            item { GroupHeader(topPadding = 0.dp, text = stringResource(R.string.events_section_jumps)) }
            item {
                Card {
                    val visible = if (entriesExpanded) entries else entries.take(COLLAPSED_COUNT)
                    visible.forEach { entry ->
                        HistoryRow(
                            leading = { PackageIcon(packageName = entry.packageName) },
                            title = entry.appLabel.ifBlank { entry.packageName },
                            timeText = AppTimeText.stamp(entry.at),
                            lines = listOfNotNull(
                                jumpOutcomeText(entry),
                                entry.ruleName.takeIf { it.isNotBlank() },
                                entry.link.takeIf { it.isNotBlank() },
                            ),
                            onClick = { copyLink(entry) },
                            // 尾部按钮：能重试给重试（这条记录页在前台，不受当初后台起 Activity 的限制）；
                            // 重试没意义的失败（目标 App 不认这类链接 / 只拉起 App 没进页面）给「浏览器打开」，
                            // 让用户换一条路把内容看到，而不是回剪贴板再复制一遍得到同样的结果
                            trailing = when (historyRowAction(entry.result, entry.reason, entry.link)) {
                                HistoryRowAction.RETRY -> {
                                    {
                                        TextButton(
                                            text = stringResource(R.string.history_retry),
                                            onClick = { onRetryEntry(entry) },
                                        )
                                    }
                                }
                                HistoryRowAction.BROWSE -> {
                                    {
                                        TextButton(
                                            text = stringResource(R.string.history_browse),
                                            onClick = { openInBrowser(context, entry.link) },
                                        )
                                    }
                                }
                                HistoryRowAction.NONE -> null
                            },
                            // 长按同样是「拿走这条链接」：没有链接时说一声，
                            // 不要把应用名或包名塞进剪贴板——用户以为复制到了链接，粘出去才发现是别的
                            onLongClick = { copyLink(entry) },
                        )
                    }
                    ExpandToggle(
                        total = entries.size,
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
                modifier = Modifier.fillMaxWidth().padding(top = SpacingSm, bottom = SpacingSm),
            )
        }
    }
}

/**
 * 长按跳转记录时复制什么：只复制真的链接。
 *
 * 之前是 `link.ifBlank { appLabel.ifBlank { packageName } }`，没有链接的记录长按会把应用名
 * 塞进剪贴板，提示还写着「已复制」——用户粘到别处才发现复制的东西不对。
 */
internal fun historyCopyText(link: String): String? = link.takeIf { it.isNotBlank() }

/** 折叠时每段各铺这么多条；要往下翻的多半是刚发生的事，没必要一次铺满 100 条。 */
private const val COLLAPSED_COUNT = 20

/** 一行最多铺三条说明（结果、规则名、链接）；再多就把列表行撑得太高。 */
private const val HISTORY_LINE_LIMIT = 3

/**
 * 跳转结果说明，只有「没完全成功」才占一行。
 *
 * 以前成功和失败在记录里长得一模一样，用户翻到一条点不动的记录，也没法判断是规则
 * 不匹配、目标应用不收这个链接，还是系统压根没让启动。成功的不加字，保持列表干净。
 */
@Composable
private fun jumpOutcomeText(entry: JumpHistoryEntry): String? {
    val label = when (entry.result) {
        JumpResult.OPEN_APP_ONLY -> stringResource(R.string.jump_result_open_app_only)
        JumpResult.FAILED -> stringResource(R.string.jump_result_failed)
        JumpResult.EXPIRED -> stringResource(R.string.jump_result_expired)
        else -> return null
    }
    val reason = when (entry.reason) {
        JumpResult.REASON_TARGET_REJECTS -> stringResource(R.string.jump_reason_target_rejects)
        JumpResult.REASON_LAUNCH_FAILED -> stringResource(R.string.jump_reason_launch_failed)
        else -> return label
    }
    return "$label · $reason"
}

/** 只在真的还有没显示的内容时才出现；展开后给一条「收起」，省得滑回顶部。 */
@Composable
internal fun ExpandToggle(total: Int, expanded: Boolean, onToggle: () -> Unit) {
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
    // 点击和长按都拿走这一行的文本：有码是码，没码是说明（命中规则名 / 失败原因都在里面）。
    // 两处都空时不挂点击位，免得点一下弹「已复制」而剪贴板没变化
    val tapCopy = eventTapCopy(event)
    val copyOrNothing: (() -> Unit)? = tapCopy?.let { text -> { onCopy(text) } }
    if (code != null) {
        HistoryRow(
            leading = dot,
            title = code,
            timeText = timeText,
            lines = listOfNotNull(
                event.detail.takeIf { it.isNotBlank() },
                event.ruleName?.let { stringResource(R.string.records_rule_hit, it) },
                // 只在这条记录确实知道卡槽时才显示：单卡机和问不到卡槽的入口都留空，
                // 与其写一个「卡 ?」，不如不写
                event.simSlot?.let { stringResource(R.string.records_sim_slot, it + 1) },
            ),
            onClick = copyOrNothing,
            onLongClick = copyOrNothing,
        )
    } else if (event.kind == EventKind.Sms || event.kind == EventKind.Notice) {
        // 短信行的标题位放来源（尾号），下面是正文摘要：和验证码行同一个逻辑——
        // 一眼看到「谁发的、说了什么」，类型已经由上面的分类把住了。
        // 通知行同样用应用名当标题；它多一个「原始标题」行（detail），正文摘要跟在后面
        HistoryRow(
            leading = dot,
            title = event.source?.takeIf { it.isNotBlank() } ?: eventKindLabel(event.kind),
            timeText = timeText,
            lines = listOfNotNull(
                event.detail.takeIf { it.isNotBlank() },
                // 短信的 detail 本身就是正文摘要，再摆一次 body 就是同一句话写两遍
                event.body?.takeIf { it.isNotBlank() && event.kind == EventKind.Notice },
            ),
            onClick = copyOrNothing,
            onLongClick = copyOrNothing,
        )
    } else {
        // 没有码的事件以前压根没挂点击：整行看着和上面那条一样，点下去却什么都不发生，
        // 而说明往往长到被省略号截断，想看完只能长按复制再粘到别处。
        HistoryRow(
            leading = dot,
            title = eventKindLabel(event.kind),
            timeText = timeText,
            lines = listOfNotNull(event.detail.takeIf { it.isNotBlank() }),
            onClick = copyOrNothing,
            onLongClick = copyOrNothing,
        )
    }
}

/**
 * 点一下这条事件能拿走什么。
 *
 * 有验证码就给码（用户点这一行的目的就是那个码），没有码就给那行说明——说明是唯一带信息的字段，
 * 长的时候会被省略号截断，点了能复制走才看得全。两处都空时返回 null：这时不留点击位，
 * 免得点一下弹「已复制」却什么都没进剪贴板。
 */
internal fun eventTapCopy(event: EventEntry): String? =
    event.code?.takeIf { it.isNotBlank() }
        ?: event.body?.takeIf { it.isNotBlank() }
        ?: event.detail.takeIf { it.isNotBlank() }

/**
 * 事件与跳转共用的一行：左边一个标记（圆点或应用图标），右边标题 + 时间，
 * 下面最多 [HISTORY_LINE_LIMIT] 行说明（每行只占一行，超出省略）。两种记录本来只有
 * 左边那个标记不一样，没必要各写一份。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HistoryRow(
    leading: @Composable () -> Unit,
    title: String,
    timeText: String,
    lines: List<String>,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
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
        Column(modifier = Modifier.padding(start = SpacingMd).weight(1f)) {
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
                    modifier = Modifier.padding(start = SpacingSm),
                )
            }
            lines.take(HISTORY_LINE_LIMIT).forEachIndexed { index, line ->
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
        trailing?.let { it() }
    }
}

/**
 * 把记录里那条链接交给浏览器。
 *
 * 不指定包名，交给系统默认浏览器：用户装的哪个都行，我们不该替他挑。
 * 不是 http(s) 的链接（有些 App 的私有 scheme）浏览器也打不开，这种情况说清楚，
 * 不要让按钮点下去像没反应。
 */
private fun openInBrowser(context: Context, link: String): Boolean {
    val uri = runCatching { Uri.parse(link) }.getOrNull() ?: return false
    val scheme = uri.scheme.orEmpty()
    if (!scheme.equals("http", true) && !scheme.equals("https", true)) {
        context.toast(R.string.history_browse_failed)
        return false
    }
    val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val launched = runCatching { context.startActivity(intent) }.isSuccess
    if (!launched) context.toast(R.string.history_browse_failed)
    return launched
}

/**
 * 记录页的分类筛选。
 *
 * 每一档自己带空态文案：以前「筛空了」只有一句「这段时间没有未识别的验证码」，
 * 换到短信这档就会说错话——用同一个空态文案比没有空态更容易误导。
 */
internal enum class RecordFilter(
    val labelRes: Int,
    val emptyTitleRes: Int,
    val emptyHintRes: Int,
) {
    All(R.string.events_filter_all, R.string.events_empty, R.string.events_empty_summary),
    Code(
        R.string.records_filter_code,
        R.string.records_filter_code_empty,
        R.string.records_filter_code_empty_hint,
    ),
    Sms(
        R.string.records_filter_sms,
        R.string.records_filter_sms_empty,
        R.string.records_filter_sms_empty_hint,
    ),
    Missed(
        R.string.events_filter_missed,
        R.string.events_filter_missed_empty,
        R.string.events_filter_missed_empty_hint,
    ),
    Block(
        R.string.records_filter_block,
        R.string.records_filter_block_empty,
        R.string.records_filter_block_empty_hint,
    ),
    Notice(
        R.string.records_filter_notice,
        R.string.records_filter_notice_empty,
        R.string.records_filter_notice_empty_hint,
    ),
    ;

    fun accepts(entry: EventEntry): Boolean = when (this) {
        All -> true
        Code -> entry.kind == EventKind.SmsCode && !entry.code.isNullOrBlank()
        Sms -> entry.kind == EventKind.Sms
        Missed -> entry.isCodeMiss()
        Block -> entry.kind == EventKind.Block
        Notice -> entry.kind == EventKind.Notice
    }
}

/**
 * 记录页顶部那张统计卡。
 *
 * 只数「今天」和「近 7 天」这几个数：记录本身只留 3～7 天，再拉长成月/年统计
 * 既没有数据支撑，也和「只留这几天」的说法对不上。
 */
@Composable
private fun StatsCard(stats: RecordStats) {
    Card {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CardInnerPadding, vertical = ListRowVerticalPadding),
        ) {
            StatRow(
                label = stringResource(R.string.records_stat_codes),
                value = stringResource(R.string.records_unit_count, stats.codesToday),
                hint = if (stats.codeMissesToday > 0) {
                    stringResource(R.string.records_stat_codes_missed, stats.codeMissesToday)
                } else {
                    null
                },
            )
            StatRow(
                label = stringResource(R.string.records_stat_sms_today),
                value = stringResource(R.string.records_unit_count, stats.smsToday),
            )
            StatRow(
                label = stringResource(R.string.records_stat_sms_week),
                value = stringResource(R.string.records_unit_count, stats.sms7d),
            )
            StatRow(
                label = stringResource(R.string.records_stat_notice_today),
                value = stringResource(R.string.records_unit_count, stats.noticeToday),
            )
        }
    }
}

@Composable
private fun StatRow(label: String, value: String, hint: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.weight(1f),
        )
        if (hint != null) {
            Text(
                text = hint,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(end = SpacingSm),
            )
        }
        Text(text = value, style = MiuixTheme.textStyles.body1)
    }
}
