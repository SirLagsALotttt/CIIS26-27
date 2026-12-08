package com.example.ciis2627.data

data class GeoPoint(val lat: Double, val lng: Double)

data class GenerateRoutesRequest(
    val start: GeoPoint,
    val distanceKm: Double,
    val options: Int = 3
)

data class RouteStep(val instruction: String, val pointIndex: Int)

data class RouteOption(
    val id: String,
    val distanceKm: Double,
    val durationMin: Int,
    val points: List<GeoPoint>,
    val source: String,
    val steps: List<RouteStep>? = null
)

data class GenerateRoutesResponse(val routes: List<RouteOption>)

data class Friend(val id: String, val name: String)

data class CreateSessionRequest(
    val title: String,
    val routeId: String?,
    val visibility: String, // "public", "friends", "private"
    val startAt: String? = null, // ISO 8601 with timezone, or null = now
    val invitedFriendIds: List<String> = emptyList()
)

data class SessionResponse(
    val id: String,
    val title: String,
    val routeId: String?,
    val visibility: String,
    val startAt: String?,
    val invitedFriendIds: List<String>,
    val status: String, // "ready", "scheduled", "running"
    val route: RouteOption?
)
