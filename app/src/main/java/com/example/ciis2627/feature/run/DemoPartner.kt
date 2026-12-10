package com.example.ciis2627.feature.run

import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.ciis2627.BuildConfig
import com.example.ciis2627.backend.GraphEdge
import com.example.ciis2627.backend.JunctionGrid
import com.example.ciis2627.backend.JunctionGridService
import com.example.ciis2627.backend.LatLon
import com.example.ciis2627.backend.LocalProjection
import com.example.ciis2627.backend.METERS_PER_DEGREE
import com.example.ciis2627.backend.MeetingPoint
import com.example.ciis2627.backend.RoutingGraph
import com.example.ciis2627.backend.Runner
import com.example.ciis2627.backend.StreetPath
import com.example.ciis2627.backend.arrivalTimes
import com.example.ciis2627.backend.buildJunctionGrid
import com.example.ciis2627.backend.findMeetingPoint
import com.example.ciis2627.backend.pathBetween
import com.example.ciis2627.backend.pathOfLength
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.random.Random

private const val TAG = "JoyRunJoin"
private const val HOST = "host"

/** How many demo runners ask to join, one after the other. */
internal const val DEMO_RUNNER_COUNT = 3

/** Central Bayreuth: the demo runners start somewhere within [SPAWN_RADIUS_METERS] of it. */
private val BAYREUTH_CENTER = LatLon(49.9445, 11.5760)

/**
 * 1.2 km around the centre covers the inner city, and with the padding it is one openrouteservice export
 * request (2.7 × 2.7 km, under its 10 km² limit).
 */
private const val SPAWN_RADIUS_METERS = 1200.0

/** In a demo group run the host spawns at a random junction within this distance of the centre. */
private const val HOST_SPAWN_RADIUS_METERS = 600.0

/** The host's demo run goes to a random junction this far along the streets. */
private const val MIN_HOST_RUN_METERS = 1200.0
private const val MAX_HOST_RUN_METERS = 2000.0

/** A demo runner starts at least this far from the host along the streets, and this far from the others. */
private const val MIN_START_METERS = 300.0

/** Each demo runner is a little slower than the host: a random factor in this range. */
private const val MIN_SPEED_FACTOR = 0.8
private const val MAX_SPEED_FACTOR = 1.0

/** Title of the meeting point when it is a Google Navigation waypoint. */
internal const val MEETING_WAYPOINT_TITLE = "Meet demo runners"

/** Title of the via point of the host's detour, so they reach the meeting point together with the others. */
internal const val DETOUR_WAYPOINT_TITLE = "Detour to meet in time"

internal fun LatLon.toLatLng() = LatLng(lat, lon)
internal fun LatLng.toLatLon() = LatLon(latitude, longitude)

/** One demo runner: where they start and their way along the streets to the meeting point. */
class DemoRunnerPlan(
    /** 0 for the first demo runner to ask, 1 for the next, ...: picks their colour. */
    val index: Int,
    val name: String,
    val start: LatLon,
    val path: StreetPath,
    /** Their pace along [path], tuned so they arrive exactly at the meeting time. */
    val speedMetersPerSecond: Double,
    /** Their own running speed, used when the meeting is planned again. */
    val naturalSpeedMetersPerSecond: Double,
)

/** A demo runner to plan a meeting for: one still on their way, or one who just spawned. */
private class Coming(val index: Int, val name: String, val position: LatLon, val speed: Double)

/** A demo runner on the map: [index] as in [DemoRunnerPlan.index]. */
class RunnerMarker(val name: String, val index: Int, val position: LatLon)

internal fun demoRunnerName(index: Int) = "Demo runner ${index + 1}"

/** How the host and the accepted demo runners get together, planned on the street network of central Bayreuth. */
class JoinPlan(
    val meeting: MeetingPoint,
    /** The host's way from where the meeting was planned to the meeting point (a detour if they are much closer). */
    val hostPath: StreetPath,
    /** Where the host's detour turns, when [hostPath] is longer than the shortest way; null otherwise. */
    val hostVia: LatLon?,
    val runners: List<DemoRunnerPlan>,
    /** When everyone arrives at the meeting point, in seconds after planning. */
    val meetingSeconds: Double,
    /** From the meeting point back to where the host left their run, to carry on together. */
    val returnPath: StreetPath,
    /** True when no street data could be loaded and a made-up street grid around the host was used. */
    val syntheticStreets: Boolean,
)

enum class JoinStage { Idle, Planning, Meeting, Together, Failed }

/**
 * The demo runners, who ask to join one after the other ([ask]), also while others are still on their way.
 * After the host accepts one, they spawn at a random street junction in Bayreuth and one meeting is planned
 * for the host, them and everyone still on their way, with the street routing in
 * [com.example.ciis2627.backend]. Once met they run with the host ([companions]).
 * The screens move the host.
 */
@Stable
class DemoPartner {
    var stage by mutableStateOf(JoinStage.Idle)
        private set
    var plan by mutableStateOf<JoinPlan?>(null)
        private set
    /** Where each demo runner is now, in the order of [JoinPlan.runners]. */
    var positions by mutableStateOf<List<LatLon>>(emptyList())
        private set
    var error by mutableStateOf("")
        private set
    private var metersRun by mutableStateOf<List<Double>>(emptyList())
    /** Demo runners who have met the host and run with them, in the order they joined. */
    var companions by mutableStateOf<List<DemoRunnerPlan>>(emptyList())
        private set
    /** How many demo runners have asked to join so far, accepted or not. */
    var requests by mutableIntStateOf(0)
        private set
    private var host by mutableStateOf<LatLon?>(null)

    /** True when another demo runner can ask to join: not all have asked and no meeting is being planned. */
    val canAsk: Boolean
        get() = requests < DEMO_RUNNER_COUNT && stage != JoinStage.Planning

    /** The next demo runner asks to join; returns their name. Accepting it is [start]. */
    fun ask(): String = demoRunnerName(requests++)

    /** Every demo runner on the map: the companions just beside the host, then those on their way. */
    val markers: List<RunnerMarker>
        get() {
            val h = host
            val together = if (h == null) emptyList() else companions.mapIndexed { i, r ->
                RunnerMarker(r.name, r.index, LatLon(h.lat, h.lon + (i + 1) * COMPANION_SPACING_DEGREES))
            }
            val onTheirWay = stage == JoinStage.Meeting || stage == JoinStage.Planning
            val coming = if (!onTheirWay) emptyList() else plan?.runners.orEmpty().mapIndexedNotNull { i, r ->
                positions.getOrNull(i)?.let { RunnerMarker(r.name, r.index, it) }
            }
            return together + coming
        }
    /** The streets loaded by [spawnHost], reused to plan the meeting. */
    private var streets: Pair<JunctionGrid, Boolean>? = null

    /**
     * Spawns the host at a random street junction in Bayreuth and returns their run: the way along the
     * streets to another random junction 1.2–2 km away.
     */
    suspend fun spawnHost(): StreetPath {
        val loaded = streets ?: loadStreets(BAYREUTH_CENTER, BAYREUTH_CENTER).also { streets = it }
        return withContext(Dispatchers.Default) { randomHostRun(loaded.first, Random.Default) }.also {
            Log.i(TAG, "Host spawned at ${it.points.first()}, run of ${it.lengthMeters.toInt()} m, synthetic=${loaded.second}")
        }
    }

    /** Street metres each demo runner still has to the meeting point. */
    val remainingMeters: List<Double>
        get() = plan?.runners?.mapIndexed { i, r ->
            (r.path.lengthMeters - metersRun.getOrElse(i) { 0.0 }).coerceAtLeast(0.0)
        }.orEmpty()

    /** True once every demo runner has reached the meeting point. */
    val atMeetingPoint: Boolean
        get() = stage == JoinStage.Meeting && plan != null && remainingMeters.all { it <= 0.0 }

    /**
     * Spawns the demo runner who asked last and plans one meeting for them, the demo runners still on their
     * way (from where they are now) and a host at [host] running at [hostSpeed] m/s. Afterwards everyone
     * runs back to [returnTo], where the host left their run. Null on error: a meeting already under way
     * carries on, otherwise the stage is [JoinStage.Failed].
     */
    suspend fun start(host: LatLon, hostSpeed: Double, returnTo: LatLon = host): JoinPlan? {
        if (stage == JoinStage.Planning) return null
        val previous = stage
        val onTheirWay = if (previous != JoinStage.Meeting) emptyList() else plan?.runners.orEmpty().mapIndexed { i, r ->
            Coming(r.index, r.name, positions.getOrElse(i) { r.start }, r.naturalSpeedMetersPerSecond)
        }
        stage = JoinStage.Planning
        this.host = host
        return try {
            planDemoJoin(host, hostSpeed.coerceAtLeast(1.0), returnTo, streets, onTheirWay, newIndex = (requests - 1).coerceAtLeast(0)).also {
                plan = it
                positions = it.runners.map { r -> r.start }
                metersRun = it.runners.map { 0.0 }
                stage = JoinStage.Meeting
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Meeting could not be planned", e)
            error = e.message ?: e.javaClass.simpleName
            stage = if (previous == JoinStage.Meeting || previous == JoinStage.Together) previous else JoinStage.Failed
            null
        }
    }

    /** Moves every demo runner [seconds] further towards the meeting point. */
    fun advance(seconds: Double) {
        val p = plan ?: return
        if (stage != JoinStage.Meeting) return
        metersRun = p.runners.mapIndexed { i, r ->
            min(metersRun.getOrElse(i) { 0.0 } + r.speedMetersPerSecond * seconds, r.path.lengthMeters)
        }
        positions = p.runners.mapIndexed { i, r -> r.path.positionAt(metersRun[i]) }
    }

    /** Everyone is at the meeting point: from now on the demo runners of [plan] run with the host. */
    fun met() {
        val p = plan ?: return
        if (stage == JoinStage.Meeting) {
            stage = JoinStage.Together
            companions = companions + p.runners
            positions = emptyList()
        }
    }

    /** Where the host is now; the [companions] run beside them. */
    fun follow(host: LatLon) {
        this.host = host
    }
}

/** Companions are drawn this far apart east of the host (about 6 m), so their markers don't hide each other. */
private const val COMPANION_SPACING_DEGREES = 0.00008

/**
 * Loads the streets of central Bayreuth, puts demo runner [newIndex] on a random junction there and finds
 * where they, the demo runners [onTheirWay] and the host meet soonest, and the way there for each of them.
 * Uses [loaded] streets when the host was spawned there; a host outside Bayreuth gets the demo runners
 * around their own position instead.
 */
private suspend fun planDemoJoin(
    host: LatLon,
    hostSpeed: Double,
    returnTo: LatLon,
    loaded: Pair<JunctionGrid, Boolean>?,
    onTheirWay: List<Coming>,
    newIndex: Int,
): JoinPlan {
    val (grid, synthetic) = loaded ?: run {
        val inBayreuth = LocalProjection(BAYREUTH_CENTER).distanceMeters(BAYREUTH_CENTER, host) <=
            SPAWN_RADIUS_METERS - MIN_START_METERS
        loadStreets(if (inBayreuth) BAYREUTH_CENTER else host, host)
    }
    return withContext(Dispatchers.Default) {
        val random = Random.Default
        val spawned = randomStarts(grid, host, hostSpeed, 1, onTheirWay.map { it.position }, random).map { start ->
            Coming(newIndex, demoRunnerName(newIndex), start, hostSpeed * random.nextDouble(MIN_SPEED_FACTOR, MAX_SPEED_FACTOR))
        }
        val runners = onTheirWay + spawned
        val meeting = grid.findMeetingPoint(
            listOf(Runner(HOST, host, 1 / hostSpeed)) + runners.map { Runner(it.name, it.position, 1 / it.speed) },
        ) ?: error("No meeting point every runner can reach")
        // Everyone arrives when the last runner does: whoever is much closer gets a longer way (a detour
        // through a via point) of about their speed × that time, so nobody waits long at the meeting point.
        val meetingSeconds = meeting.scoreSeconds
        val hostWay = grid.pathOfLength(host, meeting.point, hostSpeed * meetingSeconds)
            ?: error("No street route from you to the meeting point")
        JoinPlan(
            meeting = meeting,
            hostPath = hostWay.path,
            hostVia = hostWay.via,
            runners = runners.map { runner ->
                val way = grid.pathOfLength(runner.position, meeting.point, runner.speed * meetingSeconds)
                    ?: error("No street route for ${runner.name}")
                DemoRunnerPlan(
                    index = runner.index,
                    name = runner.name,
                    start = runner.position,
                    path = way.path,
                    // The detour is only about the right length: the demo runner's pace absorbs the rest.
                    speedMetersPerSecond = if (meetingSeconds > 0) way.path.lengthMeters / meetingSeconds else runner.speed,
                    naturalSpeedMetersPerSecond = runner.speed,
                )
            },
            meetingSeconds = meetingSeconds,
            returnPath = grid.pathBetween(meeting.position, returnTo) ?: error("No street route back to your run"),
            syntheticStreets = synthetic,
        ).also { plan ->
            Log.i(TAG, "Meeting at ${meeting.position} after ${meetingSeconds.toInt()} s: " +
                "host ${plan.hostPath.lengthMeters.toInt()} m" + (if (plan.hostVia != null) " (detour)" else "") +
                ", " + plan.runners.joinToString {
                    "${it.name} ${it.path.lengthMeters.toInt()} m at %.1f m/s".format(it.speedMetersPerSecond)
                } + ", synthetic=$synthetic")
        }
    }
}

/** A random junction near the centre of [grid] and the street way from it to a random junction further away. */
private fun randomHostRun(grid: JunctionGrid, random: Random): StreetPath {
    val starts = grid.junctions.filter { it.distanceMeters <= HOST_SPAWN_RADIUS_METERS }.shuffled(random)
    for (start in starts.take(20)) {
        val end = grid.arrivalTimes(start.position, 1.0)
            .filter { it.routeDistanceMeters in MIN_HOST_RUN_METERS..MAX_HOST_RUN_METERS }
            .randomOrNull(random) ?: continue
        val run = grid.pathBetween(start.position, end.junction.position) ?: continue
        if (run.points.size >= 2) return run
    }
    error("No street run found for you in Bayreuth")
}

/**
 * [count] random junctions the host can reach along the streets, each at least [MIN_START_METERS]
 * from the host (along the streets) and, where possible, from each other and from the demo runners at
 * [others] (straight line).
 */
private fun randomStarts(
    grid: JunctionGrid,
    host: LatLon,
    hostSpeed: Double,
    count: Int,
    others: List<LatLon>,
    random: Random,
): List<LatLon> {
    val candidates = grid.arrivalTimes(host, hostSpeed)
        .filter { it.routeDistanceMeters >= MIN_START_METERS }
        .map { it.junction.position }
        .shuffled(random)
    if (candidates.isEmpty()) error("No street junction in reach to start the demo runners from")
    val projection = LocalProjection(host)
    val picked = mutableListOf<LatLon>()
    for (c in candidates) {
        if (picked.size == count) break
        if ((others + picked).all { projection.distanceMeters(it, c) >= MIN_START_METERS }) picked += c
    }
    // Few junctions (small made-up grid): fill up without the spacing rule.
    for (c in candidates) {
        if (picked.size == count) break
        if (c !in picked) picked += c
    }
    return picked
}

/**
 * The street network from openrouteservice (ORS_API_KEY in local.properties) within [SPAWN_RADIUS_METERS]
 * of [area]. Join requests only happen in demo runs, so without a key or when the request fails a made-up
 * grid around [host] is used instead; the screens say so.
 */
private suspend fun loadStreets(area: LatLon, host: LatLon): Pair<JunctionGrid, Boolean> {
    val key = BuildConfig.ORS_API_KEY
    if (key.isNotBlank()) {
        try {
            return JunctionGridService(key).fetchJunctionGrid(area, radiusMeters = SPAWN_RADIUS_METERS) to false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Street data unavailable, using the demo street grid", e)
        }
    } else {
        Log.w(TAG, "ORS_API_KEY is not set, using the demo street grid")
    }
    return withContext(Dispatchers.Default) { demoStreetGrid(host) } to true
}

/**
 * Made-up streets around [center]: 12 × 12 blocks of 120 m, with a park (two missing streets and a diagonal
 * path) so the ways to the meeting point aren't just straight lines. NOT real streets.
 */
private fun demoStreetGrid(center: LatLon): JunctionGrid {
    val block = 120.0
    val range = -6..6
    fun id(x: Int, y: Int) = (x + 50) * 100 + (y + 50)
    fun at(east: Double, north: Double) = LatLon(
        center.lat + north / METERS_PER_DEGREE,
        center.lon + east / (METERS_PER_DEGREE * cos(center.lat * PI / 180)),
    )
    // Shifted so a host in the centre stands on a street between two junctions.
    val nodes = buildMap {
        for (x in range) for (y in range) put(id(x, y), at(x * block + 40, y * block))
    }
    val park = setOf(id(1, 1) to id(2, 1), id(1, 1) to id(1, 2))
    val streets = buildList {
        for (x in range) for (y in range) {
            if (x < range.last) add(id(x, y) to id(x + 1, y))
            if (y < range.last) add(id(x, y) to id(x, y + 1))
        }
        removeAll(park)
        add(id(1, 1) to id(2, 2))
    }
    val graph = RoutingGraph(nodes, streets.flatMap { (a, b) -> listOf(GraphEdge(a, b), GraphEdge(b, a)) })
    return buildJunctionGrid(center, radiusMeters = 800.0, cellSizeMeters = block, graph = graph)
}
