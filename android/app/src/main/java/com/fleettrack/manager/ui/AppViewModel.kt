package com.fleettrack.manager.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fleettrack.manager.core.AppContainer
import com.fleettrack.manager.core.model.User
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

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

    init {
        restoreSession()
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