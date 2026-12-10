package com.fleettrack.manager.core.network

import com.fleettrack.manager.BuildConfig
import com.fleettrack.manager.core.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.serializer
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class ApiException(val code: Int, override val message: String) : Exception(message)

class FleetApi(
    private val client: OkHttpClient,
    private val settings: SettingsStore,
    private val cookieJar: SessionCookieJar,
) {
    @PublishedApi
    internal val json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
        encodeDefaults = true
        explicitNulls = false
    }

    private fun normalize(url: String): String {
        val trimmed = url.trim().ifEmpty { BuildConfig.DEFAULT_SERVER }
        val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "http://$trimmed"
        }
        return withScheme.trimEnd('/')
    }

    suspend fun baseUrl(): String = normalize(settings.current().serverUrl)

    suspend fun webSocketUrl(): String = baseUrl()
        .replaceFirst("https://", "wss://")
        .replaceFirst("http://", "ws://") + "/api/socket"

    suspend fun cookieHeader(): String {
        val url = "${baseUrl()}/api/socket".toHttpUrl()
        return cookieJar.cookieHeader(url)
    }

    @PublishedApi
    internal suspend fun raw(
        method: String,
        path: String,
        params: List<Pair<String, String?>> = emptyList(),
        body: String? = null,
        form: Map<String, String>? = null,
    ): String = withContext(Dispatchers.IO) {
        val urlBuilder = "${baseUrl()}/${path.trimStart('/')}".toHttpUrl().newBuilder()
        params.forEach { (key, value) ->
            if (value != null) urlBuilder.addQueryParameter(key, value)
        }
        val requestBuilder = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", "FleetTrack-Android/${BuildConfig.VERSION_NAME}")
            .header("Accept", "application/json")

        val requestBody = when {
            form != null -> FormBody.Builder().apply { form.forEach { add(it.key, it.value) } }.build()
            body != null -> body.toRequestBody("application/json; charset=utf-8".toMediaType())
            method == "POST" || method == "PUT" -> "".toRequestBody(null)
            else -> null
        }
        when (method) {
            "GET" -> requestBuilder.get()
            "DELETE" -> requestBuilder.delete()
            "POST" -> requestBuilder.post(requestBody!!)
            "PUT" -> requestBuilder.put(requestBody!!)
            else -> error("Unsupported method $method")
        }
        client.newCall(requestBuilder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = text.ifBlank { response.message }
                throw ApiException(response.code, message)
            }
            text
        }
    }

    suspend inline fun <reified T> get(path: String, params: List<Pair<String, String?>> = emptyList()): T {
        val text = raw("GET", path, params)
        if (T::class == Unit::class) return Unit as T
        return json.decodeFromString(text)
    }

    suspend inline fun <reified T> post(
        path: String,
        body: Any? = null,
        params: List<Pair<String, String?>> = emptyList(),
    ): T {
        val text = raw("POST", path, params, encode(body))
        if (T::class == Unit::class) return Unit as T
        return json.decodeFromString(text)
    }

    suspend inline fun <reified T> put(
        path: String,
        body: Any? = null,
        params: List<Pair<String, String?>> = emptyList(),
    ): T {
        val text = raw("PUT", path, params, encode(body))
        if (T::class == Unit::class) return Unit as T
        return json.decodeFromString(text)
    }

    suspend fun delete(path: String) {
        raw("DELETE", path)
    }

    suspend inline fun <reified T> login(email: String, password: String): T {
        val text = raw("POST", "api/session", form = mapOf("email" to email, "password" to password))
        return json.decodeFromString(text)
    }

    suspend inline fun <reified T> postForm(path: String, form: Map<String, String>): T {
        val text = raw("POST", path, form = form)
        return json.decodeFromString(text)
    }

    suspend fun logout() {
        runCatching { raw("DELETE", "api/session") }
        cookieJar.clear()
    }

    fun clearSessionCookies() = cookieJar.clear()

    @PublishedApi
    internal fun encode(body: Any?): String? {
        if (body == null) return null
        return toJsonElement(body).toString()
    }

    @PublishedApi
    internal fun toJsonElement(value: Any?): JsonElement = when (value) {
        null -> JsonNull
        is JsonElement -> value
        is String -> JsonPrimitive(value)
        is Number -> JsonPrimitive(value)
        is Boolean -> JsonPrimitive(value)
        is Map<*, *> -> JsonObject(
            value.entries.associate { (key, item) -> key.toString() to toJsonElement(item) },
        )
        is Iterable<*> -> JsonArray(value.map { toJsonElement(it) })
        is Array<*> -> JsonArray(value.map { toJsonElement(it) })
        else -> json.encodeToJsonElement(serializer(value.javaClass), value)
    }
}