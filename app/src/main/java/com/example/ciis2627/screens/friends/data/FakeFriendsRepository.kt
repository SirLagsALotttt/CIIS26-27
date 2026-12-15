package com.example.ciis2627.screens.friends.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

/**
 * In-memory stand-in for the Firestore friendships collection, for previews and tests. Ignores the
 * user id and serves the same data for everyone.
 *
 * @param initial friends and requests to serve; pass an empty [Friendships] to test the empty state.
 * @param failWith if set, [observeFriendships] throws this instead of emitting, to test the error state.
 * @param latencyMillis simulated network delay before the first emission.
 * @param users the pool of users [searchUsers] searches.
 */
class FakeFriendsRepository(
    initial: Friendships = sampleFriendships(),
    private val failWith: Throwable? = null,
    private val latencyMillis: Long = 500,
    private val users: List<Friend> = sampleFriends() + sampleStrangers(),
) : FriendsRepository {

    private val friendships = MutableStateFlow(initial)

    override fun observeFriendships(userId: String): Flow<Friendships> = flow {
        delay(latencyMillis)
        failWith?.let { throw it }
        emitAll(friendships)
    }

    override suspend fun searchUsers(query: String, userId: String): List<Friend> {
        val term = query.trim().lowercase()
        if (term.isEmpty()) return emptyList()
        return users.filter { it.id != userId && it.name.lowercase().startsWith(term) }
    }

    override suspend fun sendRequest(userId: String, friend: Friend) {
        friendships.update { current ->
            when (friend) {
                in current.friends, in current.outgoing -> current
                in current.incoming -> current.accept(friend.id)
                else -> current.copy(outgoing = current.outgoing + friend)
            }
        }
    }

    override suspend fun acceptRequest(userId: String, friendId: String) {
        friendships.update { it.accept(friendId) }
    }

    override suspend fun removeFriendship(userId: String, friendId: String) {
        friendships.update { current ->
            Friendships(
                friends = current.friends.filterNot { it.id == friendId },
                incoming = current.incoming.filterNot { it.id == friendId },
                outgoing = current.outgoing.filterNot { it.id == friendId },
            )
        }
    }

    private fun Friendships.accept(friendId: String): Friendships {
        val (accepted, remaining) = incoming.partition { it.id == friendId }
        return copy(friends = friends + accepted, incoming = remaining)
    }

    companion object {
        fun sampleFriendships(): Friendships {
            return Friendships(
                friends = sampleFriends(),
                incoming = listOf(Friend("u_mara", "Mara")),
                outgoing = listOf(Friend("u_lukas", "Lukas")),
            )
        }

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
