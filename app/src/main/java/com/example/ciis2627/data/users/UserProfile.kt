package com.example.ciis2627.data.users

data class UserProfile(
    val uid: String = "",
    val displayName: String = "",
    val displayNameLowercase: String = "",
    val weeklyGoalKm: Double = 0.0,
    val averagePaceSecondsPerKm: Int = 0,
    val bio: String = "",
    val estimatedPaceSecondsPerKm: Int = 0,
    val runningLevel: String = ""
)