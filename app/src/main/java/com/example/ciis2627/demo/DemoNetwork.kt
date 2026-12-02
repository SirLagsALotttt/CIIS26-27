package com.example.ciis2627.demo

import com.example.ciis2627.backend.GraphEdge
import com.example.ciis2627.backend.JunctionGrid
import com.example.ciis2627.backend.LatLon
import com.example.ciis2627.backend.LocalProjection
import com.example.ciis2627.backend.METERS_PER_DEGREE
import com.example.ciis2627.backend.RoutingGraph
import com.example.ciis2627.backend.buildJunctionGrid
import kotlin.math.PI
import kotlin.math.cos

/**
 * A made-up street network for the demo, so it runs without an openrouteservice key: 5 × 4 blocks of
 * 150 m with a few missing streets, a diagonal park path and a dead end.
 */
object DemoNetwork {
    val origin = LatLon(49.4170, 8.6840)

    private const val BLOCK = 150.0
    private const val COLUMNS = 5
    private const val ROWS = 4

    private fun id(row: Int, column: Int) = row * 10 + column
    private const val DEAD_END = 99

    val nodes: Map<Int, LatLon> = buildMap {
        for (row in 0 until ROWS) for (column in 0 until COLUMNS) {
            put(id(row, column), fromMeters(column * BLOCK, row * BLOCK))
        }
        put(DEAD_END, fromMeters(4 * BLOCK + 90, 1.5 * BLOCK))
    }

    /** Each street once; the graph gets both directions. */
    val streets: List<Pair<Int, Int>> = buildList {
        for (row in 0 until ROWS) for (column in 0 until COLUMNS) {
            if (column + 1 < COLUMNS) add(id(row, column) to id(row, column + 1))
            if (row + 1 < ROWS) add(id(row, column) to id(row + 1, column))
        }
        // A park in the middle: two streets missing, one diagonal path through it.
        remove(id(1, 1) to id(1, 2))
        remove(id(1, 2) to id(2, 2))
        add(id(1, 1) to id(2, 2))
        // A river: no bridge between columns 3 and 4 on the two bottom rows.
        remove(id(0, 3) to id(0, 4))
        remove(id(1, 3) to id(1, 4))
        // A dead end.
        add(id(1, 4) to DEAD_END)
    }

    val grid: JunctionGrid = buildJunctionGrid(
        runner = fromMeters(2 * BLOCK, 1.5 * BLOCK),
        radiusMeters = 2_000.0,
        cellSizeMeters = BLOCK,
        graph = RoutingGraph(
            nodes,
            streets.flatMap { (a, b) -> listOf(GraphEdge(a, b), GraphEdge(b, a)) },
        ),
    )

    val startA: LatLon = fromMeters(20.0, 0.0)
    val startB: LatLon = fromMeters(4 * BLOCK, 3 * BLOCK - 30)

    fun fromMeters(east: Double, north: Double) = LatLon(
        origin.lat + north / METERS_PER_DEGREE,
        origin.lon + east / (METERS_PER_DEGREE * cos(origin.lat * PI / 180)),
    )

    fun toMeters(position: LatLon): Pair<Double, Double> = LocalProjection(origin).toMeters(position)
}
