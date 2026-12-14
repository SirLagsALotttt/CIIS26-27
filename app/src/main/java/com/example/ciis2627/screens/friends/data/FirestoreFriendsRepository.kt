package com.example.ciis2627.screens.friends.data

import com.example.ciis2627.data.users.UserProfile
import com.example.ciis2627.data.users.UserRepository
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.tasks.await

/**
 * Friends stored in Firestore as `users/{uid}/friends/{friendUid}` documents holding only
 * `{ since: timestamp }`: the document id links to the friend's profile in `users/{friendUid}`.
 * Names are read live from those profiles, so a friend's rename shows up immediately.
 * Every friendship is written to both users.
 */
class FirestoreFriendsRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val userRepository: UserRepository = UserRepository(firestore),
) : FriendsRepository {

    private val users = firestore.collection("users")

    private fun friends(userId: String) = users.document(userId).collection("friends")

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeFriends(userId: String): Flow<List<Friend>> =
        observeFriendIds(userId)
            .distinctUntilChanged()
            .flatMapLatest { ids ->
                if (ids.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    // An `in` query takes at most 30 values, so listen in chunks and merge.
                    combine(ids.chunked(MAX_IN_QUERY_VALUES).map(::observeProfiles)) { chunks ->
                        chunks.flatMap { it }
                    }
                }
            }

    /** Uids of the user's friends: the document ids of `users/{userId}/friends`. */
    private fun observeFriendIds(userId: String): Flow<List<String>> = callbackFlow {
        val registration = friends(userId).addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(error)
            } else if (snapshot != null) {
                trySend(snapshot.documents.map { it.id }.sorted())
            }
        }
        awaitClose { registration.remove() }
    }

    /** Live profiles for up to [MAX_IN_QUERY_VALUES] uids. Uids without a profile are left out. */
    private fun observeProfiles(ids: List<String>): Flow<List<Friend>> = callbackFlow {
        val registration = users
            .whereIn(FieldPath.documentId(), ids)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                } else if (snapshot != null) {
                    trySend(
                        snapshot.documents.mapNotNull { doc ->
                            doc.toObject(UserProfile::class.java)
                                ?.let { Friend(id = doc.id, name = it.displayName) }
                        }
                    )
                }
            }
        awaitClose { registration.remove() }
    }

    override suspend fun searchUsers(query: String, userId: String): List<Friend> =
        userRepository.searchUsers(query, userId).map { Friend(id = it.uid, name = it.displayName) }

    override suspend fun addFriend(userId: String, friend: Friend) {
        val entry = mapOf("since" to FieldValue.serverTimestamp())
        firestore.batch()
            .set(friends(userId).document(friend.id), entry)
            .set(friends(friend.id).document(userId), entry)
            .commit()
            .await()
    }

    override suspend fun removeFriend(userId: String, friendId: String) {
        firestore.batch()
            .delete(friends(userId).document(friendId))
            .delete(friends(friendId).document(userId))
            .commit()
            .await()
    }

    private companion object {
        const val MAX_IN_QUERY_VALUES = 30
    }
}
