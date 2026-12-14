package com.example.ciis2627.screens.friends.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

/**
 * In-memory stand-in for the Firestore friends collection, for previews and tests. Ignores the
 * user id and serves the same data for everyone.
 *
 * @param initial friends to serve; pass an empty list to test the empty state.
 * @param failWith if set, [observeFriends] throws this instead of emitting, to test the error state.
 * @param latencyMillis simulated network delay before the first emission.
 * @param users the pool of users [searchUsers] searches.
 */
class FakeFriendsRepository(
    initial: List<Friend> = sampleFriends(),
    private val failWith: Throwable? = null,
    private val latencyMillis: Long = 500,
    private val users: List<Friend> = sampleFriends() + sampleStrangers(),
) : FriendsRepository {

    private val friends = MutableStateFlow(initial)

    override fun observeFriends(userId: String): Flow<List<Friend>> = flow {
        delay(latencyMillis)
        failWith?.let { throw it }
        emitAll(friends)
    }

    override suspend fun searchUsers(query: String, userId: String): List<Friend> {
        val term = query.trim().lowercase()
        if (term.isEmpty()) return emptyList()
        return users.filter { it.id != userId && it.name.lowercase().startsWith(term) }
    }

    override suspend fun addFriend(userId: String, friend: Friend) {
        friends.update { current -> if (current.any { it.id == friend.id }) current else current + friend }
    }

    override suspend fun removeFriend(userId: String, friendId: String) {
        friends.update { current -> current.filterNot { it.id == friendId } }
    }

    companion object {
        fun sampleFriends(): List<Friend> {
            return listOf(
                Friend("u_maya", "Maya"),
                Friend("u_james", "James"),
                Friend("u_sophie", "Sophie"),
                Friend("u_leo", "Leo"),
                Friend("u_nina", "Nina"),
                Friend("u_alex", "Alex"),
                Friend("u_jonas", "Jonas"),
                Friend("u_lena", "Lena"),
            )
        }

        fun sampleStrangers(): List<Friend> {
            return listOf(
                Friend("u_mara", "Mara"),
                Friend("u_lukas", "Lukas"),
                Friend("u_anna", "Anna"),
            )
        }
    }
}
