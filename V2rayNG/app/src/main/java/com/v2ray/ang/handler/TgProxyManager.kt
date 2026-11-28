package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.TgProxyData
import com.v2ray.ang.dto.TgProxyEntry
import com.v2ray.ang.dto.UrlContentRequest
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.JsonUtil
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URLEncoder

/**
 * Reads the Telegram (MTProto) proxy list that v2-collector ranks by stability and ping,
 * measures each proxy from this phone, and builds the links that open them in Telegram.
 * Separate from [CollectorManager] because these proxies are never stored as subscriptions:
 * they are handed straight to the Telegram app.
 */
object TgProxyManager {

    private const val FILE = "tgproxy.json"
    private const val CONNECT_TIMEOUT_MS = 3000
    const val PHONE_ROUNDS = 3

    private val SERVER_RE = Regex("^[A-Za-z0-9.\\-:]{1,253}$")
    private val SECRET_RE = Regex("^[A-Za-z0-9_\\-+/=]{16,512}$")

    /** Blocking network call; run off the main thread. */
    fun fetchData(): TgProxyData? {
        val text = HttpUtil.getUrlContent(
            UrlContentRequest(
                url = CollectorManager.fileUrl(FILE) + "?t=" + System.currentTimeMillis(),
                timeout = 20000
            )
        ) ?: return null
        return JsonUtil.fromJsonSafe(text, TgProxyData::class.java)
    }

    /** Drops entries whose fields could not form a safe tg:// link. */
    fun isValid(p: TgProxyEntry): Boolean =
        p.port in 1..65535 && SERVER_RE.matches(p.server) && SECRET_RE.matches(p.secret)

    /** Stable identity of a proxy across reloads. */
    fun idOf(p: TgProxyEntry): String = "${p.server.lowercase()}:${p.port}"

    /** Link the Telegram app handles directly; built locally, never taken from the remote file. */
    fun telegramLink(p: TgProxyEntry): String = "tg://proxy?" + query(p)

    /** Web fallback used when no app handles tg:// (Telegram not installed). */
    fun webLink(p: TgProxyEntry): String = "https://t.me/proxy?" + query(p)

    private fun query(p: TgProxyEntry): String =
        "server=" + enc(p.server) + "&port=" + p.port + "&secret=" + enc(p.secret)

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** One TCP connect from this phone in ms, or null on failure. Blocking; run on IO. */
    fun connectMs(server: String, port: Int): Int? = try {
        Socket().use { s ->
            val t0 = System.nanoTime()
            s.connect(InetSocketAddress(server, port), CONNECT_TIMEOUT_MS)
            ((System.nanoTime() - t0) / 1_000_000).toInt()
        }
    } catch (_: Exception) {
        null
    }

    /** Median of the successful samples, or null when every sample failed. */
    fun median(samples: List<Int?>): Int? {
        val ok = samples.filterNotNull().sorted()
        if (ok.isEmpty()) return null
        val m = ok.size / 2
        return if (ok.size % 2 == 1) ok[m] else (ok[m - 1] + ok[m]) / 2
    }

    /**
     * Ranking used on the phone: proxies that answered every phone round first, then by
     * phone median ping; proxies not measured yet keep the collector's order after them,
     * and proxies that failed from this phone go last.
     */
    fun rank(ids: List<String>, phone: Map<String, PhoneResult>): List<String> {
        val order = ids.withIndex().associate { it.value to it.index }
        return ids.sortedWith(compareBy<String>(
            { id ->
                val r = phone[id]
                when {
                    r == null -> 1
                    r.ms == null -> 2
                    else -> 0
                }
            },
            { id -> phone[id]?.let { PHONE_ROUNDS - it.ok } ?: 0 },
            { id -> phone[id]?.ms ?: Int.MAX_VALUE },
            { id -> order[id] ?: Int.MAX_VALUE }
        ))
    }

    data class PhoneResult(val ms: Int?, val ok: Int)
}
