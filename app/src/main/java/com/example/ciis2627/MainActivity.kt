package com.example.ciis2627

import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.Slider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.example.ciis2627.backend.MeetingPointSelector
import com.example.ciis2627.backend.Runner
import com.example.ciis2627.backend.arrivalTimes
import com.example.ciis2627.backend.findMeetingPoint
import com.example.ciis2627.demo.DemoNetwork
import com.example.ciis2627.demo.NetworkView
import com.example.ciis2627.screens.MainScreen
import com.example.ciis2627.theme.JoyRunTheme
import com.google.android.material.slider.Slider
import kotlin.math.roundToInt

/**
 * Demo of the meeting point algorithm on a made-up street network: drag runner A or B, change their pace,
 * and watch the meeting point. It only moves when a new point is more than 30 s better.
 */

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            JoyRunTheme {
                MainScreen()
            }
        }
    }
}

//class MainActivity : AppCompatActivity() {
//
//    private val grid = DemoNetwork.grid
//    private val selector = MeetingPointSelector(switchThresholdSeconds = SWITCH_THRESHOLD_SECONDS)
//
//    private val positions = mutableListOf(DemoNetwork.startA, DemoNetwork.startB)
//    /** Seconds per km for each runner. */
//    private val paces = mutableListOf(300f, 420f)
//
//    private lateinit var networkView: NetworkView
//    private lateinit var result: TextView
//    private lateinit var paceLabels: List<TextView>
//
//    override fun onCreate(savedInstanceState: Bundle?) {
//        super.onCreate(savedInstanceState)
//        enableEdgeToEdge()
//        setContentView(R.layout.activity_main)
//        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
//            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
//            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
//            insets
//        }
//
//        networkView = findViewById(R.id.network)
//        result = findViewById(R.id.result)
//        paceLabels = listOf(findViewById(R.id.pace_a_label), findViewById(R.id.pace_b_label))
//        paceLabels.forEachIndexed { i, label -> label.setTextColor(networkView.runnerColors[i]) }
//
//        networkView.onRunnerMoved = { index, position ->
//            positions[index] = position
//            recompute()
//        }
//        listOf<Slider>(findViewById(R.id.pace_a), findViewById(R.id.pace_b)).forEachIndexed { index, slider ->
//            slider.value = paces[index]
//            slider.setLabelFormatter { formatPace(it) }
//            slider.addOnChangeListener { _, value, _ ->
//                paces[index] = value
//                recompute()
//            }
//        }
//        findViewById<Button>(R.id.reset).setOnClickListener {
//            positions[0] = DemoNetwork.startA
//            positions[1] = DemoNetwork.startB
//            selector.reset()
//            recompute()
//        }
//
//        recompute()
//    }
//
//    private fun recompute() {
//        val runners = positions.mapIndexed { i, p -> Runner(('A' + i).toString(), p, paces[i] / 1000.0) }
//
//        val bestNow = grid.findMeetingPoint(runners)
//        val chosen = selector.update(grid, runners)
//
//        // Score(n) = arrival time of the last runner, shown next to every junction.
//        val perRunner = runners.map { r ->
//            grid.arrivalTimes(r.position, 1 / r.paceSecondsPerMeter).associate { it.junction.id to it.etaSeconds }
//        }
//        val labels = grid.junctions.associate { junction ->
//            junction.id to formatTime(perRunner.maxOf { it[junction.id] ?: Double.POSITIVE_INFINITY })
//        }
//
//        networkView.setState(
//            runners = positions.toList(),
//            chosen = chosen?.position,
//            bestNow = bestNow?.position?.takeIf { it != chosen?.position },
//            junctionLabels = labels,
//        )
//        paceLabels.forEachIndexed { i, label -> label.text = getString(R.string.pace_label, 'A' + i, formatPace(paces[i])) }
//
//        result.text = if (chosen == null) {
//            getString(R.string.no_meeting_point)
//        } else buildString {
//            append(getString(R.string.meeting_point_line, formatTime(chosen.scoreSeconds)))
//            append('\n')
//            append(chosen.arrivalSeconds.entries.joinToString("   ") { (id, t) -> "$id ${formatTime(t)}" })
//            if (bestNow != null && bestNow.point != chosen.point) {
//                append('\n')
//                append(
//                    getString(
//                        R.string.best_now_line,
//                        formatTime(bestNow.scoreSeconds),
//                        formatTime(chosen.scoreSeconds - bestNow.scoreSeconds),
//                        SWITCH_THRESHOLD_SECONDS.roundToInt(),
//                    )
//                )
//            }
//        }
//    }
//
//    private fun formatTime(seconds: Double): String {
//        if (!seconds.isFinite()) return "–"
//        val total = seconds.roundToInt()
//        return "%d:%02d".format(total / 60, total % 60)
//    }
//
//    private fun formatPace(secondsPerKm: Float) = formatTime(secondsPerKm.toDouble()) + " /km"
//
//    private companion object {
//        const val SWITCH_THRESHOLD_SECONDS = 30.0
//    }
//}
