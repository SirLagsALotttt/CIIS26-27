package com.example.ciis2627.data.users

import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import java.util.Locale

class UserRepository(
    private val firestore: FirebaseFirestore =
        FirebaseFirestore.getInstance()
) {
    private val users = firestore.collection("users")

    suspend fun createProfileIfMissing(
        uid: String,
        name: String
    ) {
        val document = users.document(uid)

        firestore.runTransaction { transaction ->
            val snapshot = transaction.get(document)

            if (!snapshot.exists()) {
                transaction.set(
                    document,
                    UserProfile(
                        uid = uid,
                        displayName = name,
                        displayNameLowercase = normalize(name)
                    )
                )
            } else {
                val existingName =
                    snapshot.getString("displayName") ?: name

                if (snapshot.getString("displayNameLowercase")
                    != normalize(existingName)
                ) {
                    transaction.update(
                        document,
                        "displayNameLowercase",
                        normalize(existingName)
                    )
                }
            }
        }.await()
    }

    suspend fun getProfile(uid: String): UserProfile? {
        return users.document(uid)
            .get()
            .await()
            .toObject(UserProfile::class.java)
    }

    suspend fun updateProfile(profile: UserProfile) {
        users.document(profile.uid)
            .update(
                mapOf(
                    "displayName" to profile.displayName,
                    "displayNameLowercase" to
                            normalize(profile.displayName),
                    "weeklyGoalKm" to profile.weeklyGoalKm,
                    "bio" to profile.bio,
                    "estimatedPaceSecondsPerKm" to
                            profile.estimatedPaceSecondsPerKm,
                    "runningLevel" to profile.runningLevel
                )
            ).await()
    }

    suspend fun searchUsers(
        query: String,
        currentUserId: String
    ): List<UserProfile> {
        val searchTerm = normalize(query)

        if (searchTerm.isBlank()) return emptyList()

        return users
            .orderBy("displayNameLowercase")
            .startAt(searchTerm)
            .endAt(searchTerm + "\uf8ff")
            .limit(21L)
            .get()
            .await()
            .toObjects(UserProfile::class.java)
            .filter { it.uid != currentUserId }
            .take(20)
    }

    private fun normalize(value: String): String {
        return value.trim().lowercase(Locale.ROOT)
    }
}