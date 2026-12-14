package com.example.ciis2627.screens.friends

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ciis2627.screens.friends.data.Friend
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
    data class Success(val friends: List<Friend>) : FriendsUiState
    data class Error(val message: String) : FriendsUiState
}

/** State of the "Add friend" search dialog. */
data class AddFriendUiState(
    val query: String = "",
    val results: List<Friend> = emptyList(),
    val searching: Boolean = false,
    /** Ids of users currently being added, to disable their "Add" buttons. */
    val adding: Set<String> = emptySet(),
)

class FriendsViewModel(
    private val repository: FriendsRepository,
    private val userId: String,
) : ViewModel() {

    private val mutableState = MutableStateFlow<FriendsUiState>(FriendsUiState.Loading)
    val state: StateFlow<FriendsUiState> = mutableState.asStateFlow()

    private val mutableAddState = MutableStateFlow(AddFriendUiState())
    val addState: StateFlow<AddFriendUiState> = mutableAddState.asStateFlow()

    /** Message of the last failed add/remove, shown until [dismissActionError]. */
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
        job = repository.observeFriends(userId)
            .map { friends ->
                FriendsUiState.Success(
                    friends.sortedBy { it.name.lowercase() }
                ) as FriendsUiState
            }
            .onStart { emit(FriendsUiState.Loading) }
            .catch { emit(FriendsUiState.Error(it.localizedMessage ?: "Could not load friends")) }
            .onEach { mutableState.value = it }
            .launchIn(viewModelScope)
    }

    private fun currentFriendIds(): Set<String> =
        (state.value as? FriendsUiState.Success)?.friends?.mapTo(HashSet()) { it.id }.orEmpty()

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
                val friendIds = currentFriendIds()
                val results = repository.searchUsers(query, userId).filterNot { it.id in friendIds }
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

    fun addFriend(friend: Friend) {
        mutableAddState.update { it.copy(adding = it.adding + friend.id) }
        viewModelScope.launch {
            try {
                repository.addFriend(userId, friend)
                // Drop the new friend from the visible results; the list itself updates via the listener.
                mutableAddState.update { s -> s.copy(results = s.results.filterNot { it.id == friend.id }) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableActionError.value = e.localizedMessage ?: "Could not add ${friend.name}"
            } finally {
                mutableAddState.update { it.copy(adding = it.adding - friend.id) }
            }
        }
    }

    fun removeFriend(friend: Friend) {
        viewModelScope.launch {
            try {
                repository.removeFriend(userId, friend.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableActionError.value = e.localizedMessage ?: "Could not remove ${friend.name}"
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
