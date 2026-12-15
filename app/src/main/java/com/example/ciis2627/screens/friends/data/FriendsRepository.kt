package com.example.ciis2627.screens.friends.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Source of a user's friends and friend requests.
 *
 * Implementations: [FirestoreFriendsRepository] (`friendships` collection in Firestore) and
 * [FakeFriendsRepository] (local test data for previews and tests).
 *
 * Both users share one friendship, so every change applies to both of their lists.
 */
interface FriendsRepository {
    /**
     * Emits the user's friends and requests, and again whenever they change. Errors are thrown
     * through the flow.
     */
    fun observeFriendships(userId: String): Flow<Friendships>

    /** Only the accepted friends of [userId], without requests. Errors are thrown through the flow. */
    fun observeFriends(userId: String): Flow<List<Friend>> =
        observeFriendships(userId).map { it.friends }.distinctUntilChanged()

    /** Users whose name starts with [query], excluding [userId] itself. */
    suspend fun searchUsers(query: String, userId: String): List<Friend>

    /**
     * Sends a friend request from [userId] to [friend]. If [friend] has already sent one the other
     * way, it is accepted instead. Does nothing if they are friends or the request already exists.
     */
    suspend fun sendRequest(userId: String, friend: Friend)

    /** Accepts the request [friendId] sent to [userId]. */
    suspend fun acceptRequest(userId: String, friendId: String)

    /** Deletes the friendship: removes a friend, declines a request or cancels a sent one. */
    suspend fun removeFriendship(userId: String, friendId: String)
}
