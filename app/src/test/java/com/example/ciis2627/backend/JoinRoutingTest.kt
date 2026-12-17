package com.example.ciis2627.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos

class JoinRoutingTest {

    private val origin = LatLon(49.4170, 8.6840)

    private fun at(eastMeters: Double, northMeters: Double = 0.0) = LatLon(
        origin.lat + northMeters / METERS_PER_DEGREE,
        origin.lon + eastMeters / (METERS_PER_DEGREE * cos(origin.lat * Math.PI / 180)),
    )

    /** A main street along y = 0, x = 0 … 2000, with a 50 m side street every 100 m (so every 100 m is a junction). */
    private val grid = buildJunctionGrid(
        origin,
        radiusMeters = 3_000.0,
        cellSizeMeters = 50.0,
        RoutingGraph(
            nodes = (0..20).associateWith { at(it * 100.0) } + (0..20).associate { 100 + it to at(it * 100.0, 50.0) },
            edges = ((0 until 20).map { it to it + 1 } + (0..20).map { it to 100 + it })
                .flatMap { (a, b) -> listOf(GraphEdge(a, b), GraphEdge(b, a)) },
        ),
    )

    private fun runner(id: String, eastMeters: Double, speed: Double = 3.0) = RunnerGroup(setOf(id), at(eastMeters), speed)

    private fun assertAt(expected: LatLon, actual: LatLon) =
        assertEquals("metres from expected point", 0.0, LocalProjection(expected).distanceMeters(expected, actual), 1.0)

    /** Every leg ends at its meeting point and starts where its group met, if it is one. */
    private fun assertConnected(route: JoinRoute) {
        for ((i, meeting) in route.meetings.withIndex()) for (leg in meeting.legs) {
            assertAt(meeting.position, leg.path.points.last())
            val before = route.meetings.take(i).find { it.members == leg.members }
            if (before != null) assertAt(before.position, leg.path.points.first())
            else assertEquals("members of a group that never met", 1, leg.members.size)
        }
    }

    @Test
    fun keptMeetingPointIsACheckpointAfterWhichTheGroupRunsAtOneSpeed() {
        val current = grid.nearestNeighbourRoute(listOf(runner("host", 0.0), runner("a", 600.0)), "host")!!
        val checkpoint = current.meetings.single()
        assertAt(at(300.0), checkpoint.position)
        assertEquals(100.0, checkpoint.seconds, 0.5)

        val route = grid.keepMeetingPointRoute(current, runner("b", 1500.0), groupSpeed = 2.0, steadyRunner = "host")!!

        assertConnected(route)
        assertEquals(2, route.meetings.size)
        assertSame("the first meeting is untouched", checkpoint, route.meetings.first())
        // b runs 300 m in the first 100 s, then 900 m are closed at 2 + 3 m/s: 180 s, 360 m of them by the group.
        val last = route.meetings.last()
        assertAt(at(660.0), last.position)
        assertEquals(280.0, last.seconds, 0.5)
        val group = last.legs.first { "host" in it.members }
        assertEquals(setOf("host", "a"), group.members)
        assertEquals(2.0, group.speedMetersPerSecond, 1e-9)
        assertFalse(route.isStarted(group))
        assertTrue((route - checkpoint).isStarted(group))
    }

    @Test
    fun newcomerWhoCanBeAtTheCheckpointInTimeMeetsThere() {
        val current = grid.nearestNeighbourRoute(listOf(runner("host", 0.0), runner("a", 1200.0)), "host")!!

        val route = grid.keepMeetingPointRoute(current, runner("b", 700.0), groupSpeed = 3.0)!!

        assertConnected(route)
        assertAt(at(600.0), route.meetings.single().position)
        assertEquals(setOf("host", "a", "b"), route.meetings.single().members)
        assertEquals(200.0, route.meetings.single().seconds, 0.5)
    }

    @Test
    fun closestNeighboursMeetFirstAndThenTheGroupsMeet() {
        // Pairs: host–a (200 m apart) and b–c (400 m apart), who meet at x = 100 and x = 1400.
        val route = grid.nearestNeighbourRoute(
            listOf(runner("host", 0.0), runner("b", 1200.0), runner("a", 200.0), runner("c", 1600.0)), "host",
        )!!

        assertConnected(route)
        assertEquals(listOf(setOf("host", "a"), setOf("b", "c"), setOf("host", "a", "b", "c")), route.meetings.map { it.members })
        assertAt(at(100.0), route.meetings[0].position)
        assertAt(at(1400.0), route.meetings[1].position)
        // Together after 33.3 s and 66.7 s, 1300 m apart: the groups cross at x = 800 after 266.7 s.
        assertAt(at(800.0), route.meetings[2].position)
        assertEquals(266.7, route.meetings[2].seconds, 0.5)
    }

    @Test
    fun oddRunnerHeadsStraightForTheGroupsMeeting() {
        val route = grid.nearestNeighbourRoute(listOf(runner("host", 0.0), runner("a", 1000.0), runner("b", 1200.0)), "host")!!

        assertConnected(route)
        assertEquals(listOf(setOf("a", "b"), setOf("host", "a", "b")), route.meetings.map { it.members })
        assertEquals(1, route.legsOf("host").size)
        assertEquals(2, route.legsOf("a").size)
        assertEquals(setOf(setOf("host"), setOf("a"), setOf("b")), route.startedLegs.map { it.members }.toSet())
    }

    @Test
    fun remainingKeepsTheMeetingPointsAndShortensTheWays() {
        val current = grid.nearestNeighbourRoute(listOf(runner("host", 0.0), runner("a", 600.0)), "host")!!
        val route = grid.keepMeetingPointRoute(current, runner("b", 1500.0), groupSpeed = 3.0, steadyRunner = "host")!!

        // 50 s later everyone who has set off has run 150 m.
        val left = route.remaining({ if (route.isStarted(it)) 150.0 else 0.0 }, { it.speedMetersPerSecond })

        assertEquals(route.meetings.map { it.point }, left.meetings.map { it.point })
        assertEquals(50.0, left.meetings.first().seconds, 0.5)
        assertEquals(route.meetings.last().seconds - 50, left.meetings.last().seconds, 0.5)
        assertAt(at(150.0), left.legsOf("host").first().path.points.first())
    }

    /** Accepting the next runner while on the way to several meetings extends the last one, at random places. */
    @Test
    fun routesStayConnectedForRandomRunners() {
        val random = kotlin.random.Random(1)
        repeat(200) {
            fun any(id: String) = runner(id, random.nextDouble(0.0, 2000.0), random.nextDouble(2.0, 4.0))
            val first = grid.nearestNeighbourRoute(listOf(any("host"), any("a")), "host")!!
            val second = grid.keepMeetingPointRoute(first, any("b"), groupSpeed = 2.0, steadyRunner = "host")!!
            val third = grid.keepMeetingPointRoute(second, any("c"), groupSpeed = 2.0, steadyRunner = "host")!!
            val nearest = grid.nearestNeighbourRoute(listOf(any("host"), any("a"), any("b"), any("c")), "host")!!
            for (route in listOf(second, third, nearest)) {
                assertConnected(route)
                assertTrue("speeds", route.meetings.flatMap { it.legs }.all { it.seconds.isFinite() })
                assertAt(first.meetings.single().position, second.meetings.first().position)
            }
            assertEquals(4, third.meetings.last().members.size)
            assertEquals(4, nearest.meetings.last().members.size)
        }
    }

    @Test
    fun metersNearFindsThePlaceOnAPath() {
        val path = grid.pathBetween(at(0.0), at(500.0))!!

        assertEquals(230.0, path.metersNear(at(230.0, 8.0)), 0.5)
        assertEquals(270.0, path.after(230.0).lengthMeters, 0.5)
        assertAt(at(230.0), path.after(230.0).positionAt(0.0))
        assertAt(at(500.0), path.after(900.0).positionAt(10.0))
    }
}
