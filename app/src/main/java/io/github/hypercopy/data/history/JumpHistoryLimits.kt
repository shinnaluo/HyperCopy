package io.github.hypercopy.data.history

/**
 * 跳转历史里链接存多长。
 *
 * 以前是 180 字。历史页点一条记录会把 `link` 复制到剪贴板，被截断的地址点开就是一条打不开的链接——
 * 淘宝、京东那种分享链接带上 `ut_sk`、`spm` 一长串跟踪参数，180 字经常正好切在半截参数上。
 * 上限放到 2048：够放下常见的分享链接，100 条记录最坏也就 200 KB。
 */
internal const val JUMP_LINK_MAX_LENGTH = 2048

/** 只裁超长链接，正常长度的原样返回（不做任何改写，复制出去的就是当初跳的那个地址）。 */
internal fun clipJumpLink(link: String): String =
    if (link.length <= JUMP_LINK_MAX_LENGTH) link else link.take(JUMP_LINK_MAX_LENGTH)
