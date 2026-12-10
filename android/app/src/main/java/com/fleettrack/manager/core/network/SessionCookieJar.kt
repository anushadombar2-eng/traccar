package com.fleettrack.manager.core.network

import android.content.Context
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Persists Traccar's session cookie so the user stays signed in between launches. */
class SessionCookieJar(context: Context) : CookieJar {
    private val prefs = context.getSharedPreferences("traccar_cookies", Context.MODE_PRIVATE)
    private val cache = mutableMapOf<String, MutableList<Cookie>>()

    init {
        prefs.getStringSet("cookies", emptySet())?.forEach { entry ->
            val separator = entry.indexOf('\n')
            if (separator > 0) {
                val host = entry.substring(0, separator)
                val cookie = entry.substring(separator + 1)
                val url = "https://$host/".toHttpUrlOrNull()
                if (url != null) {
                    Cookie.parse(url, cookie)?.let { parsed ->
                        cache.getOrPut(host) { mutableListOf() }.add(parsed)
                    }
                }
            }
        }
    }

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val host = url.host
        val current = cache.getOrPut(host) { mutableListOf() }
        cookies.forEach { incoming ->
            current.removeAll { it.name == incoming.name && it.path == incoming.path }
            if (incoming.expiresAt > System.currentTimeMillis()) {
                current.add(incoming)
            }
        }
        persist()
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        return cache[url.host].orEmpty().filter { it.expiresAt > now && it.matches(url) }
    }

    @Synchronized
    fun cookieHeader(url: HttpUrl): String =
        loadForRequest(url).joinToString("; ") { "${it.name}=${it.value}" }

    @Synchronized
    fun clear() {
        cache.clear()
        prefs.edit().remove("cookies").apply()
    }

    private fun persist() {
        val entries = cache.flatMap { (host, cookies) ->
            cookies.map { "$host\n${it}" }
        }.toSet()
        prefs.edit().putStringSet("cookies", entries).apply()
    }
}