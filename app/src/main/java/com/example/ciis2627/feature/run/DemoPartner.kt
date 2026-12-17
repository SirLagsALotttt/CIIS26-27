package com.example.ciis2627.feature.run

import android.util.Log
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.ciis2627.BuildConfig
import com.example.ciis2627.backend.GraphEdge
import com.example.ciis2627.backend.JoinLeg
import com.example.ciis2627.backend.JoinMeeting
import com.example.ciis2627.backend.JoinRoute
import com.example.ciis2627.backend.JunctionGrid
import com.example.ciis2627.backend.JunctionGridService
import com.example.ciis2627.backend.LatLon
import com.example.ciis2627.backend.LocalProjection
import com.example.ciis2627.backend.METERS_PER_DEGREE
import com.example.ciis2627.backend.RoutingGraph
import com.example.ciis2627.backend.RunnerGroup
import com.example.ciis2627.backend.StreetPath
import com.example.ciis2627.backend.arrivalTimes
import com.example.ciis2627.backend.buildJunctionGrid
import com.example.ciis2627.backend.keepMeetingPointRoute
import com.example.ciis2627.backend.nearestNeighbourRoute
import com.example.ciis2627.backend.pathBetween
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.random.Random

private const val TAG = "JoyRunJoin"

/** The host's id among the runner names in a [JoinRoute]. */
internal const val HOST = "host"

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

/** Longest wait for the real streets before a made-up street grid is used instead. */
private const val STREETS_TIMEOUT_MILLIS = 10_000L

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

/** One demo runner. */
class DemoRunner(
    /** 0 for the first demo runner to ask, 1 for the next, ...: picks their colour. */
    val index: Int,
    val name: String,
    /** Their own running speed as a share of the host's. */
    val speedFactor: Double,
)

/** A demo runner on the map: [index] as in [DemoRunner.index]. */
class RunnerMarker(val name: String, val index: Int, val position: LatLon)

internal fun demoRunnerName(index: Int) = "Demo runner ${index + 1}"

/** The ways to bring in a new runner while the host is already on the way to meet others. */
enum class JoinStrategy(val title: String, val description: String) {
    KeepMeetingPoint("Keep meeting point", "Meet as planned, then run on together at one pace"),
    NearestNeighbours("Closest runners first", "Closest neighbours meet, then the groups meet"),
}

/** How the host and the accepted demo runners get together, planned on the street network of central Bayreuth. */
class JoinPlan(
    val strategy: JoinStrategy,
    /** Everyone's meetings from the time of planning on. */
    val route: JoinRoute,
    /** All accepted demo runners, also those already running with the host; the newest one last. */
    val runners: List<DemoRunner>,
    /** From the last meeting point back to where the host left their run, to carry on together. */
    val returnPath: StreetPath,
    /** True when no street data could be loaded and a made-up street grid around the host was used. */
    val syntheticStreets: Boolean,
) {
    /** When everyone is together, in seconds after planning. */
    val seconds: Double get() = route.meetings.last().seconds

    /** How far the host runs until everyone is together. */
    val hostMeters: Double get() = route.legsOf(HOST).sumOf { it.path.lengthMeters }
}

enum class JoinStage { Idle, Planning, Choosing, Meeting, Together, Failed }

/**
 * The demo runners, who ask to join one after the other ([ask]), also while others are still on their way.
 * After the host accepts one, they spawn at a random street junction in Bayreuth and a [JoinRoute] is planned
 * for the host, them and everyone still on their way. If a meeting is already under way there is one plan for
 * each [JoinStrategy] and the host picks one ([options], [choose]). Once met they run with the host
 * ([companions]). The screens move the host.
 */
@Stable
class DemoPartner {
    var stage by mutableStateOf(JoinStage.Idle)
        private set
    var plan by mutableStateOf<JoinPlan?>(null)
        private set
    /** The plans to choose from while the stage is [JoinStage.Choosing]. */
    var options by mutableStateOf<List<JoinPlan>>(emptyList())
        private set
    /** True when all [options] have the same meetings, e.g. when the closest runners are already meeting. */
    val sameOptions: Boolean
        get() = options.map { it.route.meetings }.zipWithNext().all { (a, b) ->
            a.size == b.size && a.zip(b).all { (x, y) ->
                x.members == y.members && LocalProjection(x.position).distanceMeters(x.position, y.position) < SAME_MEETING_METERS
            }
        }
    /** Which of the [options] is shown on the map. */
    var selectedOption by mutableIntStateOf(0)
    /** The meetings of [plan] still to come. */
    private var route by mutableStateOf(NO_MEETINGS)
    /** Metres run of each leg of [route]; the host's are only known to the screens. */
    private var metersRun by mutableStateOf<Map<JoinLeg, Double>>(emptyMap())
    var error by mutableStateOf("")
        private set
    /** Demo runners who have met the host and run with them, in the order they joined. */
    var companions by mutableStateOf<List<DemoRunner>>(emptyList())
        private set
    /** How many demo runners have asked to join so far, accepted or not. */
    var requests by mutableIntStateOf(0)
        private set
    private var host by mutableStateOf<LatLon?>(null)

    /** True when another demo runner can ask to join: not all have asked and no meeting is being planned. */
    val canAsk: Boolean
        get() = requests < DEMO_RUNNER_COUNT && !holding

    /** True while a meeting is planned or chosen: everyone holds their position, since it is planned from there. */
    val holding: Boolean
        get() = stage == JoinStage.Planning || stage == JoinStage.Choosing

    /** The next demo runner asks to join; returns their name. Accepting it is [start]. */
    fun ask(): String = demoRunnerName(requests++)

    /** The plan to show: the selected option while choosing, otherwise the current one. */
    val shownPlan: JoinPlan?
        get() = if (stage == JoinStage.Choosing) options.getOrNull(selectedOption) else plan

    /** The meetings to show on the map, see [shownPlan]. */
    val shownRoute: JoinRoute
        get() = if (stage == JoinStage.Choosing) options.getOrNull(selectedOption)?.route ?: NO_MEETINGS else route

    /** The host's next meeting; null once everyone is together. */
    val hostMeeting: JoinMeeting?
        get() = route.meetings.firstOrNull { HOST in it.members }

    /** The host's way to [hostMeeting]. */
    val hostLeg: JoinLeg?
        get() = hostMeeting?.legs?.first { HOST in it.members }

    /** The ways of the demo runners (alone or in groups) to their next meeting, without the host's. */
    val demoLegs: List<JoinLeg>
        get() = shownRoute.startedLegs.filter { HOST !in it.members }

    fun runnersOf(members: Set<String>): List<DemoRunner> = shownPlan?.runners.orEmpty().filter { it.name in members }

    /** The demo runners the host meets at [meeting], for announcements: without those already running with them. */
    fun namesToMeet(meeting: JoinMeeting): String =
        runnersOf(meeting.members).filter(::isNew).joinToString(" and ") { it.name }

    private fun isNew(runner: DemoRunner) = companions.none { it.name == runner.name }

    /** Street metres the runners of [leg] still have to its meeting point. */
    fun remainingMeters(leg: JoinLeg): Double = (leg.path.lengthMeters - (metersRun[leg] ?: 0.0)).coerceAtLeast(0.0)

    private fun positionOf(leg: JoinLeg): LatLon = leg.path.positionAt(metersRun[leg] ?: 0.0)

    /** Runners who run together all run at the slowest one's speed: this share of the host's own speed. */
    val paceFactor: Double
        get() = companions.minOfOrNull { it.speedFactor } ?: 1.0

    /** Every demo runner on the map: the companions just beside the host, then those on their way. */
    val markers: List<RunnerMarker>
        get() {
            val h = host
            val together = if (h == null) emptyList() else companions.mapIndexed { i, r ->
                RunnerMarker(r.name, r.index, beside(h, i + 1))
            }
            return together + demoLegs.flatMap { leg ->
                val position = positionOf(leg)
                runnersOf(leg.members).mapIndexed { i, r -> RunnerMarker(r.name, r.index, beside(position, i)) }
            }
        }

    private fun beside(position: LatLon, place: Int) = LatLon(position.lat, position.lon + place * COMPANION_SPACING_DEGREES)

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

    /** True once everyone the host meets next has reached the meeting point. */
    val atMeetingPoint: Boolean
        get() = stage == JoinStage.Meeting && hostMeeting?.let { othersThere(it, route) } == true

    /** True when every group of [meeting] except the host's has arrived. */
    private fun othersThere(meeting: JoinMeeting, route: JoinRoute): Boolean =
        meeting.legs.all { HOST in it.members || (route.isStarted(it) && remainingMeters(it) <= 0.0) }

    /**
     * Spawns the demo runner who asked last and plans how they, the demo runners still on their way (from where
     * they are now) and a host at [host] running at [hostSpeed] m/s get together. Afterwards everyone runs back
     * to [returnTo], where the host left their run. [hostMeters] is how far the host is along [hostLeg], by
     * default the point of it closest to [host].
     *
     * With a meeting already under way the stage is then [JoinStage.Choosing], otherwise the plan starts right
     * away. False on error: a meeting already under way carries on, otherwise the stage is [JoinStage.Failed].
     */
    suspend fun start(host: LatLon, hostSpeed: Double, returnTo: LatLon = host, hostMeters: Double? = null): Boolean {
        if (holding) return false
        val previous = stage
        val speed = hostSpeed.coerceAtLeast(1.0)
        val known = if (previous == JoinStage.Meeting) plan?.runners.orEmpty() else companions
        fun speedOf(members: Set<String>) =
            speed * (known.filter { it.name in members }.minOfOrNull { it.speedFactor } ?: 1.0)
        val hostGroup = RunnerGroup(setOf(HOST) + companions.map { it.name }, host, speed * paceFactor)
        var onTheirWay = emptyList<RunnerGroup>()
        var current: JoinRoute? = null
        if (previous == JoinStage.Meeting) {
            onTheirWay = demoLegs.map { RunnerGroup(it.members, positionOf(it), speedOf(it.members)) }
            val ownLeg = hostLeg
            current = route.remaining(
                metersRun = { if (it === ownLeg) hostMeters ?: it.path.metersNear(host) else metersRun[it] ?: 0.0 },
                speedOf = { if (HOST in it.members) speedOf(it.members) else it.speedMetersPerSecond },
            )
        }
        stage = JoinStage.Planning
        this.host = host
        return try {
            val index = (requests - 1).coerceAtLeast(0)
            val newcomer = DemoRunner(index, demoRunnerName(index), Random.nextDouble(MIN_SPEED_FACTOR, MAX_SPEED_FACTOR))
            val plans = planDemoJoin(
                hostGroup, speed, returnTo, streets, onTheirWay, known, newcomer, current,
                groupSpeed = current?.let { speedOf(it.meetings.last().members) } ?: speed,
            )
            if (plans.size == 1) begin(plans.single()) else {
                options = plans
                selectedOption = 0
                stage = JoinStage.Choosing
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Meeting could not be planned", e)
            error = e.message ?: e.javaClass.simpleName
            stage = if (previous == JoinStage.Meeting || previous == JoinStage.Together) previous else JoinStage.Failed
            false
        }
    }

    /** The host picked the [selectedOption]: everyone sets off. */
    fun choose() {
        if (stage == JoinStage.Choosing) options.getOrNull(selectedOption)?.let(::begin)
    }

    /** The host wants neither of the [options]: the new runner doesn't join, the current meeting carries on. */
    fun decline() {
        if (stage != JoinStage.Choosing) return
        options = emptyList()
        stage = JoinStage.Meeting
    }

    private fun begin(plan: JoinPlan) {
        this.plan = plan
        route = plan.route
        metersRun = emptyMap()
        options = emptyList()
        stage = JoinStage.Meeting
    }

    /** Moves every demo runner [seconds] further towards their next meeting point. */
    fun advance(seconds: Double) {
        if (stage != JoinStage.Meeting) return
        metersRun = metersRun + demoLegs.associateWith {
            min((metersRun[it] ?: 0.0) + it.speedMetersPerSecond * seconds, it.path.lengthMeters)
        }
        // Demo runners who have met each other run on together, without the host.
        route = route.meetings.fold(route) { left, meeting ->
            if (HOST !in meeting.members && othersThere(meeting, left)) left - meeting else left
        }
    }

    /**
     * Everyone is at the host's meeting point: from now on those demo runners run with the host. Returns them.
     * The stage stays [JoinStage.Meeting] while there are others to meet.
     */
    fun met(): List<DemoRunner> {
        val meeting = hostMeeting
        if (stage != JoinStage.Meeting || meeting == null) return emptyList()
        val new = runnersOf(meeting.members).filter(::isNew)
        companions = companions + new
        route = route - meeting
        if (route.meetings.isEmpty()) stage = JoinStage.Together
        return new
    }

    /** Where the host is now; the [companions] run beside them. */
    fun follow(host: LatLon) {
        this.host = host
    }
}

/** Meeting points of two options closer together than this count as the same. */
private const val SAME_MEETING_METERS = 25.0

private val NO_MEETINGS = JoinRoute(emptyList())

/** Companions are drawn this far apart east of the host (about 6 m), so their markers don't hide each other. */
private const val COMPANION_SPACING_DEGREES = 0.00008

/**
 * Loads the streets of central Bayreuth, puts [newcomer] on a random junction there and plans how they, the
 * demo runners [onTheirWay] and [hostGroup] get together: one plan per [JoinStrategy] when the meetings of
 * [current] are already under way, otherwise just one, since with one group to meet both are the same.
 * Uses [loaded] streets when the host was spawned there; a host outside Bayreuth gets the demo runners
 * around their own position instead.
 */
private suspend fun planDemoJoin(
    hostGroup: RunnerGroup,
    hostSpeed: Double,
    returnTo: LatLon,
    loaded: Pair<JunctionGrid, Boolean>?,
    onTheirWay: List<RunnerGroup>,
    known: List<DemoRunner>,
    newcomer: DemoRunner,
    current: JoinRoute?,
    /** Speed of everyone who meets at the last meeting point of [current], from there on. */
    groupSpeed: Double,
): List<JoinPlan> {
    val host = hostGroup.position
    val (grid, synthetic) = loaded ?: run {
        val inBayreuth = LocalProjection(BAYREUTH_CENTER).distanceMeters(BAYREUTH_CENTER, host) <=
            SPAWN_RADIUS_METERS - MIN_START_METERS
        loadStreets(if (inBayreuth) BAYREUTH_CENTER else host, host)
    }
    return withContext(Dispatchers.Default) {
        val start = randomStarts(grid, host, hostSpeed, 1, onTheirWay.map { it.position }, Random.Default).first()
        val joining = RunnerGroup(setOf(newcomer.name), start, hostSpeed * newcomer.speedFactor)
        val routes = listOf(
            JoinStrategy.KeepMeetingPoint to current?.let { grid.keepMeetingPointRoute(it, joining, groupSpeed, HOST) },
            JoinStrategy.NearestNeighbours to grid.nearestNeighbourRoute(listOf(hostGroup) + onTheirWay + joining, HOST),
        )
        val plans = routes.mapNotNull { (strategy, route) ->
            if (route == null) return@mapNotNull null
            val back = grid.pathBetween(route.meetings.last().position, returnTo) ?: return@mapNotNull null
            JoinPlan(strategy, route, known + newcomer, back, synthetic)
        }
        if (plans.isEmpty()) error("No meeting point every runner can reach")
        plans.onEach { plan ->
            Log.i(TAG, "${plan.strategy}, synthetic=$synthetic: " + plan.route.meetings.joinToString("; ") { meeting ->
                "${meeting.position} after ${meeting.seconds.toInt()} s: " + meeting.legs.joinToString {
                    "${it.members.joinToString("+")} ${it.path.lengthMeters.toInt()} m at %.1f m/s".format(it.speedMetersPerSecond)
                }
            })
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
 * of [area]. Join requests only happen in demo runs, so without a key, when the request fails or when it
 * takes longer than [STREETS_TIMEOUT_MILLIS] a made-up grid around [host] is used instead; the screens say so.
 */
private suspend fun loadStreets(area: LatLon, host: LatLon): Pair<JunctionGrid, Boolean> {
    val key = BuildConfig.ORS_API_KEY
    if (key.isNotBlank()) {
        // In its own scope: a blocking request (e.g. a DNS lookup without a working network) can't be
        // cancelled, so on a timeout it is left to end by itself instead of being waited for.
        val request = CoroutineScope(Dispatchers.IO).async {
            JunctionGridService(key).fetchJunctionGrid(area, radiusMeters = SPAWN_RADIUS_METERS)
        }
        try {
            val grid = withTimeoutOrNull(STREETS_TIMEOUT_MILLIS) { request.await() }
            if (grid != null) return grid to false
            Log.w(TAG, "Street data took longer than $STREETS_TIMEOUT_MILLIS ms, using the demo street grid")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Street data unavailable, using the demo street grid", e)
        } finally {
            request.cancel()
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
