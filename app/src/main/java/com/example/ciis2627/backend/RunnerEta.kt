package com.example.ciis2627.backend

/**
 * Keeps the runner's GPS fixes from the last [windowMillis] and estimates their speed from them.
 *
 * Speed is the straight-line distance between the oldest and newest fix in the window divided by the
 * time between them. That is slightly low when the runner turns a corner, but it doesn't add up GPS
 * jitter the way summing every small step does, so a runner standing still reads close to 0 instead of
 * a few metres per second.
 */
class RunnerTracker(
    private val windowMillis: Long = 20_000,
    /** Below this much history the speed is too noisy to use, and [speedMetersPerSecond] returns null. */
    private val minSpanMillis: Long = 5_000,
) {
    private class Fix(val position: LatLon, val timeMillis: Long)

    private val fixes = ArrayDeque<Fix>()

    /**
     * Adds a GPS fix. Use a monotonic clock for [timeMillis], e.g.
     * `location.elapsedRealtimeNanos / 1_000_000`. Fixes older than the newest one are ignored.
     */
    @Synchronized
    fun addFix(position: LatLon, timeMillis: Long) {
        if (fixes.isNotEmpty() && timeMillis <= fixes.last().timeMillis) return
        fixes.addLast(Fix(position, timeMillis))
        while (fixes.first().timeMillis < timeMillis - windowMillis) fixes.removeFirst()
    }

    /** The newest position, or null before the first fix. */
    @get:Synchronized
    val position: LatLon?
        get() = fixes.lastOrNull()?.position

    /** Average speed over the window in m/s, or null until there are at least [minSpanMillis] of fixes. */
    @Synchronized
    fun speedMetersPerSecond(): Double? {
        if (fixes.size < 2) return null
        val first = fixes.first()
        val last = fixes.last()
        val spanMillis = last.timeMillis - first.timeMillis
        if (spanMillis < minSpanMillis) return null
        val meters = LocalProjection(first.position).distanceMeters(first.position, last.position)
        return meters / (spanMillis / 1000.0)
    }

    /**
     * Pace in seconds per metre (5:00 min/km = 0.30 s/m), or null when the speed is unknown or the runner
     * is barely moving (below [minSpeedMetersPerSecond]), since the pace is then meaningless.
     */
    fun paceSecondsPerMeter(minSpeedMetersPerSecond: Double = 0.5): Double? =
        speedMetersPerSecond()?.takeIf { it >= minSpeedMetersPerSecond }?.let { 1 / it }
}

/** How far a junction is along the streets and how long the runner needs to get there at their current speed. */
data class JunctionEta(
    val junction: Junction,
    val routeDistanceMeters: Double,
    /** Seconds until the runner reaches the junction; [Double.POSITIVE_INFINITY] if the runner is standing still. */
    val etaSeconds: Double,
)

/**
 * Arrival time at every junction in this grid for a runner at [runner] moving at [speedMetersPerSecond],
 * nearest first. Distances follow the streets (shortest path), not a straight line. Junctions the runner
 * can't reach inside the fetched area are left out.
 *
 * This is cheap (no network call), so call it on every GPS update with [RunnerTracker.position] and
 * [RunnerTracker.speedMetersPerSecond].
 */
fun JunctionGrid.arrivalTimes(runner: LatLon, speedMetersPerSecond: Double): List<JunctionEta> {
    require(speedMetersPerSecond >= 0) { "speedMetersPerSecond must be >= 0" }
    val distances = network.distancesFrom(runner)
    return junctions.mapNotNull { junction ->
        val meters = distances[junction.id] ?: return@mapNotNull null
        val eta = if (speedMetersPerSecond > 0) meters / speedMetersPerSecond else Double.POSITIVE_INFINITY
        JunctionEta(junction, meters, eta)
    }.sortedBy { it.routeDistanceMeters }
}
