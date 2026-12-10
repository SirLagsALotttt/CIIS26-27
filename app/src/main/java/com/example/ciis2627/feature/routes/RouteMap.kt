package com.example.ciis2627.feature.routes

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.*
import com.google.maps.android.compose.*
import com.example.ciis2627.BuildConfig
import com.example.ciis2627.ui.JoyGreen

// Android 17+: apps targeting SDK 37 need this runtime permission to reach a backend on the
// local network or the emulator host (10.0.2.2). Only declared in debug builds (src/debug/AndroidManifest.xml).
private const val LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"

@Composable
fun RouteMap(ui: RouteUiState, vm: RouteViewModel, modifier: Modifier = Modifier, showRoutes: Boolean = true, bottomPadding: Int = 180) {
    val context = LocalContext.current
    val camera = rememberCameraPositionState { position = CameraPosition.fromLatLngZoom(LatLng(49.9456, 11.5713), 12f) }
    var loaded by remember { mutableStateOf(false) }
    fun permitted() = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION).any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    fun needsLocalNetwork() = BuildConfig.DEBUG && Build.VERSION.SDK_INT >= 37 &&
            ContextCompat.checkSelfPermission(context, LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (permitted()) vm.locate(context) }
    LaunchedEffect(Unit) {
        val missing = mutableListOf<String>()
        if (ui.start == null && !permitted()) missing += listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (needsLocalNetwork()) missing += LOCAL_NETWORK
        if (missing.isNotEmpty()) permission.launch(missing.toTypedArray())
        else if (ui.start == null) vm.locate(context)
    }
    LaunchedEffect(loaded, ui.start, ui.routes, showRoutes) {
        if (loaded) {
            val points = if (showRoutes) ui.routes.flatMap { it.points } else emptyList()
            if (points.isNotEmpty()) {
                val bounds = LatLngBounds.builder().apply { points.forEach { include(LatLng(it.lat, it.lng)) } }.build()
                camera.animate(CameraUpdateFactory.newLatLngBounds(bounds, 65))
            } else ui.start?.let { camera.animate(CameraUpdateFactory.newLatLngZoom(LatLng(it.lat, it.lng), 15f)) }
        }
    }
    Box(modifier) {
        GoogleMap(modifier = Modifier.fillMaxSize(), cameraPositionState = camera, onMapLoaded = { loaded = true }, contentPadding = PaddingValues(top = 65.dp, bottom = bottomPadding.dp), uiSettings = MapUiSettings(zoomControlsEnabled = false, mapToolbarEnabled = false)) {
            ui.start?.let { p -> Marker(state = remember(p) { MarkerState(position = LatLng(p.lat, p.lng)) }, title = "Start / finish") }
            if (showRoutes) ui.routes.forEachIndexed { index, route ->
                val selected = route.id == ui.selectedRouteId
                Polyline(points = route.points.map { LatLng(it.lat, it.lng) }, color = listOf(JoyGreen, Color(0xFF477AC8), Color(0xFFCB646C))[index % 3], width = if (selected) 15f else 8f, clickable = true, zIndex = if (selected) 2f else 1f, onClick = { vm.selectRoute(route.id) })
            }
        }
        if (ui.start == null && !ui.isFindingLocation) {
            Surface(Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(16.dp)) {
                TextButton(onClick = { if (permitted()) vm.locate(context) else permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }) { Text("Locate me") }
            }
        }
    }
}