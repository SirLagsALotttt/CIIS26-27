package com.example.ciis2627.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.cos

class StreetPathTest {

    private val origin = LatLon(49.4170, 8.6840)

    private fun at(eastMeters: Double, northMeters: Double) = LatLon(
        origin.lat + northMeters / METERS_PER_DEGREE,
        origin.lon + eastMeters / (METERS_PER_DEGREE * cos(origin.lat * Math.PI / 180)),
    )

    private fun twoWay(vararg pairs: Pair<Int, Int>) =
        pairs.flatMap { (a, b) -> listOf(GraphEdge(a, b), GraphEdge(b, a)) }

    /**
     *  7 ── 4 ─────── 3          a square block of 200 m; dead ends 6 and 7 make 2 and 4 junctions.
     *       │         │          Node 5 is not reached by any street.
     *       1 ─────── 2 ── 6          5
     */
    private val grid = buildJunctionGrid(
        origin,
        radiusMeters = 1_000.0,
        cellSizeMeters = 100.0,
        RoutingGraph(
            nodes = mapOf(
                1 to at(0.0, 0.0), 2 to at(200.0, 0.0), 3 to at(200.0, 200.0), 4 to at(0.0, 200.0),
                5 to at(600.0, 0.0), 6 to at(300.0, 0.0), 7 to at(-100.0, 200.0),
            ),
            edges = twoWay(1 to 2, 2 to 3, 3 to 4, 4 to 1, 2 to 6, 4 to 7),
        ),
    )

    private fun assertAt(expected: LatLon, actual: LatLon) {
        val meters = LocalProjection(expected).distanceMeters(expected, actual)
        assertEquals("metres from expected point", 0.0, meters, 0.5)
    }

    private fun assertPoints(expected: List<LatLon>, actual: List<LatLon>) {
        assertEquals("number of points", expected.size, actual.size)
        expected.zip(actual).forEach { (e, a) -> assertAt(e, a) }
    }

    @Test
    fun pathToAJunctionFollowsTheShorterSideOfTheBlock() {
        // 50 m along street 1–2, heading for corner 3: via 2 is 150 + 200, via 1 and 4 is 50 + 400.
        val path = grid.pathTo(at(50.0, 0.0), PathPoint.node(3))!!

        assertEquals(350.0, path.lengthMeters, 0.5)
        assertPoints(listOf(at(50.0, 0.0), at(200.0, 0.0), at(200.0, 200.0)), path.points)
    }

    @Test
    fun pathCountsTheGapToTheStreet() {
        // 10 m north of street 1–2, so 10 m to the street, then 150 m east to corner 2.
        val path = grid.pathTo(at(50.0, 10.0), PathPoint.node(2))!!

        assertEquals(160.0, path.lengthMeters, 0.5)
        assertPoints(listOf(at(50.0, 10.0), at(50.0, 0.0), at(200.0, 0.0)), path.points)
    }

    @Test
    fun pathToAPointOnTheSameStreetRunsStraightAlongIt() {
        val path = grid.pathTo(at(50.0, 0.0), PathPoint(1, 2, 120.0))!!

        assertEquals(70.0, path.lengthMeters, 0.5)
        assertPoints(listOf(at(50.0, 0.0), at(120.0, 0.0)), path.points)
    }

    @Test
    fun pathToAPointOnAnotherStreetEntersItFromTheNearerEnd() {
        // 150 m up street 2–3 is 50 m below corner 3; from (0, 190) that is shorter via 4 and 3 than via 1 and 2.
        val path = grid.pathTo(at(0.0, 190.0), PathPoint(2, 3, 150.0))!!

        assertEquals(10.0 + 200.0 + 50.0, path.lengthMeters, 0.5)
        assertPoints(listOf(at(0.0, 190.0), at(0.0, 200.0), at(200.0, 200.0), at(200.0, 150.0)), path.points)
    }

    @Test
    fun pathBetweenEndsExactlyAtAPositionOffTheStreet() {
        val path = grid.pathBetween(at(0.0, 50.0), at(100.0, -8.0))!!

        assertEquals(50.0 + 100.0 + 8.0, path.lengthMeters, 0.5)
        assertAt(at(100.0, -8.0), path.points.last())
    }

    @Test
    fun unreachableTargetHasNoPath() {
        assertNull(grid.pathTo(at(50.0, 0.0), PathPoint.node(5)))
    }

    @Test
    fun positionAtWalksTheLengthOfThePath() {
        val path = grid.pathTo(at(50.0, 0.0), PathPoint.node(3))!!

        assertAt(at(50.0, 0.0), path.positionAt(0.0))
        assertAt(at(200.0, 0.0), path.positionAt(150.0))
        assertAt(at(200.0, 100.0), path.positionAt(250.0))
        assertAt(at(200.0, 200.0), path.positionAt(1_000.0))
    }

    @Test
    fun meetingPointPathsMeetAtTheMeetingPoint() {
        val runners = listOf(Runner("a", at(0.0, 0.0), 0.3), Runner("b", at(200.0, 200.0), 0.3))
        val meeting = grid.findMeetingPoint(runners)!!

        for (runner in runners) {
            val path = grid.pathTo(runner.position, meeting.point)!!
            assertAt(meeting.position, path.points.last())
            assertEquals(meeting.arrivalSeconds.getValue(runner.id), path.lengthMeters * runner.paceSecondsPerMeter, 0.5)
        }
    }

    @Test
    fun pathOfLengthKeepsTheShortestWayWhenItIsLongEnough() {
        val way = grid.pathOfLength(at(50.0, 0.0), PathPoint.node(3), lengthMeters = 340.0)!!

        assertNull(way.via)
        assertEquals(350.0, way.path.lengthMeters, 0.5)
    }

    @Test
    fun pathOfLengthTakesADetourOfAboutTheRequestedLength() {
        // Corner 1 to corner 2 is 200 m; 600 m is all the way round the block (1–4–3–2).
        val way = grid.pathOfLength(at(0.0, 0.0), PathPoint.node(2), lengthMeters = 600.0)!!

        assertNotNull(way.via)
        assertEquals(600.0, way.path.lengthMeters, 0.5)
        assertAt(at(0.0, 0.0), way.path.points.first())
        assertAt(at(200.0, 0.0), way.path.points.last())
        // Round the block, not 200 m there and back along the same street.
        assertPoints(listOf(at(0.0, 0.0), at(0.0, 200.0), at(200.0, 200.0), at(200.0, 0.0)), way.path.points)
    }

    @Test
    fun detourLetsTheCloserRunnerArriveWithTheOther() {
        // a is 50 m from corner 2, b is 400 m from it: a takes a longer way and both arrive together.
        val a = Runner("a", at(150.0, 0.0), 0.3)
        val b = Runner("b", at(-100.0, 200.0), 0.3)
        val meeting = grid.findMeetingPoint(listOf(a, b))!!
        val seconds = meeting.scoreSeconds

        for (runner in listOf(a, b)) {
            val way = grid.pathOfLength(runner.position, meeting.point, seconds / runner.paceSecondsPerMeter)!!
            assertAt(meeting.position, way.path.points.last())
            assertEquals(seconds, way.path.lengthMeters * runner.paceSecondsPerMeter, 30.0 * runner.paceSecondsPerMeter)
        }
    }
}
