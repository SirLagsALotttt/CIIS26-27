package com.example.ciis2627.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import kotlin.math.cos

class MeetingPointTest {

    private val origin = LatLon(49.4170, 8.6840)

    private fun at(eastMeters: Double, northMeters: Double) = LatLon(
        origin.lat + northMeters / METERS_PER_DEGREE,
        origin.lon + eastMeters / (METERS_PER_DEGREE * cos(origin.lat * Math.PI / 180)),
    )

    private fun twoWay(vararg pairs: Pair<Int, Int>) =
        pairs.flatMap { (a, b) -> listOf(GraphEdge(a, b), GraphEdge(b, a)) }

    /**
     *            21        31
     *            │         │
     *  1 ─────── 2 ─────── 3 ─────── 4      main street along y = 0, x = -100 … 500
     *            │         │
     *            22        32               junctions 2 (x = 100) and 3 (x = 300)
     */
    private val grid = buildJunctionGrid(
        origin,
        radiusMeters = 1_000.0,
        cellSizeMeters = 100.0,
        RoutingGraph(
            nodes = mapOf(
                1 to at(-100.0, 0.0), 2 to at(100.0, 0.0), 3 to at(300.0, 0.0), 4 to at(500.0, 0.0),
                21 to at(100.0, 100.0), 22 to at(100.0, -100.0), 31 to at(300.0, 100.0), 32 to at(300.0, -100.0),
            ),
            edges = twoWay(1 to 2, 2 to 3, 3 to 4, 2 to 21, 2 to 22, 3 to 31, 3 to 32),
        ),
    )

    private fun assertAt(expected: LatLon, actual: LatLon) {
        val meters = LocalProjection(expected).distanceMeters(expected, actual)
        assertEquals("metres from expected point", 0.0, meters, 0.5)
    }

    @Test
    fun equalPacesMeetHalfwayBetweenTheJunctions() {
        val runners = listOf(Runner("a", at(0.0, 0.0), 0.3), Runner("b", at(400.0, 0.0), 0.3))

        val meeting = grid.findMeetingPoint(runners)!!

        // Junctions 2 and 3 both score 90 s; the arrival lines cross in the middle of the path between them.
        assertAt(at(200.0, 0.0), meeting.position)
        assertEquals(60.0, meeting.scoreSeconds, 0.1)
        assertEquals(60.0, meeting.arrivalSeconds.getValue("a"), 0.1)
        assertEquals(60.0, meeting.arrivalSeconds.getValue("b"), 0.1)
    }

    @Test
    fun slowerRunnerHasLessToRun() {
        // b runs 10:00 min/km: junction 3 wins (score 90 s), then the lines cross 33.3 m west of it.
        val runners = listOf(Runner("a", at(0.0, 0.0), 0.3), Runner("b", at(400.0, 0.0), 0.6))

        val meeting = grid.findMeetingPoint(runners)!!

        assertAt(at(266.67, 0.0), meeting.position)
        assertEquals(80.0, meeting.arrivalSeconds.getValue("a"), 0.1)
        assertEquals(80.0, meeting.arrivalSeconds.getValue("b"), 0.1)
    }

    @Test
    fun onlySwitchesWhenTheNewPointIsMoreThanTheThresholdBetter() {
        val selector = MeetingPointSelector(switchThresholdSeconds = 30.0)

        val first = selector.update(grid, listOf(Runner("a", at(0.0, 0.0), 0.3), Runner("b", at(400.0, 0.0), 0.3)))!!
        assertAt(at(200.0, 0.0), first.position)

        // b moves 40 m closer: the best point would now score 54 s instead of 60 s, only 6 s better, so keep it.
        val second = selector.update(grid, listOf(Runner("a", at(0.0, 0.0), 0.3), Runner("b", at(360.0, 0.0), 0.3)))!!
        assertEquals(first.point, second.point)
        assertEquals(60.0, second.scoreSeconds, 0.1) // re-scored with the live positions

        // a runs past it: the old point now scores 48 s, the new one 16.5 s, so switch.
        val third = selector.update(grid, listOf(Runner("a", at(250.0, 0.0), 0.3), Runner("b", at(360.0, 0.0), 0.3)))!!
        assertAt(at(305.0, 0.0), third.position)
        assertEquals(16.5, third.scoreSeconds, 0.1)
        assertSame(third, selector.current)
    }
}
