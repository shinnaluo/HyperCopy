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
