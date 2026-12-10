package com.fleettrack.manager.core.data

import com.fleettrack.manager.core.model.Device
import com.fleettrack.manager.core.model.Driver
import com.fleettrack.manager.core.model.Geofence
import com.fleettrack.manager.core.model.GpsEvent
import com.fleettrack.manager.core.model.Group
import com.fleettrack.manager.core.model.Maintenance
import com.fleettrack.manager.core.model.NotificationRule
import com.fleettrack.manager.core.model.Position
import com.fleettrack.manager.core.model.ServerInfo
import com.fleettrack.manager.core.model.User
import com.fleettrack.manager.core.network.FleetApi
import com.fleettrack.manager.core.realtime.LiveSocket
import com.fleettrack.manager.core.realtime.LiveUpdate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class FleetRepository(
    val api: FleetApi,
    private val liveSocket: LiveSocket,
    private val onNewEvents: (List<GpsEvent>) -> Unit = {},
) {
    private val _user = MutableStateFlow<User?>(null)
    val user: StateFlow<User?> = _user

    private val _server = MutableStateFlow<ServerInfo?>(null)
    val server: StateFlow<ServerInfo?> = _server

    private val _devices = MutableStateFlow<Map<Long, Device>>(emptyMap())
    val devices: StateFlow<Map<Long, Device>> = _devices

    private val _positions = MutableStateFlow<Map<Long, Position>>(emptyMap())
    val positions: StateFlow<Map<Long, Position>> = _positions

    private val _events = MutableStateFlow<List<GpsEvent>>(emptyList())
    val events: StateFlow<List<GpsEvent>> = _events

    private val _groups = MutableStateFlow<Map<Long, Group>>(emptyMap())
    val groups: StateFlow<Map<Long, Group>> = _groups

    private val _geofences = MutableStateFlow<List<Geofence>>(emptyList())
    val geofences: StateFlow<List<Geofence>> = _geofences

    private val _drivers = MutableStateFlow<Map<String, Driver>>(emptyMap())
    val drivers: StateFlow<Map<String, Driver>> = _drivers

    private val _maintenances = MutableStateFlow<List<Maintenance>>(emptyList())
    val maintenances: StateFlow<List<Maintenance>> = _maintenances

    private val _notifications = MutableStateFlow<List<NotificationRule>>(emptyList())
    val notifications: StateFlow<List<NotificationRule>> = _notifications

    val connected = liveSocket.connected

    fun setUser(user: User?) {
        _user.value = user
    }

    suspend fun loadServer(): ServerInfo? = runCatching { api.get<ServerInfo>("api/server") }
        .getOrNull()
        .also { _server.value = it }

    suspend fun loadAll() {
        loadServer()
        runCatching { api.get<List<Device>>("api/devices") }.getOrNull()?.let { list ->
            _devices.value = list.associateBy { it.id }
        }
        runCatching { api.get<List<Position>>("api/positions") }.getOrNull()?.let { list ->
            _positions.value = list.associateBy { it.deviceId }
        }
        runCatching { api.get<List<Group>>("api/groups") }.getOrNull()?.let { list ->
            _groups.value = list.associateBy { it.id }
        }
        runCatching { api.get<List<Geofence>>("api/geofences") }.getOrNull()?.let { list ->
            _geofences.value = list
        }
        runCatching { api.get<List<Driver>>("api/drivers") }.getOrNull()?.let { list ->
            _drivers.value = list.associateBy { it.uniqueId }
        }
        runCatching { api.get<List<Maintenance>>("api/maintenance") }.getOrNull()?.let { list ->
            _maintenances.value = list
        }
        runCatching { api.get<List<NotificationRule>>("api/notifications") }.getOrNull()?.let { list ->
            _notifications.value = list
        }
    }

    suspend fun refreshDevices() {
        val list = api.get<List<Device>>("api/devices")
        _devices.value = list.associateBy { it.id }
    }

    suspend fun refreshPositions() {
        val list = api.get<List<Position>>("api/positions")
        _positions.value = list.associateBy { it.deviceId }
    }

    suspend fun refreshNotifications() {
        _notifications.value = api.get<List<NotificationRule>>("api/notifications")
    }

    fun connectLive(scope: CoroutineScope) {
        liveSocket.start(scope) { update -> applyUpdate(update) }
    }

    private fun applyUpdate(update: LiveUpdate) {
        update.devices?.let { list ->
            _devices.value = _devices.value.toMutableMap().apply { list.forEach { put(it.id, it) } }
        }
        update.positions?.let { list ->
            _positions.value = _positions.value.toMutableMap().apply { list.forEach { put(it.deviceId, it) } }
        }
        update.events?.let { list ->
            _events.value = (list + _events.value).take(200)
            onNewEvents(list)
        }
    }

    suspend fun sendCommand(deviceId: Long, type: String, attributes: Map<String, String> = emptyMap()) {
        val body = buildMap<String, Any> {
            put("deviceId", deviceId)
            put("type", type)
            if (attributes.isNotEmpty()) put("attributes", attributes)
        }
        api.post<kotlinx.serialization.json.JsonElement>("api/commands/send", body)
    }
}