package io.github.hypercopy.ui.framework

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 界面上的时间显示只在这里格式化。
 *
 * 之前记录弹窗和跳转历史各自 `remember` 一个 `SimpleDateFormat("MM-dd HH:mm")`，首页又是
 * 另一套 `HH:mm`；三处格式各不相同，同一时刻在三个页面看会有三种写法。这里按用途收成三个，
 * 新代码直接调，不再在页面里 new 格式化器。
 */
object AppTimeText {
    /** 列表里的绝对时间：09-21 14:32 */
    fun stamp(millis: Long): String = format("MM-dd HH:mm", millis)

    /** 首页这种「今天发生的」场景只要时分：14:32 */
    fun clock(millis: Long): String = format("HH:mm", millis)

    /** 跨年份也要看清的场合（备份文件是什么时候导的）：2026-12-11 14:32 */
    fun dateTime(millis: Long): String = format("yyyy-MM-dd HH:mm", millis)

    /** 要秒的场合（剪贴板链路探针：两次复制差几秒是判断依据）：09-21 14:32:07 */
    fun stampSeconds(millis: Long): String = format("MM-dd HH:mm:ss", millis)

    /**
     * 每个线程一份「pattern@语言 → 格式化器」，取不到才新建。
     *
     * `SimpleDateFormat` 不能跨线程共用（format 会动它内部的 Calendar），但也不该每次调用都新建：
     * 构造它要解析一遍 pattern、再按当前语言建一份符号表，比真正格式化这一下贵得多。
     * 记录页最多 100 行，滚动时每绑一行就要格式化一次时间，这份构造纯属重复。
     */
    private val formatters = ThreadLocal.withInitial { mutableMapOf<String, SimpleDateFormat>() }

    private fun format(pattern: String, millis: Long): String {
        // 语言换了要换新的格式化器：不然系统语言改了，界面还按旧语言的符号表显示
        val locale = Locale.getDefault()
        val formatter = formatters.get().getOrPut("$pattern@${locale.toLanguageTag()}") {
            SimpleDateFormat(pattern, locale)
        }
        return formatter.format(Date(millis))
    }
}