package io.github.hypercopy.data.update

/**
 * 版本号比较只用这一份实现。
 *
 * 两个地方问的是同一件事「这是哪个版本」：
 * - [UpdateRepository.checkLatestRelease] 判「有没有新版本」；
 * - 更新提示弹窗前判「这一版是不是用户点过『跳过此版本』的那一版」。
 *
 * 以前前者按数字段比、后者直接比字符串，tag 少个 `v` 或者补成 `v1.252.0`，同一版就会被当成
 * 新版又弹一次。这里统一成数字段比较，两边都调它。
 */
internal fun compareVersionStrings(left: String, right: String): Int {
    val leftParts = versionParts(left)
    val rightParts = versionParts(right)
    val max = maxOf(leftParts.size, rightParts.size)
    for (index in 0 until max) {
        val l = leftParts.getOrElse(index) { 0 }
        val r = rightParts.getOrElse(index) { 0 }
        if (l != r) return l.compareTo(r)
    }
    return 0
}

/** 两个版本号是不是同一版："v1.252"、"1.252"、"v1.252.0" 都算同一版；空串不等于任何版本。 */
internal fun isSameVersion(left: String, right: String): Boolean {
    if (left.isBlank() || right.isBlank()) return false
    return compareVersionStrings(left, right) == 0
}

private fun versionParts(version: String): List<Int> {
    return version
        .trim()
        .removePrefix("v")
        .removePrefix("V")
        .split('.', '-', '_')
        .mapNotNull { it.takeWhile(Char::isDigit).toIntOrNull() }
}
