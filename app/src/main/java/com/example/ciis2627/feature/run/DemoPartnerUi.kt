package com.example.ciis2627.feature.run

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.Dash
import com.google.android.gms.maps.model.Gap
import com.google.maps.android.compose.GoogleMapComposable
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polyline
import kotlin.math.roundToInt

/** The host's way to the meeting point and back to the run. */
internal val HostMeetingColor = Color(0xFF7B3FE4)

/** Line colour and matching marker hue of each demo runner, by [DemoRunnerPlan.index]. */
internal val DemoRunnerColors = listOf(
    Color(0xFFE07A1F) to BitmapDescriptorFactory.HUE_ORANGE,
    Color(0xFF12A5B8) to BitmapDescriptorFactory.HUE_CYAN,
    Color(0xFFD6457A) to BitmapDescriptorFactory.HUE_ROSE,
)

internal fun demoRunnerColor(index: Int) = DemoRunnerColors[index % DemoRunnerColors.size]

private val dashed = listOf(Dash(24f), Gap(12f))

/** Meeting point, everyone's way to it and the demo runners, for a Compose [com.google.maps.android.compose.GoogleMap]. */
@Composable
@GoogleMapComposable
fun DemoPartnerOverlay(partner: DemoPartner, showReturn: Boolean) {
    val plan = partner.plan ?: return
    when (partner.stage) {
        JoinStage.Meeting -> {
            Polyline(points = plan.hostPath.points.map { it.toLatLng() }, color = HostMeetingColor, width = 11f, pattern = dashed)
            plan.runners.forEach { runner ->
                Polyline(points = runner.path.points.map { it.toLatLng() }, color = demoRunnerColor(runner.index).first, width = 9f, pattern = dashed)
            }
            val meeting = remember(plan) { MarkerState(position = plan.meeting.position.toLatLng()) }
            Marker(
                state = meeting,
                title = "Meeting point",
                snippet = "${plan.runners.joinToString { it.name }} joins you here",
                icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_VIOLET),
            )
        }
        JoinStage.Together -> if (showReturn) {
            Polyline(points = plan.returnPath.points.map { it.toLatLng() }, color = HostMeetingColor, width = 11f, pattern = dashed)
        }
        else -> Unit
    }
    partner.markers.forEach { runner ->
        key(runner.index) {
            val marker = remember { MarkerState(position = runner.position.toLatLng()) }
            SideEffect { marker.position = runner.position.toLatLng() }
            Marker(
                state = marker,
                title = runner.name,
                icon = BitmapDescriptorFactory.defaultMarker(demoRunnerColor(runner.index).second),
                zIndex = 1f,
            )
        }
    }
}

/**
 * A line about the accepted demo runners. [hostRemainingMeters] is the host's street distance left to
 * the meeting point, or null when another router (Google Navigation) guides the host.
 */
@Composable
fun DemoPartnerStatus(partner: DemoPartner, hostRemainingMeters: Double?) {
    val style = MaterialTheme.typography.bodySmall
    val plan = partner.plan
    when (partner.stage) {
        JoinStage.Idle -> return
        JoinStage.Planning -> Text("Finding a meeting point with ${demoRunnerName((partner.requests - 1).coerceAtLeast(0))}…", style = style)
        JoinStage.Meeting -> {
            val you = when {
                hostRemainingMeters == null -> "Meeting point"
                hostRemainingMeters <= 0.0 -> "At the meeting point"
                else -> "Meeting point · you ${hostRemainingMeters.roundToInt()} m"
            }
            // One line: "Meeting point · you 525 m · Demo runner 2 902 m", the demo runner in their map colour.
            val runners = buildAnnotatedString {
                withStyle(SpanStyle(color = HostMeetingColor)) { append(you) }
                plan?.runners.orEmpty().zip(partner.remainingMeters).forEach { (runner, left) ->
                    append(" · ")
                    withStyle(SpanStyle(color = demoRunnerColor(runner.index).first, fontWeight = FontWeight.Bold)) {
                        append(runner.name + if (left <= 0.0) " ✓" else " ${left.roundToInt()} m")
                    }
                }
            }
            Text(runners, style = style)
        }
        JoinStage.Together -> Text(
            partner.companions.size.let { "Running together with $it demo runner${if (it == 1) "" else "s"}" },
            style = style,
            color = HostMeetingColor,
        )
        JoinStage.Failed -> Text("Meeting not planned: ${partner.error}", style = style, color = MaterialTheme.colorScheme.error)
    }
    if (plan?.syntheticStreets == true) {
        Text("Demo street grid, not real streets (no street data: set ORS_API_KEY)", style = style)
    }
}
