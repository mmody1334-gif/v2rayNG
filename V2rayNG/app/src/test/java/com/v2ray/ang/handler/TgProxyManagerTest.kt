package com.v2ray.ang.handler

import com.v2ray.ang.dto.TgProxyEntry
import com.v2ray.ang.handler.TgProxyManager.PhoneResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TgProxyManagerTest {

    private val proxy = TgProxyEntry(
        server = "Proxy.Example.com",
        port = 443,
        secret = "ee5f7ce28a2c4816c6c923dfd4d5630e01746f726f62"
    )

    @Test
    fun telegramLink_isBuiltLocallyAndEncoded() {
        assertEquals(
            "tg://proxy?server=Proxy.Example.com&port=443&secret=ee5f7ce28a2c4816c6c923dfd4d5630e01746f726f62",
            TgProxyManager.telegramLink(proxy)
        )
        assertEquals(
            "https://t.me/proxy?server=Proxy.Example.com&port=443&secret=ee5f7ce28a2c4816c6c923dfd4d5630e01746f726f62",
            TgProxyManager.webLink(proxy)
        )
        val b64 = proxy.copy(secret = "7gAAAAAAAAAAAAAAAAAAAABnb29nbGUuY29t+/=")
        assertTrue(TgProxyManager.telegramLink(b64).endsWith("secret=7gAAAAAAAAAAAAAAAAAAAABnb29nbGUuY29t%2B%2F%3D"))
    }

    @Test
    fun isValid_rejectsUnsafeOrBrokenEntries() {
        assertTrue(TgProxyManager.isValid(proxy))
        assertFalse(TgProxyManager.isValid(proxy.copy(port = 0)))
        assertFalse(TgProxyManager.isValid(proxy.copy(port = 70000)))
        assertFalse(TgProxyManager.isValid(proxy.copy(server = "")))
        assertFalse(TgProxyManager.isValid(proxy.copy(server = "evil.com&secret=x")))
        assertFalse(TgProxyManager.isValid(proxy.copy(secret = "short")))
        assertFalse(TgProxyManager.isValid(proxy.copy(secret = "dd00&port=1")))
    }

    @Test
    fun idOf_isCaseInsensitiveServerAndPort() {
        assertEquals("proxy.example.com:443", TgProxyManager.idOf(proxy))
    }

    @Test
    fun median_handlesFailuresOddAndEven() {
        assertNull(TgProxyManager.median(listOf(null, null)))
        assertNull(TgProxyManager.median(emptyList()))
        assertEquals(50, TgProxyManager.median(listOf(90, null, 50, 10)))
        assertEquals(30, TgProxyManager.median(listOf(10, 50)))
    }

    @Test
    fun rank_ordersMeasuredThenUnmeasuredThenFailed() {
        val ids = listOf("a", "b", "c", "d", "e")
        val phone = mapOf(
            "a" to PhoneResult(ms = null, ok = 0),
            "b" to PhoneResult(ms = 200, ok = 3),
            "c" to PhoneResult(ms = 100, ok = 2),
            "e" to PhoneResult(ms = 150, ok = 3),
        )
        // every-round answers first (by ping), partial answers next, unmeasured, then failed
        assertEquals(listOf("e", "b", "c", "d", "a"), TgProxyManager.rank(ids, phone))
    }

    @Test
    fun rank_keepsCollectorOrderBeforeAnyPhoneResult() {
        val ids = listOf("x", "y", "z")
        assertEquals(ids, TgProxyManager.rank(ids, emptyMap()))
        assertEquals(emptyList<String>(), TgProxyManager.rank(emptyList(), emptyMap()))
    }
}
