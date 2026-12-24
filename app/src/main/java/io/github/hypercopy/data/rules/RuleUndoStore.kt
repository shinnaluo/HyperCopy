package io.github.hypercopy.data.rules

import io.github.hypercopy.data.AtomicWrite
import java.io.File

/**
 * 「撤回上一次修改」用的单层撤销点。
 *
 * 为什么只留一层：规则改动是高频小动作（改个开关、拖个顺序），做成无限撤销栈等于要维护
 * 一整套操作日志，出问题时还分不清「撤到哪一步」。只留最近一次，既够用来救手滑，
 * 又能把复杂度压在「一个文件 + 一个时间戳」里。
 *
 * 快照在**写盘之前**保存整库，所以撤回是「回到上一步之前的样子」，而不是「反过来再做一遍」：
 * 删除、批量改目标、拖顺序这些操作都能撤，不需要每种操作单独写一份反向逻辑。
 *
 * 每次新改动都会覆盖上一份 —— 撤不回去第二次，也是刻意的：用户看到列表已经变了，
 * 再点一次「撤回」却回到更早的状态，比没有撤销更让人困惑。
 *
 * 文件格式刻意保持「两行头 + 一段规则正文」，头里不塞 JSON：
 * 1. 写入时不需要为了一个时间戳去构造 JSON 对象；
 * 2. 单测里 `org.json` 是桩（`unitTests.isReturnDefaultValues`），
 *    这类纯数据逻辑想被测试，就得把「规则怎么序列化」抽成参数（见 [encode] / [decode]）。
 */
class RuleUndoStore(
    private val file: File,
    private val clock: () -> Long = System::currentTimeMillis,
    private val encode: (List<RuleConfig>) -> String = ::rulesToJson,
    private val decode: (String) -> List<RuleConfig> = ::rulesFromJson,
) {

    data class Snapshot(
        /** 给界面看的说明，例如「删除 3 条规则」。 */
        val label: String,
        /** 记录时间，用于界面上写「刚刚 / 12:03」。 */
        val at: Long,
        val rules: List<RuleConfig>,
    )

    /** 记一个撤销点。[rules] 是**改动前**的整库。 */
    fun record(rules: List<RuleConfig>, label: String) {
        val text = buildString {
            append(clock()).append('\n')
            // 说明文字占一行，换行会把头部冲乱，落盘前压成空格
            append(label.replace('\n', ' ')).append('\n')
            append(encode(rules))
        }
        AtomicWrite.write(file, text)
    }

    /** 有没有可撤回的内容；有就返回它（不删除）。 */
    fun peek(): Snapshot? {
        if (!file.exists()) return null
        return AtomicWrite.read(file) { text -> runCatching { parse(text) }.getOrNull() }
    }

    /**
     * 取走撤销点：读出快照并删除文件，调用方据此写回规则库。
     *
     * 先删再写是有意的：即便写回过程崩了，也不会出现「撤回了但撤销点还在」，
     * 免得用户反复点、反复回到同一个状态。
     */
    fun take(): Snapshot? {
        val snapshot = peek() ?: return null
        AtomicWrite.delete(file)
        return snapshot
    }

    private fun parse(text: String): Snapshot? {
        val firstBreak = text.indexOf('\n')
        if (firstBreak <= 0) return null
        val secondBreak = text.indexOf('\n', firstBreak + 1)
        if (secondBreak < 0) return null
        val at = text.substring(0, firstBreak).trim().toLongOrNull() ?: 0L
        val label = text.substring(firstBreak + 1, secondBreak)
        val rules = runCatching { decode(text.substring(secondBreak + 1)) }.getOrDefault(emptyList())
        // 一份空快照没有撤回价值：撤回去等于把规则库清空，那是最不该被误触的结果
        if (rules.isEmpty()) return null
        return Snapshot(label = label, at = at, rules = rules)
    }

    companion object {
        const val FILE_NAME = "rules_undo.json"
    }
}
