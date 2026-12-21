package io.github.hypercopy.ui.pages.history

import io.github.hypercopy.data.history.JumpResult

/**
 * 记录行要不要给「重试」。
 *
 * 只对「链接没问题、只是没启动起来」那种失败有意义（授权/启动那一步返回失败）。
 * 目标应用压根不接这类链接（[JumpResult.REASON_TARGET_REJECTS]）时再点一次还是同样结果，
 * 给个按钮只是骗人多点一下；没有链接的记录也没有可重试的东西。
 *
 * 另外 `expired`（岛/通知到点自己收了，用户没来得及点）也给一个：那不是失败，
 * 只是当时没手，从记录页点一次等于把那条链接重新推一遍。
 *
 * 之所以值得给这个入口：当初失败多半是后台不让起 Activity，而记录页是前台页面，
 * 从这里重试不受那条限制，同一个链接常常一次就成。
 */
fun shouldOfferRetry(result: String, reason: String, link: String): Boolean {
    if (link.isBlank()) return false
    if (result == JumpResult.EXPIRED) return true
    return result == JumpResult.FAILED && reason == JumpResult.REASON_LAUNCH_FAILED
}

/** 记录行尾部给哪个按钮：重试、换浏览器打开，还是什么都不给。 */
enum class HistoryRowAction { RETRY, BROWSE, NONE }

/**
 * 失败的那一条还能怎么救。
 *
 * 重试优先：链接本身没问题、只是没启动起来，同一个入口再来一次最贴近原意。
 * 重试给不了的时候（目标应用压根不认这类链接、或者只把 App 拉起来没进页面），
 * 唯一还能做的是**换一条路把内容打开**——交给浏览器。以前这两种情况下记录行什么都没有，
 * 用户只能自己回剪贴板再复制一遍，然后得到同样的结果。
 */
fun historyRowAction(result: String, reason: String, link: String): HistoryRowAction {
    if (shouldOfferRetry(result, reason, link)) return HistoryRowAction.RETRY
    if (link.isBlank()) return HistoryRowAction.NONE
    // 成功的那条不需要救援；老记录结果为空串，也按成功处理，别给一个多余按钮
    if (result == JumpResult.OK || result.isBlank()) return HistoryRowAction.NONE
    return HistoryRowAction.BROWSE
}
