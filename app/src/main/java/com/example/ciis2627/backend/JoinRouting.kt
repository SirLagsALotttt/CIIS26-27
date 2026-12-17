package com.example.ciis2627.backend

import kotlin.math.max
import kotlin.math.min

/**
 * Runners who move as one: a single runner, or several who have met (or will have, [readySeconds] from now at
 * [position]) and from then on run together at the same speed.
 */
class RunnerGroup(
    val members: Set<String>,
    val position: LatLon,
    val speedMetersPerSecond: Double,
    val readySeconds: Double = 0.0,
)

/** The way of one group to its next meeting. */
class JoinLeg(
    val members: Set<String>,
    val path: StreetPath,
    /** Where a detour turns, when [path] is longer than the shortest way; null otherwise. */
    val via: LatLon?,
    val speedMetersPerSecond: Double,
) {
    val seconds: Double get() = if (path.lengthMeters <= 0) 0.0 else path.lengthMeters / speedMetersPerSecond
}

/** Where the groups of [legs] meet, [seconds] from now. Afterwards they are one group. */
class JoinMeeting(val point: PathPoint, val position: LatLon, val legs: List<JoinLeg>, val seconds: Double) {
    val members: Set<String> = legs.flatMapTo(LinkedHashSet()) { it.members }
}

/** Meetings after which everyone runs together. A group's meeting comes before the meeting it runs to next. */
class JoinRoute(val meetings: List<JoinMeeting>) {

    /** False while the members of [leg] still have to meet each other before they can run it. */
    fun isStarted(leg: JoinLeg): Boolean = meetings.none { it.members == leg.members }

    /** The legs being run right now, one for each group. */
    val startedLegs: List<JoinLeg> get() = meetings.flatMap { it.legs }.filter(::isStarted)

    /** The legs of runner [id], in order. */
    fun legsOf(id: String): List<JoinLeg> = meetings.flatMap { it.legs }.filter { id in it.members }

    operator fun minus(meeting: JoinMeeting) = JoinRoute(meetings - meeting)

    /**
     * This route from now on, when [metersRun] of each leg are done and the groups run on at [speedOf]. The
     * meeting points and ways stay the same.
     */
    fun remaining(metersRun: (JoinLeg) -> Double, speedOf: (JoinLeg) -> Double): JoinRoute {
        val left = ArrayList<JoinMeeting>()
        for (meeting in meetings) {
            val legs = meeting.legs.map { JoinLeg(it.members, it.path.after(metersRun(it)), it.via, speedOf(it)) }
            val seconds = legs.maxOf { leg -> (left.find { it.members == leg.members }?.seconds ?: 0.0) + leg.seconds }
            left += JoinMeeting(meeting.point, meeting.position, legs, seconds)
        }
        return JoinRoute(left)
    }
}

/**
 * Lets [newcomer] join without changing the meetings of [current]: its last meeting point becomes a checkpoint
 * from which everyone who met there runs on together, at [groupSpeed], to meet [newcomer] as soon as possible.
 * A newcomer who can be at the checkpoint in time just comes there.
 *
 * [steadyRunner] always runs at their own speed; the others adapt theirs to arrive exactly in time. Null when
 * the newcomer can't be reached.
 */
fun JunctionGrid.keepMeetingPointRoute(
    current: JoinRoute,
    newcomer: RunnerGroup,
    groupSpeed: Double,
    steadyRunner: String? = null,
): JoinRoute? {
    val checkpoint = current.meetings.last()
    val builder = JoinRouteBuilder(this, steadyRunner, current.meetings)
    builder.meet(RunnerGroup(checkpoint.members, checkpoint.position, groupSpeed, checkpoint.seconds), newcomer) ?: return null
    return builder.route()
}

/**
 * Every group runs to meet its closest neighbour along the streets (the closest pairs first); from those
 * meeting points the merged groups run to their closest neighbour, and so on until all are together. With an
 * odd number one group has no partner in a round: it heads straight for its meeting of the next round.
 *
 * [steadyRunner] as in [keepMeetingPointRoute]. Null when not everyone can be reached.
 */
fun JunctionGrid.nearestNeighbourRoute(groups: List<RunnerGroup>, steadyRunner: String? = null): JoinRoute? {
    val builder = JoinRouteBuilder(this, steadyRunner)
    var round = groups
    while (round.size > 1) {
        val pairs = round.flatMapIndexed { i, a ->
            round.drop(i + 1).mapNotNull { b -> pathBetween(a.position, b.position)?.let { Triple(a, b, it.lengthMeters) } }
        }.sortedBy { it.third }
        if (pairs.isEmpty()) return null
        val free = round.toMutableList()
        val merged = ArrayList<RunnerGroup>()
        for ((a, b) in pairs) {
            if (a !in free || b !in free) continue
            free -= a
            free -= b
            merged += builder.meet(a, b) ?: return null
        }
        round = merged + free
    }
    return builder.route()
}

private class JoinRouteBuilder(
    private val grid: JunctionGrid,
    private val steadyRunner: String?,
    meetings: List<JoinMeeting> = emptyList(),
) {
    private val meetings = meetings.toMutableList()

    fun route() = JoinRoute(meetings.toList())

    /** Adds the meeting where [a] and [b] get together soonest; returns them as one group, at the slower one's speed. */
    fun meet(a: RunnerGroup, b: RunnerGroup): RunnerGroup? {
        val best = grid.findMeetingPoint(
            listOf(a, b).mapIndexed { i, g -> Runner("$i", g.position, 1 / g.speedMetersPerSecond, g.readySeconds) },
        ) ?: return null
        val meeting = joinEarlierMeeting(a, b, best) ?: joinEarlierMeeting(b, a, best) ?: JoinMeeting(
            best.point,
            best.position,
            listOf(a, b).map { leg(it, best.point, best.scoreSeconds) ?: return null },
            best.scoreSeconds,
        )
        meetings += meeting
        return RunnerGroup(meeting.members, meeting.position, min(a.speedMetersPerSecond, b.speedMetersPerSecond), meeting.seconds)
    }

    /**
     * When [group] would hardly move from the point where its own members meet, [other] comes to that meeting
     * instead of having a second one next to it.
     */
    private fun joinEarlierMeeting(group: RunnerGroup, other: RunnerGroup, best: MeetingPoint): JoinMeeting? {
        val earlier = meetings.find { it.members == group.members } ?: return null
        val apart = grid.pathTo(group.position, best.point)?.lengthMeters ?: return null
        if (apart >= SAME_PLACE_METERS) return null
        val way = grid.pathTo(other.position, earlier.point) ?: return null
        val seconds = max(earlier.seconds, other.readySeconds + way.lengthMeters / other.speedMetersPerSecond)
        val leg = leg(other, earlier.point, seconds) ?: return null
        meetings -= earlier
        return JoinMeeting(earlier.point, earlier.position, earlier.legs + leg, seconds)
    }

    /**
     * The way of [group] to [target], arriving after [seconds]. Whoever is much closer gets a detour of about
     * the right length, so nobody waits long; the speed absorbs the rest, except for the steady runner.
     */
    private fun leg(group: RunnerGroup, target: PathPoint, seconds: Double): JoinLeg? {
        val available = seconds - group.readySeconds
        val way = grid.pathOfLength(group.position, target, group.speedMetersPerSecond * available) ?: return null
        val steady = steadyRunner in group.members || available <= 0 || way.path.lengthMeters <= 0
        val speed = if (steady) group.speedMetersPerSecond else way.path.lengthMeters / available
        return JoinLeg(group.members, way.path, way.via, speed)
    }

    private companion object {
        /** Meeting points closer together than this are one. */
        const val SAME_PLACE_METERS = 10.0
    }
}
