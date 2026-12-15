package com.example.ciis2627.friends

import androidx.lifecycle.viewModelScope
import com.example.ciis2627.screens.friends.FriendsUiState
import com.example.ciis2627.screens.friends.FriendsViewModel
import com.example.ciis2627.screens.friends.data.FakeFriendsRepository
import com.example.ciis2627.screens.friends.data.Friend
import com.example.ciis2627.screens.friends.data.Friendship
import com.example.ciis2627.screens.friends.data.Friendships
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FriendsViewModelTest {
    private val anna = Friend("anna", "Anna")
    private val ben = Friend("ben", "Ben")
    private val cleo = Friend("cleo", "Cleo")

    @Test
    fun friendshipIdIsTheSameInBothDirections() {
        assertEquals("anna_ben", Friendship.idFor("anna", "ben"))
        assertEquals("anna_ben", Friendship.idFor("ben", "anna"))
    }

    @Test
    fun friendshipsAreSplitByStatusAndRequester() {
        val result = Friendships.from(
            friendships = listOf(
                Friendship(listOf("anna", "me"), "me", Friendship.ACCEPTED),
                Friendship(listOf("ben", "me"), "ben", Friendship.PENDING),
                Friendship(listOf("cleo", "me"), "me", Friendship.PENDING),
                Friendship(listOf("deleted", "me"), "me", Friendship.ACCEPTED),
            ),
            profiles = listOf(anna, ben, cleo),
            userId = "me",
        )
        assertEquals(Friendships(listOf(anna), listOf(ben), listOf(cleo)), result)
    }

    @Test
    fun observeFriendsLeavesOutRequests() = runTest {
        val repository = FakeFriendsRepository(
            Friendships(friends = listOf(anna), incoming = listOf(ben), outgoing = listOf(cleo))
        )
        assertEquals(listOf(anna), repository.observeFriends("me").first())
    }

    @Test
    fun sentRequestIsPendingAndCanBeCancelled() = withViewModel(Friendships()) { viewModel ->
        viewModel.sendRequest(anna)
        assertEquals(setOf("anna"), viewModel.busyIds.value)
        advanceUntilIdle()
        assertEquals(Friendships(outgoing = listOf(anna)), viewModel.friendships())
        assertTrue(viewModel.busyIds.value.isEmpty())

        viewModel.removeFriendship(anna)
        advanceUntilIdle()
        assertEquals(Friendships(), viewModel.friendships())
    }

    @Test
    fun incomingRequestsCanBeAcceptedOrDeclined() =
        withViewModel(Friendships(incoming = listOf(anna, ben))) { viewModel ->
            viewModel.acceptRequest(anna)
            viewModel.removeFriendship(ben)
            advanceUntilIdle()
            assertEquals(Friendships(friends = listOf(anna)), viewModel.friendships())
        }

    private fun FriendsViewModel.friendships() = (state.value as FriendsUiState.Success).friendships

    private fun withViewModel(
        initial: Friendships,
        block: suspend TestScope.(FriendsViewModel) -> Unit,
    ) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val viewModel = FriendsViewModel(FakeFriendsRepository(initial), "me")
        try {
            advanceUntilIdle()
            block(viewModel)
        } finally {
            viewModel.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }
}
