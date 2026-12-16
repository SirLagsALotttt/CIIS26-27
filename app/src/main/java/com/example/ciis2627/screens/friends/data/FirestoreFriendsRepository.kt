package com.example.ciis2627.screens.friends.data

import com.example.ciis2627.data.users.UserProfile
import com.example.ciis2627.data.users.UserRepository
import com.google.firebase.firestore.DocumentSnapshot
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
 * Friendships stored in Firestore as one `friendships/{uidA_uidB}` document per pair of users:
 * `{ users: [uidA, uidB], requestedBy, status: "pending" | "accepted", createdAt }`.
 * Names are read live from the profiles in `users/{uid}`, so a friend's rename shows up immediately.
 */
class FirestoreFriendsRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val userRepository: UserRepository = UserRepository(firestore),
) : FriendsRepository {

    //get collections from firestore
    private val users = firestore.collection("users")
    private val friendships = firestore.collection("friendships")

    private fun friendship(a: String, b: String) = friendships.document(Friendship.idFor(a, b))

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeFriendships(userId: String): Flow<Friendships> =
        observeFriendshipDocuments(userId)
            .distinctUntilChanged()
            .flatMapLatest { list ->
                val ids = list.mapNotNull { it.otherUser(userId) }
                if (ids.isEmpty()) {
                    flowOf(Friendships())
                } else {
                    // An `in` query takes at most 30 values, so listen in chunks and merge.
                    combine(ids.chunked(MAX_IN_QUERY_VALUES).map(::observeProfiles)) { chunks ->
                        Friendships.from(list, chunks.flatMap { it }, userId)
                    }
                }
            }

    /** All friendships and requests that involve the user. */
    private fun observeFriendshipDocuments(userId: String): Flow<List<Friendship>> = callbackFlow {
        val registration = friendships
            .whereArrayContains("users", userId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                } else if (snapshot != null) {
                    trySend(snapshot.documents.map { it.toFriendship() })
                }
            }
        awaitClose { registration.remove() }
    }

    private fun DocumentSnapshot.toFriendship() = Friendship(
        users = (get("users") as? List<*>).orEmpty().filterIsInstance<String>(),
        requestedBy = getString("requestedBy").orEmpty(),
        status = getString("status").orEmpty(),
    )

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

    override suspend fun sendRequest(userId: String, friend: Friend) {
        val document = friendship(userId, friend.id)
        // A transaction, so a request never overwrites an existing friendship or request.
        firestore.runTransaction { transaction ->
            val snapshot = transaction.get(document)
            if (!snapshot.exists()) {
                transaction.set(
                    document,
                    mapOf(
                        "users" to listOf(userId, friend.id).sorted(),
                        "requestedBy" to userId,
                        "status" to Friendship.PENDING,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                )
            } else {
                val existing = snapshot.toFriendship()
                if (existing.status == Friendship.PENDING && existing.requestedBy != userId) {
                    transaction.update(document, "status", Friendship.ACCEPTED)
                }
            }
            null
        }.await()
    }

    override suspend fun acceptRequest(userId: String, friendId: String) {
        friendship(userId, friendId).update("status", Friendship.ACCEPTED).await()
    }

    override suspend fun removeFriendship(userId: String, friendId: String) {
        friendship(userId, friendId).delete().await()
    }

    private companion object {
        const val MAX_IN_QUERY_VALUES = 30
    }
}
