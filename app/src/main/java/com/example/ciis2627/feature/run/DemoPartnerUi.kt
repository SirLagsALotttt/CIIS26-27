package com.example.ciis2627.feature.run

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.ciis2627.backend.JoinLeg
import com.example.ciis2627.backend.JoinMeeting
import com.example.ciis2627.backend.JoinRoute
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

/** Line colour and matching marker hue of each demo runner, by [DemoRunner.index]. */
internal val DemoRunnerColors = listOf(
    Color(0xFFE07A1F) to BitmapDescriptorFactory.HUE_ORANGE,
    Color(0xFF12A5B8) to BitmapDescriptorFactory.HUE_CYAN,
    Color(0xFFD6457A) to BitmapDescriptorFactory.HUE_ROSE,
)

internal fun demoRunnerColor(index: Int) = DemoRunnerColors[index % DemoRunnerColors.size]

private val dashed = listOf(Dash(24f), Gap(12f))

/** The line colour of a group's way: the host's, or that of its first demo runner. */
internal fun DemoPartner.legColor(leg: JoinLeg): Color {
    val runner = runnersOf(leg.members).firstOrNull()
    return if (HOST in leg.members || runner == null) HostMeetingColor else demoRunnerColor(runner.index).first
}

/** "Meeting point", numbered in the order of the meetings when there are several. */
internal fun meetingTitle(route: JoinRoute, meeting: JoinMeeting) =
    if (route.meetings.size == 1) "Meeting point" else "Meeting point ${route.meetings.indexOf(meeting) + 1}"

private fun shortName(member: String) = if (member == HOST) "You" else member.replace("Demo runner", "Runner")

/** Who meets, e.g. "You & Runner 1 + Runner 2": + joins the groups, & those already running together. */
internal fun describeMeeting(meeting: JoinMeeting) =
    meeting.legs.joinToString(" + ") { leg -> leg.members.joinToString(" & ", transform = ::shortName) }

/** The meeting points, everyone's way to them and the demo runners, for a Compose [com.google.maps.android.compose.GoogleMap]. */
@Composable
@GoogleMapComposable
fun DemoPartnerOverlay(partner: DemoPartner, showReturn: Boolean) {
    val plan = partner.shownPlan ?: return
    when (partner.stage) {
        JoinStage.Meeting, JoinStage.Choosing -> {
            val route = partner.shownRoute
            route.meetings.flatMap { it.legs }.forEach { leg ->
                Polyline(
                    points = leg.path.points.map { it.toLatLng() },
                    color = partner.legColor(leg),
                    width = if (HOST in leg.members) 11f else 9f,
                    pattern = dashed,
                )
            }
            route.meetings.forEach { meeting ->
                key(meeting) {
                    Marker(
                        state = remember { MarkerState(position = meeting.position.toLatLng()) },
                        title = meetingTitle(route, meeting),
                        snippet = describeMeeting(meeting),
                        icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_VIOLET),
                    )
                }
            }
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
    val plan = partner.shownPlan
    when (partner.stage) {
        JoinStage.Idle -> return
        JoinStage.Choosing -> Unit // see DemoPartnerOptions
        JoinStage.Planning -> Text("Finding a meeting point with ${demoRunnerName((partner.requests - 1).coerceAtLeast(0))}…", style = style)
        JoinStage.Meeting -> {
            val place = if (partner.shownRoute.meetings.size > 1) "Next meeting point" else "Meeting point"
            val you = when {
                hostRemainingMeters == null -> place
                hostRemainingMeters <= 0.0 -> "At the meeting point"
                else -> "$place · you ${hostRemainingMeters.roundToInt()} m"
            }
            // One line: "Meeting point · you 525 m · Demo runner 2 902 m", the demo runner in their map colour.
            val runners = buildAnnotatedString {
                withStyle(SpanStyle(color = HostMeetingColor)) { append(you) }
                partner.demoLegs.forEach { leg ->
                    val left = partner.remainingMeters(leg)
                    append(" · ")
                    withStyle(SpanStyle(color = partner.legColor(leg), fontWeight = FontWeight.Bold)) {
                        append(partner.runnersOf(leg.members).joinToString(" & ") { it.name })
                        append(if (left <= 0.0) " ✓" else " ${left.roundToInt()} m")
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

/**
 * The plans to choose from after accepting a demo runner while already on the way to meet others. Tapping one
 * shows it on the map; [onChoose] starts the selected one, [onDecline] keeps the current plan without them.
 */
@Composable
fun DemoPartnerOptions(partner: DemoPartner, enabled: Boolean = true, onChoose: () -> Unit, onDecline: () -> Unit) {
    if (partner.stage != JoinStage.Choosing) return
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("How should ${partner.options.first().runners.last().name} join?", style = MaterialTheme.typography.titleSmall)
        if (partner.sameOptions) {
            Text("Both give the same meeting points this time.", style = MaterialTheme.typography.bodySmall)
        }
        partner.options.forEachIndexed { i, option ->
            val selected = i == partner.selectedOption
            Surface(
                selected = selected,
                onClick = { partner.selectedOption = i },
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = Color.White,
                contentColor = Color.Black,
                border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) HostMeetingColor else Color.LightGray),
            ) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text(option.strategy.title, style = MaterialTheme.typography.titleSmall, color = if (selected) HostMeetingColor else Color.Unspecified)
                    Text(option.strategy.description, style = MaterialTheme.typography.bodySmall)
                    Text(option.route.meetings.joinToString(" → ", transform = ::describeMeeting), style = MaterialTheme.typography.bodySmall)
                    val seconds = option.seconds.roundToInt()
                    Text(
                        "All together in ${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')} min · you run ${option.hostMeters.roundToInt()} m",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onChoose, enabled = enabled, modifier = Modifier.weight(1f)) { Text("Use this route") }
            TextButton(onClick = onDecline) { Text("Don't add") }
        }
    }
}
