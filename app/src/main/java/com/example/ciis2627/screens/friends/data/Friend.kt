package com.example.ciis2627.screens.friends.data

/**
 * A friend of the signed-in user.
 *
 * Every property has a default so Firestore's `toObject(Friend::class.java)` can construct it
 * directly once the Firestore repository exists.
 */
data class Friend(
    /** Firestore document id / the friend's uid. */
    val id: String = "",
    val name: String = "",
)
