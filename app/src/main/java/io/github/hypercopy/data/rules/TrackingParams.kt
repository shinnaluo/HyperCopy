package io.github.hypercopy.data.rules

/**
 * 只摘掉公认的跟踪参数。
 *
 * 这里刻意只放营销/分享来源这类「删了也不影响打开」的键：一旦把 pwd、shareKey 这种
 * 业务参数也裁掉，链接就真的打不开了，所以宁可少洗几条。
 */
private val TRACKING_PARAMS = setOf(
    "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content", "utm_id",
    "spm", "spm_id_from", "scm", "from_spmid", "vd_source", "share_source", "share_medium",
    "share_plat", "share_session_id", "share_tag", "share_token", "share_from", "share_times",
    "sharer_shareinfo", "sharer_shareinfo_first", "wxshare", "tt_from", "fbclid", "gclid",
    "yclid", "msclkid", "igshid", "ref_src", "ref_url",
    // 各家自己的分享/投放标记，删掉都不影响打开
    "si", "igsh", "mkt_tok", "_hsenc", "_hsmi", "trk", "trkcampaign", "cm_mmc",
    "oly_enc_id", "oly_anon_id", "vero_id", "at_medium", "at_campaign", "sc_cid",
    "cmpid", "ncid", "sr_share", "spm_id", "spmid",
)

/**
 * 带签名的链接一整个都不碰。
 *
 * 签名是对「参数集合」整体算出来的：删掉一个 utm 也会让签名对不上，服务器直接判链接被改过。
 * 这类链接洗了比不洗更糟，所以只要看见签名体系的键名就原样返回。
 *
 * 只看键名不看值：值长什么样各家都不一样，猜不出来。
 */
private val SIGNATURE_PARAMS = setOf(
    "sign", "signature", "x-signature", "x-amz-signature", "x-amz-credential",
    "auth_key", "authorization", "wssecret", "wstime", "expires", "expire", "nonce",
)

/**
 * 去掉 URL 里的跟踪参数；没有可去掉的就原样返回。
 *
 * 纯字符串处理，不走 android.net.Uri：一是省掉一次解析，二是这段逻辑能直接单测。
 *
 * 与 [orderRulesByUsage] 一样单独成文件：它也在复制主链路上，
 * 和诊断用的静态 `Regex` 分开放，才不会因为诊断那边的问题连带失效。
 */
fun stripTrackingParams(url: String): String {
    val queryStart = url.indexOf('?')
    if (queryStart < 0 || queryStart == url.lastIndex) return url
    val hashStart = url.indexOf('#').let { if (it > queryStart) it else -1 }
    val queryEnd = if (hashStart > 0) hashStart else url.length
    if (queryEnd <= queryStart + 1) return url

    val query = url.substring(queryStart + 1, queryEnd)
    val parts = query.split('&').filter { it.isNotEmpty() }
    // 签名类链接整条不动：删任何一个参数都会让签名失效，洗了等于把链接洗坏
    if (parts.any { it.substringBefore('=').lowercase() in SIGNATURE_PARAMS }) return url
    val kept = parts.filter { it.substringBefore('=').lowercase() !in TRACKING_PARAMS }
    if (kept.size == parts.size) return url

    val head = url.substring(0, queryStart)
    val tail = if (hashStart > 0) url.substring(hashStart) else ""
    return if (kept.isEmpty()) head + tail else head + "?" + kept.joinToString("&") + tail
}