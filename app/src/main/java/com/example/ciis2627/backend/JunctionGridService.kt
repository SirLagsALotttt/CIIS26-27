package com.example.ciis2627.backend

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sqrt

/** A WGS84 position. */
data class LatLon(val lat: Double, val lon: Double)

/** A street node where three or more distinct streets/paths meet. */
data class Junction(
    val id: Int,
    val position: LatLon,
    /** Number of distinct neighbouring graph nodes (3 = T-junction, 4 = crossroads, ...). */
    val degree: Int,
    /** Straight-line distance from the runner, in metres. */
    val distanceMeters: Double,
)

/** A cell in the runner-centred grid. (0, 0) is the cell the runner stands in; x grows east, y grows north. */
data class GridCell(val x: Int, val y: Int)

/**
 * Junctions around a runner, bucketed into square cells of [cellSizeMeters].
 * The runner sits in the middle of cell (0, 0).
 */
class JunctionGrid(
    val center: LatLon,
    val radiusMeters: Double,
    val cellSizeMeters: Double,
    val junctions: List<Junction>,
    /** The street network around the runner (larger than the radius), used for arrival times. */
    internal val graph: RoutingGraph,
    /** [needsRefresh] turns true once a position is closer than this to the edge of the radius. */
    private val refreshMarginMeters: Double = radiusMeters / 2,
) {
    internal val network: StreetNetwork by lazy { StreetNetwork(graph) }

    val cells: Map<GridCell, List<Junction>> = junctions.groupBy { cellOf(it.position) }

    /** The cell that [position] falls into. */
    fun cellOf(position: LatLon): GridCell {
        val (east, north) = LocalProjection(center).toMeters(position)
        return GridCell(
            floor(east / cellSizeMeters + 0.5).toInt(),
            floor(north / cellSizeMeters + 0.5).toInt(),
        )
    }

    fun junctionsIn(cell: GridCell): List<Junction> = cells[cell].orEmpty()

    /** The closest junction to [position], or null if the grid is empty. */
    fun nearestTo(position: LatLon): Junction? {
        val projection = LocalProjection(center)
        return junctions.minByOrNull { projection.distanceMeters(position, it.position) }
    }

    /**
     * True once [position] gets close to the edge of the fetched area (for a single runner: once they have
     * moved more than half the radius). Fetch a new grid then, so junctions ahead of the runner are not missing.
     */
    fun needsRefresh(position: LatLon): Boolean =
        LocalProjection(center).distanceMeters(center, position) > radiusMeters - refreshMarginMeters

    internal fun withRefreshMargin(marginMeters: Double) =
        JunctionGrid(center, radiusMeters, cellSizeMeters, junctions, graph, marginMeters)
}

class OrsException(val httpCode: Int, message: String) : IOException(message)

/**
 * Finds the junctions around a runner using the openrouteservice export endpoint, which returns the
 * routing graph (nodes + edges) inside a bounding box.
 *
 * Note: openrouteservice documents export as unavailable on the free public API in some places and as
 * limited to 10 km² per request in others. If the public API rejects it, point [baseUrl] at a
 * self-hosted instance (for example "http://10.0.2.2:8082/ors" from the emulator).
 * The old host api.openrouteservice.org was shut down on 2026-11-24 (HTTP 410); the API now lives under
 * api.heigit.org/openrouteservice, as in the Python backend.
 */
class JunctionGridService(
    private val apiKey: String,
    private val baseUrl: String = "https://api.heigit.org/openrouteservice",
    private val profile: String = "foot-walking",
    private val timeoutMillis: Int = 15_000,
) {

    /**
     * Returns the junctions within [radiusMeters] of [runner], grouped into cells of [cellSizeMeters].
     *
     * The bounding box requested from openrouteservice is padded by [paddingMeters] so junctions near the
     * edge of the radius still see all their streets (otherwise their degree would be undercounted).
     */
    suspend fun fetchJunctionGrid(
        runner: LatLon,
        radiusMeters: Double = 500.0,
        cellSizeMeters: Double = 100.0,
        paddingMeters: Double = 150.0,
    ): JunctionGrid {
        require(radiusMeters > 0) { "radiusMeters must be > 0" }
        require(cellSizeMeters > 0) { "cellSizeMeters must be > 0" }
        val halfSide = radiusMeters + paddingMeters
        val areaKm2 = (2 * halfSide / 1000) * (2 * halfSide / 1000)
        require(areaKm2 <= MAX_BBOX_AREA_KM2) {
            "Requested area is %.1f km², openrouteservice allows at most %.0f km². Use a smaller radius."
                .format(areaKm2, MAX_BBOX_AREA_KM2)
        }

        val graph = withContext(Dispatchers.IO) {
            parseGraph(postExport(boundingBox(runner, halfSide)))
        }
        return buildJunctionGrid(runner, radiusMeters, cellSizeMeters, graph)
    }

    /**
     * Junctions around a group of runners: the area centred between them, reaching [marginMeters] beyond
     * the runner furthest from the centre. [JunctionGrid.needsRefresh] turns true for a runner once they
     * have moved about half that margin further out.
     */
    suspend fun fetchJunctionGrid(
        runners: List<LatLon>,
        marginMeters: Double = 300.0,
        cellSizeMeters: Double = 100.0,
        paddingMeters: Double = 150.0,
    ): JunctionGrid {
        require(runners.isNotEmpty()) { "runners must not be empty" }
        val center = LatLon(
            (runners.minOf { it.lat } + runners.maxOf { it.lat }) / 2,
            (runners.minOf { it.lon } + runners.maxOf { it.lon }) / 2,
        )
        val projection = LocalProjection(center)
        val radius = runners.maxOf { projection.distanceMeters(center, it) } + marginMeters
        return fetchJunctionGrid(center, radius, cellSizeMeters, paddingMeters).withRefreshMargin(marginMeters / 2)
    }

    /** Body: {"bbox": [[minLon, minLat], [maxLon, maxLat]]}. */
    private fun postExport(bbox: Pair<LatLon, LatLon>): String {
        val (min, max) = bbox
        val body = JSONObject().put(
            "bbox",
            JSONArray()
                .put(JSONArray().put(min.lon).put(min.lat))
                .put(JSONArray().put(max.lon).put(max.lat)),
        ).toString()

        val connection = URL("${baseUrl.trimEnd('/')}/v2/export/$profile/json")
            .openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = timeoutMillis
            connection.readTimeout = timeoutMillis
            connection.doOutput = true
            connection.setRequestProperty("Authorization", apiKey)
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("Accept", "application/json")
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }

            val code = connection.responseCode
            if (code !in 200..299) {
                val error = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw OrsException(code, "openrouteservice export failed (HTTP $code): $error")
            }
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        /** openrouteservice's documented export limit on the standard hosted plan. */
        const val MAX_BBOX_AREA_KM2 = 10.0
    }
}

/** The routing graph as returned by the export endpoint. */
data class RoutingGraph(val nodes: Map<Int, LatLon>, val edges: List<GraphEdge>)

/** A directed street segment between two graph nodes. [weightSeconds] is openrouteservice's walking time. */
data class GraphEdge(val fromId: Int, val toId: Int, val weightSeconds: Double? = null)

/**
 * Parses {"nodes": [{"nodeId": 1, "location": [lon, lat]}], "edges": [{"fromId": 1, "toId": 2, "weight": "6.8"}]}.
 */
internal fun parseGraph(json: String): RoutingGraph {
    val root = JSONObject(json)
    val nodesJson = root.optJSONArray("nodes") ?: JSONArray()
    val edgesJson = root.optJSONArray("edges") ?: JSONArray()

    val nodes = HashMap<Int, LatLon>(nodesJson.length())
    for (i in 0 until nodesJson.length()) {
        val node = nodesJson.getJSONObject(i)
        val location = node.getJSONArray("location")
        nodes[node.getInt("nodeId")] = LatLon(lat = location.getDouble(1), lon = location.getDouble(0))
    }
    val edges = ArrayList<GraphEdge>(edgesJson.length())
    for (i in 0 until edgesJson.length()) {
        val edge = edgesJson.getJSONObject(i)
        // "weight" is sent as a string ("6.872"); optString also accepts a plain number.
        edges += GraphEdge(edge.getInt("fromId"), edge.getInt("toId"), edge.optString("weight").toDoubleOrNull())
    }
    return RoutingGraph(nodes, edges)
}

/**
 * Keeps the nodes within [radiusMeters] of [runner] that connect to 3+ distinct neighbours.
 * Edges are directed in the export (two-way streets appear twice), so neighbours are counted as a set.
 */
internal fun buildJunctionGrid(
    runner: LatLon,
    radiusMeters: Double,
    cellSizeMeters: Double,
    graph: RoutingGraph,
): JunctionGrid {
    val neighbours = HashMap<Int, MutableSet<Int>>()
    for ((from, to) in graph.edges) {
        if (from == to) continue
        neighbours.getOrPut(from) { HashSet() } += to
        neighbours.getOrPut(to) { HashSet() } += from
    }

    val projection = LocalProjection(runner)
    val junctions = neighbours.mapNotNull { (id, adjacent) ->
        val position = graph.nodes[id] ?: return@mapNotNull null
        if (adjacent.size < 3) return@mapNotNull null
        val distance = projection.distanceMeters(runner, position)
        if (distance > radiusMeters) return@mapNotNull null
        Junction(id, position, adjacent.size, distance)
    }.sortedBy { it.distanceMeters }

    return JunctionGrid(runner, radiusMeters, cellSizeMeters, junctions, graph)
}

/** Bounding box of a square with half-side [halfSideMeters] around [center]. */
internal fun boundingBox(center: LatLon, halfSideMeters: Double): Pair<LatLon, LatLon> {
    val dLat = halfSideMeters / METERS_PER_DEGREE
    val dLon = halfSideMeters / (METERS_PER_DEGREE * cos(center.lat * PI / 180))
    return LatLon(center.lat - dLat, center.lon - dLon) to LatLon(center.lat + dLat, center.lon + dLon)
}

/** Flat east/north metre coordinates around an origin. Accurate to well under 1% over a few kilometres. */
internal class LocalProjection(private val origin: LatLon) {
    private val metersPerDegreeLon = METERS_PER_DEGREE * cos(origin.lat * PI / 180)

    fun toMeters(p: LatLon): Pair<Double, Double> =
        (p.lon - origin.lon) * metersPerDegreeLon to (p.lat - origin.lat) * METERS_PER_DEGREE

    fun distanceMeters(a: LatLon, b: LatLon): Double {
        val (ax, ay) = toMeters(a)
        val (bx, by) = toMeters(b)
        val dx = ax - bx
        val dy = ay - by
        return sqrt(dx * dx + dy * dy)
    }
}

internal const val METERS_PER_DEGREE = 111_320.0
