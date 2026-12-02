package com.example.ciis2627.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JunctionGridTest {

    private val runner = LatLon(49.4170, 8.6840)

    /** Offsets [runner] by metres east/north. */
    private fun at(eastMeters: Double, northMeters: Double) = LatLon(
        runner.lat + northMeters / 111_320.0,
        runner.lon + eastMeters / (111_320.0 * kotlin.math.cos(runner.lat * Math.PI / 180)),
    )

    /** Adds both directions, like the export does for two-way streets. */
    private fun twoWay(vararg pairs: Pair<Int, Int>) =
        pairs.flatMap { (a, b) -> listOf(GraphEdge(a, b), GraphEdge(b, a)) }

    @Test
    fun findsCrossroadsAndTJunctionsButNotBendsOrDeadEnds() {
        val graph = RoutingGraph(
            nodes = mapOf(
                1 to at(0.0, 0.0),     // crossroads: 2, 3, 4, 5
                2 to at(100.0, 0.0),   // T-junction: 1, 6, 7
                3 to at(-100.0, 0.0),  // dead end
                4 to at(0.0, 100.0),   // bend: 1, 8
                5 to at(0.0, -100.0),  // dead end
                6 to at(100.0, 100.0),
                7 to at(100.0, -100.0),
                8 to at(50.0, 150.0),
            ),
            edges = twoWay(1 to 2, 1 to 3, 1 to 4, 1 to 5, 2 to 6, 2 to 7, 4 to 8),
        )

        val grid = buildJunctionGrid(runner, radiusMeters = 500.0, cellSizeMeters = 100.0, graph)

        assertEquals(listOf(1, 2), grid.junctions.map { it.id })
        assertEquals(4, grid.junctions[0].degree)
        assertEquals(3, grid.junctions[1].degree)
        assertEquals(GridCell(0, 0), grid.cellOf(grid.junctions[0].position))
        assertEquals(GridCell(1, 0), grid.cellOf(grid.junctions[1].position))
        assertEquals(2, grid.nearestTo(at(90.0, 10.0))?.id)
    }

    @Test
    fun dropsJunctionsOutsideRadiusAndCountsOneWayEdgesOnce() {
        val graph = RoutingGraph(
            nodes = mapOf(
                1 to at(400.0, 0.0), 2 to at(450.0, 0.0), 3 to at(400.0, 50.0), 4 to at(400.0, -50.0),
                10 to at(0.0, 0.0), 11 to at(50.0, 0.0), 12 to at(0.0, 50.0), 13 to at(0.0, -50.0),
            ),
            edges = twoWay(1 to 2, 1 to 3, 1 to 4) + listOf(10 to 11, 12 to 10, 10 to 13, 11 to 10).map { (a, b) -> GraphEdge(a, b) },
        )

        val grid = buildJunctionGrid(runner, radiusMeters = 300.0, cellSizeMeters = 100.0, graph)

        assertEquals(listOf(10), grid.junctions.map { it.id })
        assertEquals(3, grid.junctions.single().degree)
    }

    @Test
    fun boundingBoxIsCenteredOnRunner() {
        val (min, max) = boundingBox(runner, 500.0)
        assertTrue(min.lat < runner.lat && runner.lat < max.lat)
        assertTrue(min.lon < runner.lon && runner.lon < max.lon)
        assertEquals(runner.lat, (min.lat + max.lat) / 2, 1e-9)
    }
}
