package com.example.ciis2627

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ciis2627.data.RouteOption
import com.example.ciis2627.data.SessionResponse
import com.example.ciis2627.feature.routes.RouteScreen
import com.example.ciis2627.feature.routes.RouteViewModel
import com.example.ciis2627.feature.routes.RunButton
import com.example.ciis2627.feature.routes.RunOptionsScreen
import com.example.ciis2627.feature.routes.StartRunScreen
import com.example.ciis2627.feature.run.GuidedRunScreen
import com.example.ciis2627.feature.run.LiveRunScreen
import com.example.ciis2627.feature.sessions.CreateSessionScreen

/** Map + run flow (start map → solo/group → route → run). Shown in the Map tab of MainScreen. */
@Composable
fun JoyRunApp(vm: RouteViewModel = viewModel()) {
    var demo by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf("start") }
    var mode by remember { mutableStateOf("solo") }
    var route by remember { mutableStateOf<RouteOption?>(null) }
    var session by remember { mutableStateOf<SessionResponse?>(null) }
    fun back() { page = when(page) { "options" -> "start"; "plan" -> "options"; "create" -> if(route == null) "options" else "plan"; else -> "start" } }
    BackHandler(page != "start" && page != "live") { back() }
    when(page) {
        "start" -> StartRunScreen(vm) { demo = false; mode = it; vm.chooseMode(it); page = "options" }
        "options" -> RunOptionsScreen(mode, ::back, { page = "plan" }, { route = null; page = if(mode == "group" && !demo) "create" else "live" }, demo = demo, onDemoChange = { demo = it })
        "plan" -> RouteScreen(vm, ::back) { route = it; page = if(mode == "group" && !demo) "create" else "live" }
        "create" -> CreateSessionScreen(route, ::back, { session = it; page = if(it.status == "running") "live" else "success" })
        "live" -> {
            val finish = { page = "start"; route = null; session = null; demo = false; Unit }
            val selected = route
            if (selected != null) GuidedRunScreen(selected, demo, mode, finish)
            else LiveRunScreen(selectedRoute = null, onFinish = finish, initialDemo = demo, runMode = mode)
        }
        "success" -> Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(if(session?.status == "scheduled") "Run scheduled!" else "Session created", style = MaterialTheme.typography.headlineMedium)
            Text(route?.let { "${it.distanceKm} km" } ?: "Random run")
            if(page == "success") Text("Status: ${session?.status}")
            RunButton("Back to map", { page = "start" })
        }
    }
}
