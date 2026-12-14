package com.example.ciis2627.screens.friends.data

/**
 * A friend of the signed-in user. Not stored as-is: [FirestoreFriendsRepository] builds it from
 * the friend's uid and their live profile in `users/{uid}`.
 */
data class Friend(
    /** Firestore document id / the friend's uid. */
    val id: String = "",
    val name: String = "",
)
