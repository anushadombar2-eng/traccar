package com.fleettrack.manager.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fleettrack.manager.core.AppContainer
import com.fleettrack.manager.core.model.GpsEvent
import com.fleettrack.manager.core.model.SummaryItem
import com.fleettrack.manager.core.model.User
import com.fleettrack.manager.core.model.todayRange
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Event types shown as alerts on the home dashboard. */
val ALERT_EVENT_TYPES = listOf(
    "alarm",
    "deviceOverspeed",
    "geofenceEnter",
    "geofenceExit",
    "ignitionOn",
    "ignitionOff",
    "deviceFuelDrop",
    "deviceFuelIncrease",
    "alertOverspeed",
    "alertStopDuration",
    "alertIdleDuration",
)

sealed interface SessionState {
    data object Loading : SessionState
    data object LoggedOut : SessionState
    data class LoggedIn(val user: User) : SessionState
}

class AppViewModel(private val container: AppContainer) : ViewModel() {
    private val repository = container.repository

    private val _session = MutableStateFlow<SessionState>(SessionState.Loading)
    val session: StateFlow<SessionState> = _session

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing

    private var liveStarted = false

    val devices = repository.devices
    val positions = repository.positions
    val events = repository.events
    val groups = repository.groups
    val geofences = repository.geofences
    val drivers = repository.drivers
    val maintenances = repository.maintenances
    val notifications = repository.notifications
    val connected = repository.connected
    val server = repository.server
    val settings = container.settings.settings
    val api = container.api
    val store = container.settings

    val user = repository.user

    private val _todaySummary = MutableStateFlow<Map<Long, SummaryItem>>(emptyMap())
    /** Distance, top speed and engine hours per vehicle since local midnight. */
    val todaySummary: StateFlow<Map<Long, SummaryItem>> = _todaySummary

    private val _todayAlerts = MutableStateFlow<List<GpsEvent>>(emptyList())
    /** Alert-type events since local midnight, newest first. */
    val todayAlerts: StateFlow<List<GpsEvent>> = _todayAlerts

    init {
        restoreSession()
    }

    fun loadToday() {
        viewModelScope.launch {
            val ids = devices.value.keys
            if (ids.isEmpty()) return@launch
            val (from, to) = todayRange()
            val params = buildList<Pair<String, String?>> {
                add("from" to from.toString())
                add("to" to to.toString())
                ids.forEach { add("deviceId" to it.toString()) }
            }
            runCatching { api.get<List<SummaryItem>>("api/reports/summary", params) }
                .getOrNull()
                ?.let { list -> _todaySummary.value = list.associateBy { it.deviceId } }
            val eventParams = params + ALERT_EVENT_TYPES.map { "type" to it }
            runCatching { api.get<List<GpsEvent>>("api/reports/events", eventParams) }
                .getOrNull()
                ?.let { list -> _todayAlerts.value = list.sortedByDescending { it.eventTime } }
        }
    }

    suspend fun reloadNotifications() {
        runCatching { repository.refreshNotifications() }
    }

    private val _mapFocus = MutableStateFlow<Long?>(null)
    /** Vehicle the live map should select and follow next time it is shown. */
    val mapFocus: StateFlow<Long?> = _mapFocus

    fun focusOnMap(deviceId: Long) {
        _mapFocus.value = deviceId
    }

    fun consumeMapFocus() {
        _mapFocus.value = null
    }

    suspend fun sendCommand(deviceId: Long, type: String) {
        repository.sendCommand(deviceId, type)
    }

    private fun restoreSession() {
        viewModelScope.launch {
            container.repository.loadServer()
            val user = runCatching { container.api.get<User>("api/session") }.getOrNull()
            if (user != null) {
                onAuthenticated(user)
            } else {
                _session.value = SessionState.LoggedOut
            }
        }
    }

    fun login(serverUrl: String, email: String, password: String) {
        viewModelScope.launch {
            _error.value = null
            _session.value = SessionState.Loading
            runCatching {
                container.api.clearSessionCookies()
                container.settings.updateServerUrl(serverUrl.trim())
                container.settings.updateEmail(email.trim())
                val user = container.api.login<User>(email.trim(), password)
                onAuthenticated(user)
            }.onFailure {
                _error.value = it.message ?: "Login failed"
                _session.value = SessionState.LoggedOut
            }
        }
    }

    private suspend fun onAuthenticated(user: User) {
        repository.setUser(user)
        repository.loadAll()
        _session.value = SessionState.LoggedIn(user)
        if (!liveStarted) {
            liveStarted = true
            repository.connectLive(container.appScope)
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _refreshing.value = true
            runCatching { repository.loadAll() }
            _refreshing.value = false
            loadToday()
        }
    }

    fun logout() {
        viewModelScope.launch {
            container.api.logout()
            container.liveSocket.stop()
            repository.setUser(null)
            liveStarted = false
            _session.value = SessionState.LoggedOut
        }
    }

    fun clearError() {
        _error.value = null
    }
}

class AppViewModelFactory(private val container: AppContainer) : androidx.lifecycle.ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
        AppViewModel(container) as T
}