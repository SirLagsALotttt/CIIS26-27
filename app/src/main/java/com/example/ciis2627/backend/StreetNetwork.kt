package com.example.ciis2627.backend

import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Default speed of openrouteservice's foot-walking profile (5 km/h), used to turn its edge times into metres. */
internal const val ORS_WALKING_SPEED_MPS = 5.0 / 3.6

/** Where a GPS position lands on the street network: [offsetMeters] along the path from [fromId] towards [toId]. */
internal data class StreetSnap(
    val fromId: Int,
    val toId: Int,
    /** Metres between the GPS position and the path. */
    val gapMeters: Double,
    val offsetMeters: Double,
    val lengthMeters: Double,
) {
    fun isOn(a: Int, b: Int) = (a == fromId && b == toId) || (a == toId && b == fromId)

    /** Offset measured from [nodeId], which must be one end of the path. */
    fun offsetFrom(nodeId: Int) = if (nodeId == fromId) offsetMeters else lengthMeters - offsetMeters
}

/**
 * The path network G as an undirected graph: junctions/end points as nodes, paths with a length ℓ in metres.
 * Paths are treated as two-way, since runners can run against one-way traffic.
 */
internal class StreetNetwork(private val graph: RoutingGraph) {

    /** Path length per unordered node pair (the shortest one if two paths join the same nodes). */
    private val lengths = HashMap<Pair<Int, Int>, Double>()
    private val adjacency = HashMap<Int, MutableList<Pair<Int, Double>>>()

    init {
        for (edge in graph.edges) {
            if (edge.fromId == edge.toId) continue
            val length = edgeLengthMeters(edge) ?: continue
            val key = key(edge.fromId, edge.toId)
            lengths[key] = min(lengths[key] ?: Double.MAX_VALUE, length)
        }
        for ((pair, length) in lengths) {
            adjacency.getOrPut(pair.first) { ArrayList() } += pair.second to length
            adjacency.getOrPut(pair.second) { ArrayList() } += pair.first to length
        }
    }

    fun position(nodeId: Int): LatLon? = graph.nodes[nodeId]

    fun lengthBetween(a: Int, b: Int): Double? = lengths[key(a, b)]

    /** Neighbouring nodes of [nodeId] with the path length to each. */
    fun neighbours(nodeId: Int): List<Pair<Int, Double>> = adjacency[nodeId].orEmpty()

    /** The point [offsetMeters] along the path from [a] towards [b] (straight-line interpolation). */
    fun pointOn(a: Int, b: Int, offsetMeters: Double): LatLon? {
        val pa = position(a) ?: return null
        val pb = position(b) ?: return null
        val length = lengthBetween(a, b) ?: return null
        val f = if (length == 0.0) 0.0 else (offsetMeters / length).coerceIn(0.0, 1.0)
        return LatLon(pa.lat + f * (pb.lat - pa.lat), pa.lon + f * (pb.lon - pa.lon))
    }

    /** Snaps [position] onto the nearest path, or null if the network is empty. */
    fun snap(position: LatLon): StreetSnap? {
        val projection = LocalProjection(position) // the GPS position is at (0, 0)
        var best: StreetSnap? = null
        for ((pair, length) in lengths) {
            val a = graph.nodes[pair.first] ?: continue
            val b = graph.nodes[pair.second] ?: continue
            val (ax, ay) = projection.toMeters(a)
            val (bx, by) = projection.toMeters(b)
            val dx = bx - ax
            val dy = by - ay
            val lengthSquared = dx * dx + dy * dy
            val t = if (lengthSquared == 0.0) 0.0 else (-(ax * dx + ay * dy) / lengthSquared).coerceIn(0.0, 1.0)
            val px = ax + t * dx
            val py = ay + t * dy
            val gap = sqrt(px * px + py * py)
            if (best == null || gap < best.gapMeters) {
                best = StreetSnap(pair.first, pair.second, gap, t * length, length)
            }
        }
        return best
    }

    /** Shortest path distance in metres from [snap] to every reachable node (Dijkstra). */
    fun distancesFrom(snap: StreetSnap): Map<Int, Double> = shortestPaths(snap).distances

    fun distancesFrom(position: LatLon): Map<Int, Double> = snap(position)?.let(::distancesFrom).orEmpty()

    /**
     * The shortest way along the paths from [from] to [target]: [from], the point where it joins the network,
     * the nodes passed on the way, then [target]. Its length counts the gap to the network too, like
     * [distancesFrom]. Null if the network is empty or [target] can't be reached.
     */
    fun path(from: LatLon, target: PathPoint): StreetPath? {
        val snap = snap(from) ?: return null
        val tree = shortestPaths(snap)
        val entry = pointOn(snap.fromId, snap.toId, snap.offsetMeters) ?: return null

        // Candidate ways as (metres, points after the entry point); the shortest one wins.
        val candidates = ArrayList<Pair<Double, List<LatLon>>>()
        fun viaNode(node: Int, extraMeters: Double, end: LatLon?) {
            val meters = tree.distances[node] ?: return
            val points = tree.nodesTo(node).map { position(it) ?: return }
            candidates += meters + extraMeters to (if (end == null) points else points + end)
        }
        if (target.isNode) {
            viaNode(target.fromId, 0.0, null)
        } else {
            val (u, v) = target.fromId to target.toId
            val length = lengthBetween(u, v) ?: return null
            val x = target.offsetMeters.coerceIn(0.0, length)
            val end = pointOn(u, v, x) ?: return null
            viaNode(u, x, end)
            viaNode(v, length - x, end)
            // Already on the target's path: run straight along it.
            if (snap.isOn(u, v)) candidates += snap.gapMeters + abs(x - snap.offsetFrom(u)) to listOf(end)
        }
        val (meters, points) = candidates.minByOrNull { it.first } ?: return null
        return StreetPath(withoutRepeats(listOf(from, entry) + points), meters)
    }

    /**
     * A way from [from] to [target] that is about [lengthMeters] long, for a runner who would otherwise arrive
     * too early: the shortest way to a via node v and on from v to the target, with v chosen so that
     * d(from, v) + d(v, target) is as close as possible to [lengthMeters]. Among the closest ones, ways that run
     * back along the same streets are avoided. Returns the shortest way when that is already long enough
     * (within [toleranceMeters]); null when the target can't be reached.
     */
    fun pathOfLength(from: LatLon, target: PathPoint, lengthMeters: Double, toleranceMeters: Double = 30.0): DetourPath? {
        val shortest = path(from, target) ?: return null
        if (shortest.lengthMeters >= lengthMeters - toleranceMeters) return DetourPath(shortest, via = null)

        val snap = snap(from) ?: return null
        val targetSnap = snapOf(target) ?: return null
        val end = targetPosition(target) ?: return null
        val out = shortestPaths(snap)        // from the runner to every node
        val back = shortestPaths(targetSnap) // from the target to every node (paths are two-way)

        // The via nodes that give the closest lengths; then the one with the least street run twice.
        val closest = out.distances.mapNotNull { (node, toVia) ->
            val fromVia = back.distances[node] ?: return@mapNotNull null
            node to abs(toVia + fromVia - lengthMeters)
        }.sortedBy { it.second }.take(VIA_CANDIDATES)
        if (closest.isEmpty()) return DetourPath(shortest, via = null)
        val via = closest.minBy { (node, miss) -> miss + repeatedMeters(out.nodesTo(node), back.nodesTo(node)) }.first

        val entry = pointOn(snap.fromId, snap.toId, snap.offsetMeters) ?: return null
        val nodes = out.nodesTo(via) + back.nodesTo(via).asReversed().drop(1)
        val points = nodes.map { position(it) ?: return null }
        val meters = out.distances.getValue(via) + back.distances.getValue(via)
        return DetourPath(StreetPath(withoutRepeats(listOf(from, entry) + points + end), meters), position(via))
    }

    /** Street metres that both legs of a detour run along (the same path in either direction). */
    private fun repeatedMeters(first: List<Int>, second: List<Int>): Double {
        val firstEdges = first.zipWithNext { a, b -> key(a, b) }.toHashSet()
        return second.zipWithNext { a, b -> key(a, b) }.filter { it in firstEdges }.sumOf { lengths[it] ?: 0.0 }
    }

    /** [target] as a position on the network, so shortest ways can start from it. */
    private fun snapOf(target: PathPoint): StreetSnap? {
        if (target.isNode) {
            val (next, length) = neighbours(target.fromId).firstOrNull() ?: return null
            return StreetSnap(target.fromId, next, 0.0, 0.0, length)
        }
        val length = lengthBetween(target.fromId, target.toId) ?: return null
        return StreetSnap(target.fromId, target.toId, 0.0, target.offsetMeters.coerceIn(0.0, length), length)
    }

    private fun targetPosition(target: PathPoint): LatLon? =
        if (target.isNode) position(target.fromId) else pointOn(target.fromId, target.toId, target.offsetMeters)

    /** Distances from a snapped position and, per node, the node before it on the shortest way there. */
    private class ShortestPaths(val distances: Map<Int, Double>, private val previous: Map<Int, Int>) {
        /** Nodes from where the way enters the network up to [node]. */
        fun nodesTo(node: Int): List<Int> = generateSequence(node) { previous[it] }.toList().asReversed()
    }

    private fun shortestPaths(snap: StreetSnap): ShortestPaths {
        val distances = HashMap<Int, Double>()
        val previous = HashMap<Int, Int>()
        val queue = PriorityQueue<Pair<Double, Int>>(compareBy { it.first })
        fun relax(node: Int, meters: Double, from: Int?) {
            if (meters < (distances[node] ?: Double.MAX_VALUE)) {
                distances[node] = meters
                if (from == null) previous.remove(node) else previous[node] = from
                queue += meters to node
            }
        }
        relax(snap.fromId, snap.gapMeters + snap.offsetMeters, null)
        relax(snap.toId, snap.gapMeters + snap.lengthMeters - snap.offsetMeters, null)
        while (queue.isNotEmpty()) {
            val (meters, node) = queue.poll()!!
            if (meters > distances.getValue(node)) continue
            for ((next, length) in neighbours(node)) relax(next, meters + length, node)
        }
        return ShortestPaths(distances, previous)
    }

    /** Drops points within a few centimetres of the one before (e.g. the entry point of a runner on the street). */
    private fun withoutRepeats(points: List<LatLon>): List<LatLon> {
        val kept = ArrayList<LatLon>(points.size)
        for (p in points) {
            val previous = kept.lastOrNull()
            if (previous == null || LocalProjection(previous).distanceMeters(previous, p) > 0.05) kept += p
        }
        return kept
    }

    /**
     * Length of a path. The export only gives the path's end points, so a curved path would be
     * underestimated by the straight line between them. openrouteservice's walking time for the path
     * reflects the real length, so the longer of the two is used.
     */
    private fun edgeLengthMeters(edge: GraphEdge): Double? {
        val a = graph.nodes[edge.fromId] ?: return null
        val b = graph.nodes[edge.toId] ?: return null
        val straight = LocalProjection(a).distanceMeters(a, b)
        val fromWalkingTime = edge.weightSeconds?.let { it * ORS_WALKING_SPEED_MPS } ?: 0.0
        return max(straight, fromWalkingTime)
    }

    private fun key(a: Int, b: Int) = if (a <= b) a to b else b to a

    private companion object {
        /** How many via nodes with the closest detour lengths are compared for repeated streets. */
        const val VIA_CANDIDATES = 40
    }
}
