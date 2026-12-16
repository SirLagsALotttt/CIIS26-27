package com.example.ciis2627.screens.friends.data

/**
 * One relationship between two users, stored as `friendships/{uidA_uidB}`. A friend request is a
 * friendship with status [PENDING]. This is the resulting object saved by Firestore
 */
data class Friendship(
    /** The uids of both users. */
    val users: List<String>,
    /** Uid of the user who sent the request. */
    val requestedBy: String,
    val status: String,
) {
    /** The uid of the user that isn't [userId]. */
    fun otherUser(userId: String): String? = users.firstOrNull { it != userId }

    companion object {
        const val PENDING = "pending"
        const val ACCEPTED = "accepted"

        /** Document id for a pair of users. Sorted, so both directions give the same document. */
        fun idFor(a: String, b: String): String = listOf(a, b).sorted().joinToString("_")
    }
}

/** Everyone a user is connected to, split by the state of the friendship. This data is used for the UI View later*/
data class Friendships(
    val friends: List<Friend> = emptyList(),
    /** Users waiting for the signed-in user to accept. */
    val incoming: List<Friend> = emptyList(),
    /** Users the signed-in user has sent a request to. */
    val outgoing: List<Friend> = emptyList(),
) {
    companion object {
        /** Splits [friendships] from [userId]'s point of view. Uids missing from [profiles] are left out. */
        fun from(
            friendships: List<Friendship>,
            profiles: List<Friend>,
            userId: String,
        ): Friendships {
            val profilesById = profiles.associateBy { it.id }
            fun profilesOf(list: List<Friendship>) =
                list.mapNotNull { profilesById[it.otherUser(userId)] }

            val (outgoing, incoming) = friendships
                .filter { it.status == Friendship.PENDING }
                .partition { it.requestedBy == userId }
            return Friendships(
                friends = profilesOf(friendships.filter { it.status == Friendship.ACCEPTED }),
                incoming = profilesOf(incoming),
                outgoing = profilesOf(outgoing),
            )
        }
    }
}
