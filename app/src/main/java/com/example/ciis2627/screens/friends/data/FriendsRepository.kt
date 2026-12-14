package com.example.ciis2627.screens.friends.data

import kotlinx.coroutines.flow.Flow

/**
 * Source of a user's friends.
 *
 * Implementations: [FakeFriendsRepository] (local test data) and, later, a Firestore-backed
 * repository that listens on `users/{userId}/friends` via a snapshot listener.
 */
interface FriendsRepository {
    /** Emits the current friend list and again whenever it changes. Errors are thrown through the flow. */
    fun observeFriends(userId: String): Flow<List<Friend>>
}
