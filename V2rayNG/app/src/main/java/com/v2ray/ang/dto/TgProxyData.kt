package com.v2ray.ang.dto

/** tgproxy.json published by the v2-collector GitHub project (subs branch). */
data class TgProxyData(
    val updated: String? = null,
    val proxies: List<TgProxyEntry>? = null,
)

/**
 * One MTProto proxy ranked by the collector. [ok] of [rounds] is how many of the collector's
 * spaced test rounds it answered; [ms] is the collector's median connect time.
 */
data class TgProxyEntry(
    val server: String = "",
    val port: Int = 0,
    val secret: String = "",
    val cc: String = "",
    val flag: String = "",
    val ms: Int = 0,
    val jitter: Int = 0,
    val ok: Int = 0,
    val rounds: Int = 0,
    val type: String = "",
)
