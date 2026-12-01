package com.example.ciis2627.feature.sessions

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.*
import com.example.ciis2627.ui.*
import com.example.ciis2627.feature.routes.RunButton
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ciis2627.data.RouteOption
import com.example.ciis2627.data.SessionResponse
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Creates either an immediate or future group session from an ORS generated route. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateSessionScreen(
    route: RouteOption?,
    onBack: () -> Unit,
    onCreated: (SessionResponse) -> Unit,
    viewModel: CreateSessionViewModel = viewModel()
) {
    val context = LocalContext.current
    val ui by viewModel.state.collectAsState()
    var title by remember(route?.id) { mutableStateOf("JoyRun group run") }
    var visibility by remember(route?.id) { mutableStateOf("friends") }
    var scheduled by remember(route?.id) { mutableStateOf(false) }
    var selectedDate by remember(route?.id) { mutableStateOf<LocalDate?>(null) }
    var selectedTime by remember(route?.id) { mutableStateOf<LocalTime?>(null) }
    var selectedFriends by remember(route?.id) { mutableStateOf(setOf<String>()) }
    var localError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(ui.created?.id) {
        ui.created?.let { result ->
            viewModel.clearCreated()
            onCreated(result)
        }
    }

    fun pickDateAndTime() {
        val date = selectedDate ?: LocalDate.now()
        DatePickerDialog(
            context, { _, year, month, day ->
                selectedDate = LocalDate.of(year, month + 1, day)
                val time = selectedTime ?: LocalTime.now().plusHours(1)
                TimePickerDialog(
                    context, { _, hour, minute ->
                        selectedTime = LocalTime.of(hour, minute)
                    }, time.hour, time.minute, true
                ).show()
            }, date.year, date.monthValue - 1, date.dayOfMonth
        ).apply {
            datePicker.minDate = System.currentTimeMillis() - 86_400_000L
        }.show()
    }

    fun submit(schedule: Boolean) {
        localError = null
        val iso = if (schedule) {
            val date = selectedDate
            val time = selectedTime
            if (date == null || time == null) { localError = "Choose a date and time first."; return }
            val chosen = LocalDateTime.of(date, time).atZone(ZoneId.systemDefault())
            if (!chosen.toInstant().isAfter(java.time.Instant.now())) { localError = "Choose a future time."; return }
            chosen.toOffsetDateTime().toString()
        } else null
        viewModel.create(route, title, visibility, iso, selectedFriends, !schedule)
    }
    Column(Modifier.fillMaxSize().background(JoyBackground).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        TextButton(onClick = onBack, enabled = !ui.saving) { Text("← Back") }
        Text("Create a session", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = JoyGreen)
        Surface(color = JoyGreen, shape = RoundedCornerShape(14.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp)) {
                Text("Selected route", color = JoyLime)
                Text(route?.let { "${it.distanceKm} km" } ?: "Random run", style = MaterialTheme.typography.headlineMedium, color = Color.White, fontWeight = FontWeight.Bold)
                Text(route?.let { "About ${it.durationMin} min" } ?: "No predefined route", color = Color.White)
                if (route?.source == "demo") Text("Demo route — not for real running", color = JoyLime)
            }
        }
        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Session name") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp))
        Text("Who can join?", fontWeight = FontWeight.Bold, color = JoyGreen)
        listOf("public" to "Public", "friends" to "Friends only", "private" to "Private").forEach { (value, label) ->
            Surface(color = if (visibility == value) Color(0xFFDCEBDD) else Color(0xFFEEF1EB), shape = RoundedCornerShape(9.dp), modifier = Modifier.fillMaxWidth().clickable { visibility = value }) {
                Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(selected = visibility == value, onClick = { visibility = value }); Text(label) }
            }
        }
        Text("Invite friends", fontWeight = FontWeight.Bold, color = JoyGreen)
        if (ui.friends.isEmpty()) { Text("No friends available yet."); TextButton(onClick = viewModel::loadFriends) { Text("Reload friends") } }
        else {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                ui.friends.forEach { friend ->
                    val selected = friend.id in selectedFriends
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { selectedFriends = if (selected) selectedFriends - friend.id else selectedFriends + friend.id }) {
                        Surface(shape = CircleShape, color = if (selected) JoyGreen else Color(0xFFDCEBDD), modifier = Modifier.size(54.dp)) { Box(contentAlignment = Alignment.Center) { Text(if (selected) "✓" else friend.name.take(1), color = if (selected) Color.White else JoyGreen) } }
                        Text(friend.name, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        (localError ?: ui.error)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        RunButton(if (ui.saving) "Saving…" else "Start now", { submit(false) }, !ui.saving)
        OutlinedButton(onClick = { scheduled = true; pickDateAndTime() }, enabled = !ui.saving, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(10.dp)) { Text("Schedule run") }
        if (scheduled && selectedDate != null && selectedTime != null) {
            Text("${selectedDate} · ${selectedTime?.format(DateTimeFormatter.ofPattern("HH:mm"))}")
            RunButton("Confirm schedule", { submit(true) }, !ui.saving)
        }
    }
}
