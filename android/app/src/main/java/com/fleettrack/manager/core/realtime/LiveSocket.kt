package com.fleettrack.manager.core.realtime

import com.fleettrack.manager.core.model.Device
import com.fleettrack.manager.core.model.GpsEvent
import com.fleettrack.manager.core.model.Position
import com.fleettrack.manager.core.network.FleetApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonArray
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

data class LiveUpdate(
    val devices: List<Device>? = null,
    val positions: List<Position>? = null,
    val events: List<GpsEvent>? = null,
)

class LiveSocket(private val client: OkHttpClient, private val api: FleetApi) {
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected
    private var job: Job? = null

    fun start(scope: CoroutineScope, onUpdate: suspend (LiveUpdate) -> Unit) {
        job?.cancel()
        job = scope.launch {
            while (isActive) {
                runCatching { runSocket(scope, onUpdate) }
                _connected.value = false
                if (isActive) delay(5000)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        _connected.value = false
    }

    private suspend fun runSocket(
        scope: CoroutineScope,
        onUpdate: suspend (LiveUpdate) -> Unit,
    ) {
        val url = api.webSocketUrl()
        val cookie = api.cookieHeader()
        suspendCancellableCoroutine { continuation ->
        val request = Request.Builder()
            .url(url)
            .header("Cookie", cookie)
            .build()
        val socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _connected.value = true
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val update = decode(text)
                scope.launch { onUpdate(update) }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                _connected.value = false
                if (continuation.isActive) continuation.resume(Unit)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _connected.value = false
                if (continuation.isActive) continuation.resume(Unit)
            }
        })
        continuation.invokeOnCancellation {
            _connected.value = false
            socket.close(1000, "closed")
        }
        }
    }

    private fun decode(text: String): LiveUpdate {
        val root = api.json.parseToJsonElement(text).jsonObject
        val devices = root["devices"]?.jsonArray?.map { api.json.decodeFromJsonElement(Device.serializer(), it) }
        val positions = root["positions"]?.jsonArray?.map { api.json.decodeFromJsonElement(Position.serializer(), it) }
        val events = root["events"]?.jsonArray?.map { api.json.decodeFromJsonElement(GpsEvent.serializer(), it) }
        return LiveUpdate(devices, positions, events)
    }
}