package com.example.ciis2627.screens.friends.data

import kotlinx.coroutines.flow.Flow

/**
 * Source of a user's friends.
 *
 * Implementations: [FirestoreFriendsRepository] (`users/{userId}/friends` in Firestore) and
 * [FakeFriendsRepository] (local test data for previews and tests).
 *
 * Friendships are mutual: adding or removing a friend changes both users' lists.
 */
interface FriendsRepository {
    /** Emits the current friend list and again whenever it changes. Errors are thrown through the flow. */
    fun observeFriends(userId: String): Flow<List<Friend>>

    /** Users whose name starts with [query], excluding [userId] itself. */
    suspend fun searchUsers(query: String, userId: String): List<Friend>

    /** Makes [userId] and [friend] friends of each other. */
    suspend fun addFriend(userId: String, friend: Friend)

    /** Removes the friendship between [userId] and [friendId] on both sides. */
    suspend fun removeFriend(userId: String, friendId: String)
}
