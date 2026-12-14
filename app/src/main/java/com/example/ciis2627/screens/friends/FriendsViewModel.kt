package com.example.ciis2627.screens.friends

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ciis2627.screens.friends.data.Friend
import com.example.ciis2627.screens.friends.data.FriendsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart

sealed interface FriendsUiState {
    data object Loading : FriendsUiState
    data class Success(val friends: List<Friend>) : FriendsUiState
    data class Error(val message: String) : FriendsUiState
}

class FriendsViewModel(
    private val repository: FriendsRepository,
    private val userId: String,
) : ViewModel() {

    private val mutableState = MutableStateFlow<FriendsUiState>(FriendsUiState.Loading)
    val state: StateFlow<FriendsUiState> = mutableState.asStateFlow()

    private var job: Job? = null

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

    companion object {
        fun factory(repository: FriendsRepository, userId: String): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { FriendsViewModel(repository, userId) }
            }
    }
}
