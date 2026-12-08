package com.example.ciis2627.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.cos

class RunnerEtaTest {

    private val origin = LatLon(49.4170, 8.6840)

    /** Offsets [origin] by metres east/north. */
    private fun at(eastMeters: Double, northMeters: Double) = LatLon(
        origin.lat + northMeters / METERS_PER_DEGREE,
        origin.lon + eastMeters / (METERS_PER_DEGREE * cos(origin.lat * Math.PI / 180)),
    )

    private fun twoWay(vararg pairs: Pair<Int, Int>) =
        pairs.flatMap { (a, b) -> listOf(GraphEdge(a, b), GraphEdge(b, a)) }

    @Test
    fun speedUsesOnlyTheLastTwentySeconds() {
        val tracker = RunnerTracker()
        tracker.addFix(at(-5_000.0, 0.0), 0)            // old fix far away, must be dropped
        for (second in 30..50) tracker.addFix(at((second - 30) * 3.0, 0.0), second * 1000L)

        assertEquals(3.0, tracker.speedMetersPerSecond()!!, 0.01)
        assertEquals(at(60.0, 0.0), tracker.position)
    }

    @Test
    fun speedIsUnknownWithTooLittleHistory() {
        val tracker = RunnerTracker()
        tracker.addFix(at(0.0, 0.0), 0)
        tracker.addFix(at(10.0, 0.0), 2_000)
        assertNull(tracker.speedMetersPerSecond())
    }

    /**
     *  7 ── X ── 3        X is a junction 100 m north of the runner, but the street to it goes
     *       │    │        east to 2, north to 3 and back west: 300 m.
     *       8    │
     *  1 ── R ── 2 ── 5   R = runner, standing on the street between 1 and 2.
     *            │
     *            4
     */
    private fun graph(weightTwoToThree: Double? = null) = RoutingGraph(
        nodes = mapOf(
            1 to at(-50.0, 0.0), 2 to at(100.0, 0.0), 3 to at(100.0, 100.0), 4 to at(100.0, -100.0),
            5 to at(200.0, 0.0), 6 to at(0.0, 100.0), 7 to at(-100.0, 100.0), 8 to at(0.0, 200.0),
        ),
        edges = twoWay(1 to 2, 2 to 4, 2 to 5, 3 to 6, 6 to 7, 6 to 8) +
            listOf(GraphEdge(2, 3, weightTwoToThree), GraphEdge(3, 2, weightTwoToThree)),
    )

    @Test
    fun etaFollowsTheStreetsNotTheStraightLine() {
        val grid = buildJunctionGrid(origin, radiusMeters = 500.0, cellSizeMeters = 100.0, graph())

        val etas = grid.arrivalTimes(origin, speedMetersPerSecond = 4.0).associateBy { it.junction.id }

        assertEquals(100.0, etas.getValue(2).routeDistanceMeters, 0.5)
        assertEquals(25.0, etas.getValue(2).etaSeconds, 0.2)
        assertEquals(300.0, etas.getValue(6).routeDistanceMeters, 0.5)
        assertEquals(75.0, etas.getValue(6).etaSeconds, 0.2)
    }

    @Test
    fun usesOrsWalkingTimeWhenTheStreetIsLongerThanTheStraightLine() {
        // 144 s of walking at 5 km/h = 200 m, although 2 and 3 are only 100 m apart (a curved street).
        val grid = buildJunctionGrid(origin, 500.0, 100.0, graph(weightTwoToThree = 144.0))

        val eta = grid.arrivalTimes(origin, 4.0).single { it.junction.id == 6 }

        assertEquals(400.0, eta.routeDistanceMeters, 0.5)
    }

    @Test
    fun standingStillGivesInfiniteEta() {
        val grid = buildJunctionGrid(origin, 500.0, 100.0, graph())
        assertEquals(Double.POSITIVE_INFINITY, grid.arrivalTimes(origin, 0.0).first().etaSeconds, 0.0)
    }
}
