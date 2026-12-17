package com.example.ciis2627.backend

import kotlin.math.hypot

/**
 * A way to run along the streets, as a polyline. [lengthMeters] is the street distance used for arrival
 * times. It can be a little longer than the polyline, because curved paths only have their end points.
 */
data class StreetPath(val points: List<LatLon>, val lengthMeters: Double) {

    private val cumulative: DoubleArray by lazy {
        DoubleArray(points.size).also { sums ->
            for (i in 1 until points.size) {
                sums[i] = sums[i - 1] + LocalProjection(points[i - 1]).distanceMeters(points[i - 1], points[i])
            }
        }
    }

    /**
     * Where a runner is after [meters] along this path. The polyline is stretched to [lengthMeters], so a
     * runner moving at their pace reaches the end at their arrival time.
     */
    fun positionAt(meters: Double): LatLon {
        if (points.size < 2 || lengthMeters <= 0) return points.last()
        val target = (meters / lengthMeters).coerceIn(0.0, 1.0) * cumulative.last()
        val i = (1 until points.size).firstOrNull { cumulative[it] >= target } ?: points.lastIndex
        val segment = cumulative[i] - cumulative[i - 1]
        val f = if (segment > 0) (target - cumulative[i - 1]) / segment else 1.0
        val a = points[i - 1]
        val b = points[i]
        return LatLon(a.lat + f * (b.lat - a.lat), a.lon + f * (b.lon - a.lon))
    }

    /** What is left of this path after [meters] along it. */
    fun after(meters: Double): StreetPath {
        if (meters <= 0 || points.size < 2) return this
        if (meters >= lengthMeters) return StreetPath(listOf(points.last()), 0.0)
        val target = meters / lengthMeters * cumulative.last()
        return StreetPath(listOf(positionAt(meters)) + points.filterIndexed { i, _ -> cumulative[i] > target }, lengthMeters - meters)
    }

    /** How far along this path the point closest to [position] is. */
    fun metersNear(position: LatLon): Double {
        if (points.size < 2 || cumulative.last() <= 0) return 0.0
        val projection = LocalProjection(position) // the position is at (0, 0)
        var bestGap = Double.MAX_VALUE
        var along = 0.0
        for (i in 1 until points.size) {
            val (ax, ay) = projection.toMeters(points[i - 1])
            val (bx, by) = projection.toMeters(points[i])
            val dx = bx - ax
            val dy = by - ay
            val lengthSquared = dx * dx + dy * dy
            val t = if (lengthSquared == 0.0) 0.0 else (-(ax * dx + ay * dy) / lengthSquared).coerceIn(0.0, 1.0)
            val gap = hypot(ax + t * dx, ay + t * dy)
            if (gap < bestGap) {
                bestGap = gap
                along = cumulative[i - 1] + t * (cumulative[i] - cumulative[i - 1])
            }
        }
        return along / cumulative.last() * lengthMeters
    }
}

/** The shortest way along the streets from [from] to [target], e.g. a [MeetingPoint.point]. */
fun JunctionGrid.pathTo(from: LatLon, target: PathPoint): StreetPath? = network.path(from, target)

/** A way to a target that may run through [via] to make it longer; [via] is null for the shortest way. */
data class DetourPath(val path: StreetPath, val via: LatLon?)

/**
 * A way from [from] to [target] that is about [lengthMeters] long, through a via point when the shortest way
 * is shorter. Lets a runner who is much closer to the meeting point arrive at the same time as the others.
 */
fun JunctionGrid.pathOfLength(from: LatLon, target: PathPoint, lengthMeters: Double): DetourPath? =
    network.pathOfLength(from, target, lengthMeters)

/**
 * The shortest way along the streets from [from] to [to], ending exactly at [to] even if it lies a little
 * off the network (e.g. a GPS position next to the street).
 */
fun JunctionGrid.pathBetween(from: LatLon, to: LatLon): StreetPath? {
    val snap = network.snap(to) ?: return null
    val path = network.path(from, PathPoint(snap.fromId, snap.toId, snap.offsetMeters)) ?: return null
    if (snap.gapMeters < 0.5) return path
    return StreetPath(path.points + to, path.lengthMeters + snap.gapMeters)
}
