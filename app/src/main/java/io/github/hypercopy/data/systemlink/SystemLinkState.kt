package io.github.hypercopy.data.systemlink

import io.github.hypercopy.R

/**
 * 域名状态 → 界面文案。
 *
 * `pm get-app-links` 给出的 state 是系统原样的小写英文（verified / selected / disabled / none），
 * 以前详情页直接把它当正文显示，中文界面上就冒出「verified」这种单词；
 * 认不出来的状态（旧机型 dump 里的数字码等）返回 null，由调用方原样显示，不做瞎猜。
 */
internal fun systemLinkStateLabelRes(state: String): Int? = when (state.trim().lowercase()) {
    "verified" -> R.string.system_link_state_verified
    "selected", "enabled" -> R.string.system_link_state_selected
    "disabled" -> R.string.system_link_state_disabled
    "none", "unverified" -> R.string.system_link_state_none
    else -> null
}
