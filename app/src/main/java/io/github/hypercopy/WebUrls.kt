package io.github.hypercopy

/**
 * 网页地址判定只有这一份，放在根包是因为剪贴板侧和界面侧都要用。
 *
 * 之前 `HeadlessWebViewResolver` 里复制了一份私有实现，规则浏览页又引用了界面侧的另一个版本，
 * 两处一旦对「什么算网页」的理解不同，重定向链就会在一处放行、在另一处被拦下来。
 */
fun isWebUrl(url: String): Boolean =
    url.startsWith("http://", true) || url.startsWith("https://", true)