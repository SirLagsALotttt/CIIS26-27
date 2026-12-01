package com.example.ciis2627.feature.routes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import com.example.ciis2627.ui.JoyGreen

@Composable
fun RunButton(label: String, onClick: () -> Unit, enabled: Boolean = true) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(10.dp), colors = ButtonDefaults.buttonColors(containerColor = JoyGreen)) { Text(label, fontWeight = FontWeight.SemiBold) }
}
@Composable
fun StartRunScreen(vm: RouteViewModel, onMode: (String) -> Unit) {
    val ui by vm.state.collectAsState()
    Box(Modifier.fillMaxSize()) {
        RouteMap(ui, vm, Modifier.fillMaxSize(), showRoutes = false, bottomPadding = 155)
        Surface(Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(16.dp), shape = RoundedCornerShape(10.dp)) { Text("JOYRUN", Modifier.padding(12.dp), fontWeight = FontWeight.Bold, color = JoyGreen) }
        Column(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            RunButton("Solo Run", { onMode("solo") })
            RunButton("Group Run", { onMode("group") })
        }
    }
}
