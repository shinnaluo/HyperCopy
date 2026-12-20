package io.github.hypercopy.ui.pages.rules

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 排序拖拽的账本：谁在被拖、手指走了多远、已经让出去多高。
 *
 * 这三样原来是页面里的三个 `remember`，复位要在「拖拽开始 / 拖拽结束 / 退出排序态」三处各抄一遍；
 * 新增一个字段就得记着补三处，v1.266 加 `dragMovedPx` 时正是这么漏改过一次。
 * 现在只剩一个 [reset]，[begin] 复用它。
 *
 * 换位和取行高仍交给调用方：列表顺序归页面管（它才知道当前用哪一批规则、改完怎么写回），
 * 这里只管累计与阈值，于是这段几何能脱离 Compose 单测。
 */
internal class RuleDragState {

    var draggingRuleId by mutableStateOf<String?>(null)
        private set

    /** 手指累计走过的距离，含往回拖的负值。 */
    var totalOffsetY by mutableStateOf(0f)
        private set

    /** 已经让出去的那些卡片的累计高度（含间距）。邻居高度不齐，只能累计像素，不能「步数 × 单一步长」。 */
    var movedPx by mutableStateOf(0f)
        private set

    fun begin(ruleId: String) {
        reset()
        draggingRuleId = ruleId
    }

    fun reset() {
        draggingRuleId = null
        totalOffsetY = 0f
        movedPx = 0f
    }

    /**
     * 吃掉一段手指位移，跨过邻居就换位。
     *
     * 阈值取「要让位的那张」的高度，不是被拖这张：卡片高度不齐（有命中次数的那条多一行），
     * 按自己的高度算时，越过一张更高的邻居会先被手指顶开一段再突然归位。
     *
     * [neighborOf] 返回该方向上紧邻的规则 id（到头了给 null），[stepPx] 给那张卡的行距，
     * [move] 真的把顺序挪一格、挪不动返回 false。
     */
    fun drag(
        ruleId: String,
        deltaY: Float,
        neighborOf: (String, Int) -> String?,
        stepPx: (String) -> Float,
        move: (String, Int) -> Boolean,
    ) {
        totalOffsetY += deltaY
        while (true) {
            val remaining = totalOffsetY - movedPx
            val direction = if (remaining >= 0f) 1 else -1
            val other = neighborOf(ruleId, direction) ?: break
            val step = stepPx(other)
            // 步长为 0 时「够了就换位」会一直成立、movedPx 又不动，等于原地死循环
            if (step <= 0f) break
            if ((if (direction > 0) remaining else -remaining) < step) break
            if (!move(ruleId, direction)) break
            movedPx += step * direction
        }
    }
}

/**
 * 这张卡此刻该往哪偏：手指位移 − 已经让出去的那些卡片占的高度，卡片才贴在手指下面。
 *
 * 公式只有这一份：列表渲染（[ruleCardItems] 逐张算 `dragOffsetY`）和单测都走这里。
 * 以前 `RuleDragState` 上还有个一模一样的 `offsetFor`，只有单测在调，页面另抄了一遍减法。
 */
internal fun dragOffsetY(
    draggingRuleId: String?,
    ruleId: String,
    totalOffsetY: Float,
    movedPx: Float,
): Float = if (draggingRuleId == ruleId) totalOffsetY - movedPx else 0f
