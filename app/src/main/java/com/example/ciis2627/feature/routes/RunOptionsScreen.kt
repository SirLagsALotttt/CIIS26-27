package com.example.ciis2627.feature.routes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ciis2627.ui.*

@Composable
fun RunOptionsScreen(mode: String, onBack: () -> Unit, onPlan: () -> Unit, onRandom: () -> Unit, onJoin: (() -> Unit)? = null, demo: Boolean = false, onDemoChange: (Boolean) -> Unit = {}) {
    Column(Modifier.fillMaxSize().background(JoyBackground).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        TextButton(onClick = onBack) { Text("← Back") }
        Text(if (mode == "solo") "Solo run" else "Group run", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, color = JoyGreen)
        Text("How would you like to run?")
        if (mode == "group" && onJoin != null && !demo) OptionCard("Join a run", "Find an existing running session", onJoin)
        OptionCard("Plan a route", "Choose your distance and follow a generated loop", onPlan)
        OptionCard("Random run", "Run freely without a predefined route", onRandom)
        HorizontalDivider()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Demo mode", fontWeight = FontWeight.Bold, color = JoyGreen)
                Text("Simulate movement instead of using GPS", style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = demo, onCheckedChange = onDemoChange)
        }
        if (demo) Text(if (mode == "group") "Demo only: no real group session or invitations. Plan a route to test voice directions." else "Plan a route to test voice directions. Random run only simulates tracking.", color = JoyGreen, style = MaterialTheme.typography.bodySmall)
    }
}
@Composable
private fun OptionCard(title: String, description: String, action: () -> Unit) {
    Surface(Modifier.fillMaxWidth().clickable(onClick = action), color = Color(0xFFE6EEE2), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = JoyGreen)
            Text(description, color = JoyGreen)
        }
    }
}
