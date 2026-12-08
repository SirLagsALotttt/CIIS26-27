package com.example.ciis2627.feature.routes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ciis2627.data.RouteOption
import com.example.ciis2627.ui.*

@Composable
fun RouteScreen(vm: RouteViewModel, onBack: () -> Unit, onSelected: (RouteOption) -> Unit) {
    val ui by vm.state.collectAsState()
    val context = LocalContext.current
    Box(Modifier.fillMaxSize()) {
        RouteMap(ui, vm, Modifier.fillMaxSize(), bottomPadding = 245)
        Surface(Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(16.dp), shape = RoundedCornerShape(10.dp)) { TextButton(onClick = onBack) { Text("← Back") } }
        Column(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(color = JoyGreen, shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Distance", color = Color.White, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f)); Text("${ui.distanceKm.toInt()} km", color = Color.White)
                    }
                    Slider(value = ui.distanceKm, onValueChange = vm::setDistance, valueRange = 2f..20f, steps = 17, enabled = !ui.isGenerating && !ui.isFindingLocation, colors = SliderDefaults.colors(thumbColor = JoyLime, activeTrackColor = JoyLime, inactiveTrackColor = Color.White.copy(alpha = .3f)))
                    ui.selectedRoute?.let { Text("Selected: ${it.distanceKm} km · ${it.durationMin} min", color = Color.White) }
                    if (ui.routes.isNotEmpty()) Text("Tap a colored route to select it.", color = Color.White)
                    if (ui.routes.any { it.source == "demo" }) Text("Demo paths — not for real running", color = JoyLime)
                    ui.error?.let { Text(it, color = Color.White) }
                }
            }
            if (ui.start == null) RunButton(if (ui.isFindingLocation) "Finding location…" else "Get current location", { vm.locate(context) }, !ui.isFindingLocation)
            else RunButton(if (ui.isGenerating) "Generating routes…" else if (ui.routes.isEmpty()) "Generate routes" else "Regenerate routes", vm::generateRoutes, !ui.isGenerating && !ui.isFindingLocation)
            RunButton(if (ui.runMode == "group") "Continue" else "Start Running", { ui.selectedRoute?.let(onSelected) }, ui.selectedRoute != null && !ui.isGenerating)
        }
    }
}
