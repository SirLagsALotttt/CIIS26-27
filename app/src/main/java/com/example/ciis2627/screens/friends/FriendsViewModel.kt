package com.example.ciis2627.screens.friends

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ciis2627.screens.friends.data.Friend
import com.example.ciis2627.screens.friends.data.Friendships
import com.example.ciis2627.screens.friends.data.FriendsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface FriendsUiState {
    data object Loading : FriendsUiState
    data class Success(val friendships: Friendships) : FriendsUiState
    data class Error(val message: String) : FriendsUiState
}

/** State of the "Add friend" search dialog. */
data class AddFriendUiState(
    val query: String = "",
    val results: List<Friend> = emptyList(),
    val searching: Boolean = false,
)

class FriendsViewModel(
    private val repository: FriendsRepository,
    private val userId: String,
) : ViewModel() {

    private val mutableState = MutableStateFlow<FriendsUiState>(FriendsUiState.Loading)
    val state: StateFlow<FriendsUiState> = mutableState.asStateFlow()

    private val mutableAddState = MutableStateFlow(AddFriendUiState())
    val addState: StateFlow<AddFriendUiState> = mutableAddState.asStateFlow()

    /** Ids of users with a running request, accept or remove, to disable their buttons. */
    private val mutableBusyIds = MutableStateFlow<Set<String>>(emptySet())
    val busyIds: StateFlow<Set<String>> = mutableBusyIds.asStateFlow()

    /** Message of the last failed action, shown until [dismissActionError]. */
    private val mutableActionError = MutableStateFlow<String?>(null)
    val actionError: StateFlow<String?> = mutableActionError.asStateFlow()

    private var job: Job? = null
    private var searchJob: Job? = null

    init {
        load()
    }

    fun retry() = load()

    private fun load() {
        job?.cancel()
        job = repository.observeFriendships(userId)
            .map { friendships ->
                FriendsUiState.Success(
                    Friendships(
                        friends = friendships.friends.sortedByName(),
                        incoming = friendships.incoming.sortedByName(),
                        outgoing = friendships.outgoing.sortedByName(),
                    )
                ) as FriendsUiState
            }
            .onStart { emit(FriendsUiState.Loading) }
            .catch { emit(FriendsUiState.Error(it.localizedMessage ?: "Could not load friends")) }
            .onEach { mutableState.value = it }
            .launchIn(viewModelScope)
    }

    private fun List<Friend>.sortedByName() = sortedBy { it.name.lowercase() }

    fun onSearchQueryChange(query: String) {
        mutableAddState.update { it.copy(query = query) }
        searchJob?.cancel()
        if (query.isBlank()) {
            mutableAddState.update { it.copy(results = emptyList(), searching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            mutableAddState.update { it.copy(searching = true) }
            delay(SEARCH_DEBOUNCE_MILLIS)
            try {
                val results = repository.searchUsers(query, userId)
                mutableAddState.update { it.copy(results = results, searching = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableAddState.update { it.copy(results = emptyList(), searching = false) }
                mutableActionError.value = e.localizedMessage ?: "Search failed"
            }
        }
    }

    /** Resets the search dialog, e.g. when it is closed. */
    fun clearSearch() {
        searchJob?.cancel()
        mutableAddState.value = AddFriendUiState()
    }

    /** Sends a friend request, or accepts the one [friend] already sent. */
    fun sendRequest(friend: Friend) = runAction(friend, "Could not add ${friend.name}") {
        repository.sendRequest(userId, friend)
    }

    fun acceptRequest(friend: Friend) = runAction(friend, "Could not accept ${friend.name}") {
        repository.acceptRequest(userId, friend.id)
    }

    /** Removes a friend, declines their request or cancels the one sent to them. */
    fun removeFriendship(friend: Friend) = runAction(friend, "Could not remove ${friend.name}") {
        repository.removeFriendship(userId, friend.id)
    }

    private fun runAction(friend: Friend, fallbackError: String, action: suspend () -> Unit) {
        if (friend.id in mutableBusyIds.value) return
        mutableBusyIds.update { it + friend.id }
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableActionError.value = e.localizedMessage ?: fallbackError
            } finally {
                mutableBusyIds.update { it - friend.id }
            }
        }
    }

    fun dismissActionError() {
        mutableActionError.value = null
    }

    companion object {
        private const val SEARCH_DEBOUNCE_MILLIS = 300L

        fun factory(repository: FriendsRepository, userId: String): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { FriendsViewModel(repository, userId) }
            }
    }
}
