package io.github.hypercopy.island

/**
 * 上岛之前先洗一遍文字。
 *
 * 岛上的标题和正文会原样进 `miui.focus.param` 这段 JSON，系统只按字面排版：换行会把一行
 * 撑成两行、`\u202E`（RLO）这类方向覆盖符能让整段反着显示、零宽字符会让「看起来一样」
 * 的两段文本占不同宽度。规则名、跳转标题都是用户自己编辑的，随手粘贴一段带格式的文本
 * 就会踩到。
 *
 * 清洗口径（与谁都不做多余的智能）：
 * - 空白（含换行、制表、全角空格）折成一个半角空格，首尾不留；
 * - 控制字符、孤立代理项、方向控制符、零宽空格/BOM 一律剔除；
 * - 按**码点**截断，emoji 这类四字节字符不会被切成半个。
 */
internal object IslandText {
    /** 岛上的标题类文字：应用名、规则名、「跳转」。 */
    const val TITLE_MAX = 20

    /** 岛上的正文：一句话能说清的长度，再长也显示不下。 */
    const val CONTENT_MAX = 90

    /** 兜底压缩时用的更短正文。 */
    private const val TIGHT_CONTENT_MAX = 12

    fun clean(text: CharSequence?, maxCodePoints: Int): String {
        if (text.isNullOrEmpty() || maxCodePoints < 1) return ""
        val out = StringBuilder()
        var produced = 0
        var index = 0
        var pendingSpace = false
        while (index < text.length && produced < maxCodePoints) {
            val codePoint = Character.codePointAt(text, index)
            index += Character.charCount(codePoint)
            if (isSpace(codePoint)) {
                // 开头不留空格；中间的空格等下一个可见字符来了再补，免得连成一串
                if (produced > 0) pendingSpace = true
                continue
            }
            if (!isPrintable(codePoint)) continue
            if (pendingSpace) {
                // 空格也算一个码点，凑满就别再加
                if (produced + 1 >= maxCodePoints) break
                out.append(' ')
                produced++
                pendingSpace = false
            }
            out.appendCodePoint(codePoint)
            produced++
        }
        return out.toString()
    }

    /** 兜底：正文压到更短，给 JSON 超限时用。 */
    fun tight(text: CharSequence?): String = clean(text, TIGHT_CONTENT_MAX)

    fun title(text: CharSequence?): String = clean(text, TITLE_MAX)

    fun content(text: CharSequence?): String = clean(text, CONTENT_MAX)

    private fun isSpace(codePoint: Int): Boolean =
        codePoint == ' '.code || Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)

    private fun isPrintable(codePoint: Int): Boolean = when {
        Character.isISOControl(codePoint) -> false
        // 孤立代理项（半个 emoji）：JSON 里能过，画到屏幕上就是方块
        codePoint in 0xD800..0xDFFF -> false
        // LRE / RLE / PDF / LRO / RLO
        codePoint in 0x202A..0x202E -> false
        // LRI / RLI / FSI / PDI
        codePoint in 0x2066..0x2069 -> false
        // LRM / RLM
        codePoint == 0x200E || codePoint == 0x200F -> false
        // 零宽空格、BOM；ZWJ(0x200D) 要留着，emoji 组合靠它
        codePoint == 0x200B || codePoint == 0xFEFF -> false
        else -> true
    }
}
