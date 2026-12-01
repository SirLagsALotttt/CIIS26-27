package com.example.ciis2627.feature.sessions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ciis2627.data.CreateSessionRequest
import com.example.ciis2627.data.Friend
import com.example.ciis2627.data.JoyRunNetwork
import com.example.ciis2627.data.RouteOption
import com.example.ciis2627.data.SessionResponse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CreateSessionUiState(
    val friends: List<Friend> = emptyList(),
    val saving: Boolean = false,
    val error: String? = null,
    val created: SessionResponse? = null
)

class CreateSessionViewModel : ViewModel() {
    private val _state = MutableStateFlow(CreateSessionUiState())
    val state: StateFlow<CreateSessionUiState> = _state.asStateFlow()

    init { loadFriends() }

    fun clearCreated() {
        _state.value = _state.value.copy(created = null)
    }

    fun loadFriends() {
        viewModelScope.launch {
            try {
                val friends = JoyRunNetwork.api.getFriends()
                _state.value = _state.value.copy(friends = friends, error = null)
            } catch (exc: Exception) {
                _state.value = _state.value.copy(error = "Could not load friends: ${exc.localizedMessage}")
            }
        }
    }

    fun create(
        route: RouteOption?,
        title: String,
        visibility: String,
        startAt: String?,
        selectedFriendIds: Set<String>,
        startNow: Boolean
    ) {
        if (_state.value.saving) return
        if (title.trim().length < 3) {
            _state.value = _state.value.copy(error = "Enter a run name (at least 3 characters).")
            return
        }
        viewModelScope.launch {
            _state.value = _state.value.copy(saving = true, error = null, created = null)
            try {
                val response = JoyRunNetwork.api.createSession(
                    CreateSessionRequest(
                        title = title.trim(),
                        routeId = route?.id,
                        visibility = visibility,
                        startAt = startAt,
                        invitedFriendIds = selectedFriendIds.toList()
                    )
                )
                // Starting now is an explicit second backend action.
                val result = if (startNow) JoyRunNetwork.api.startSession(response.id) else response
                _state.value = _state.value.copy(created = result)
            } catch (exc: Exception) {
                // If 'start' failed after 'create' succeeded, show the error. In production
                // make this action idempotent or let the user resume the created session.
                _state.value = _state.value.copy(error = "Session request failed: ${exc.localizedMessage}")
            } finally {
                _state.value = _state.value.copy(saving = false)
            }
        }
    }
}
