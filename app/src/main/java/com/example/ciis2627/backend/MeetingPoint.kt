package com.example.ciis2627.backend

import kotlin.math.abs
import kotlin.math.min

/**
 * Runner i: current position pᵢ and pace sᵢ in seconds per metre (5:00 min/km = 0.30 s/m). A runner who only
 * sets off later, e.g. a group that first meets at [position], has a [delaySeconds].
 */
data class Runner(
    val id: String,
    val position: LatLon,
    val paceSecondsPerMeter: Double,
    val delaySeconds: Double = 0.0,
) {
    init {
        require(delaySeconds >= 0 && delaySeconds.isFinite()) { "delaySeconds must be >= 0, was $delaySeconds" }
        require(paceSecondsPerMeter > 0 && paceSecondsPerMeter.isFinite()) {
            "paceSecondsPerMeter must be a positive number, was $paceSecondsPerMeter"
        }
    }
}

/**
 * A point on the path network: [offsetMeters] along the path from node [fromId] towards [toId].
 * When [fromId] == [toId] the point is that junction itself.
 */
data class PathPoint(val fromId: Int, val toId: Int, val offsetMeters: Double) {
    val isNode: Boolean get() = fromId == toId

    companion object {
        fun node(id: Int) = PathPoint(id, id, 0.0)
    }
}

/** A meeting point with each runner's arrival time Tᵢ, in seconds, keyed by runner id. */
data class MeetingPoint(
    val point: PathPoint,
    val position: LatLon,
    val arrivalSeconds: Map<String, Double>,
) {
    /** Score = arrival time of the last runner = max Tᵢ. Lower is better. */
    val scoreSeconds: Double get() = arrivalSeconds.values.max()
}

/**
 * The point where the group meets soonest: the junction with the lowest Score(n) = max Tᵢ(n), refined along
 * the paths next to it to where the runners' arrival times cross, or a runner's own position if waiting there
 * for the others is sooner. Null if the network is empty or no
 * junction can be reached by every runner.
 */
fun JunctionGrid.findMeetingPoint(runners: List<Runner>): MeetingPoint? =
    MeetingPointSolver(network, junctions, runners).best()

/**
 * Keeps a stable meeting point while the runners move. Call [update] every few seconds with live positions
 * and paces. The point only changes when the new best one is more than [switchThresholdSeconds] better than
 * the current one (re-scored with the same live data), so it doesn't jump around on GPS noise.
 */
class MeetingPointSelector(private val switchThresholdSeconds: Double = 30.0) {

    /** The current meeting point, with arrival times from the last [update]. */
    var current: MeetingPoint? = null
        private set

    @Synchronized
    fun update(grid: JunctionGrid, runners: List<Runner>): MeetingPoint? {
        val solver = MeetingPointSolver(grid.network, grid.junctions, runners)
        val best = solver.best()
        // Null if the current point isn't in this grid any more (e.g. after a refetch), then we take the new one.
        val previous = current?.let { solver.evaluate(it.point) }
        current = when {
            best == null -> previous ?: current
            previous == null || previous.scoreSeconds.isInfinite() -> best
            best.scoreSeconds < previous.scoreSeconds - switchThresholdSeconds -> best
            else -> previous
        }
        return current
    }

    @Synchronized
    fun reset() {
        current = null
    }
}

internal class MeetingPointSolver(
    private val network: StreetNetwork,
    private val candidates: List<Junction>,
    runners: List<Runner>,
) {
    /** Runner i snapped onto the network, with Tᵢ(n) in seconds for every reachable node. */
    private class RunnerTimes(val runner: Runner, val snap: StreetSnap, val secondsTo: Map<Int, Double>) {
        val pace get() = runner.paceSecondsPerMeter
        val delay get() = runner.delaySeconds

        fun at(node: Int) = secondsTo[node] ?: Double.POSITIVE_INFINITY
    }

    private val times: List<RunnerTimes>

    init {
        require(runners.map { it.id }.toSet().size == runners.size) { "runner ids must be unique" }
        times = runners.mapNotNull { runner ->
            val snap = network.snap(runner.position) ?: return@mapNotNull null
            // Dijkstra with cost = ℓ × sᵢ is the same as distance × sᵢ.
            val seconds = network.distancesFrom(snap).mapValues { runner.delaySeconds + it.value * runner.paceSecondsPerMeter }
            RunnerTimes(runner, snap, seconds)
        }
    }

    private val usable = times.isNotEmpty() && times.size == runners.size

    private fun score(node: Int) = times.maxOf { it.at(node) }

    fun best(): MeetingPoint? {
        if (!usable) return null
        val junction = candidates.minByOrNull { score(it.id) }?.id ?: return null
        var bestScore = score(junction)
        if (bestScore.isInfinite()) return null
        var best = PathPoint.node(junction)

        // Refine along the neighbouring paths.
        for ((neighbour, length) in network.neighbours(junction)) {
            for (x in crossings(junction, neighbour, length)) {
                val score = times.maxOf { timeOnPath(it, junction, neighbour, length, x) }
                if (score < bestScore - 1e-9) {
                    bestScore = score
                    best = when {
                        x <= 1e-6 -> PathPoint.node(junction)
                        x >= length - 1e-6 -> PathPoint.node(neighbour)
                        else -> PathPoint(junction, neighbour, x)
                    }
                }
            }
        }

        // Or everyone comes to where one runner is (a group that sets off late can be waited for there).
        for (snap in times.map { it.snap }) {
            val point = PathPoint(snap.fromId, snap.toId, snap.offsetMeters)
            val score = evaluate(point)?.scoreSeconds ?: continue
            if (score < bestScore - 1e-9) {
                bestScore = score
                best = point
            }
        }
        return evaluate(best)
    }

    /** Re-scores [point] with the current runners, or null if it isn't on this network. */
    fun evaluate(point: PathPoint): MeetingPoint? {
        if (!usable) return null
        if (point.isNode) {
            val position = network.position(point.fromId) ?: return null
            return MeetingPoint(point, position, times.associate { it.runner.id to it.at(point.fromId) })
        }
        val length = network.lengthBetween(point.fromId, point.toId) ?: return null
        val x = point.offsetMeters.coerceIn(0.0, length)
        val position = network.pointOn(point.fromId, point.toId, x) ?: return null
        return MeetingPoint(
            point,
            position,
            times.associate { it.runner.id to timeOnPath(it, point.fromId, point.toId, length, x) },
        )
    }

    /**
     * Tᵢ at [x] metres along the path from [u] to [v]: reach u and run forward, reach v and run back, or,
     * if the runner is on this very path, run straight along it.
     */
    private fun timeOnPath(r: RunnerTimes, u: Int, v: Int, length: Double, x: Double): Double {
        var t = min(r.at(u) + x * r.pace, r.at(v) + (length - x) * r.pace)
        if (r.snap.isOn(u, v)) t = min(t, r.delay + (r.snap.gapMeters + abs(x - r.snap.offsetFrom(u))) * r.pace)
        return t
    }

    /**
     * Along a path every Tᵢ(x) is made of straight lines in x, so max Tᵢ(x) is lowest either at an end of the
     * path, at a runner's own position on it, or where two of those lines cross. Returns all those x.
     */
    private fun crossings(u: Int, v: Int, length: Double): List<Double> {
        val lines = ArrayList<Pair<Double, Double>>() // intercept + slope · x
        val xs = arrayListOf(0.0, length)
        for (r in times) {
            if (r.at(u).isFinite()) lines += r.at(u) to r.pace
            if (r.at(v).isFinite()) lines += (r.at(v) + length * r.pace) to -r.pace
            if (r.snap.isOn(u, v)) {
                val offset = r.snap.offsetFrom(u)
                lines += r.delay + (r.snap.gapMeters + offset) * r.pace to -r.pace
                lines += r.delay + (r.snap.gapMeters - offset) * r.pace to r.pace
                xs += offset
            }
        }
        for (i in lines.indices) for (j in i + 1 until lines.size) {
            val (a1, b1) = lines[i]
            val (a2, b2) = lines[j]
            if (b1 == b2) continue
            val x = (a2 - a1) / (b1 - b2)
            if (x > 0 && x < length) xs += x
        }
        return xs
    }
}
