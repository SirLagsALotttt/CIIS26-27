package com.example.ciis2627.feature.routes

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.example.ciis2627.data.GenerateRoutesRequest
import com.example.ciis2627.data.GeoPoint
import com.example.ciis2627.data.JoyRunNetwork
import com.example.ciis2627.data.RouteOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlin.math.roundToInt

data class RouteUiState(
    val start: GeoPoint? = null,
    val distanceKm: Float = 5f,
    val runMode: String = "solo",
    val routes: List<RouteOption> = emptyList(),
    val selectedRouteId: String? = null,
    val isFindingLocation: Boolean = false,
    val isGenerating: Boolean = false,
    val error: String? = null
) {
    val selectedRoute: RouteOption?
        get() = routes.firstOrNull { it.id == selectedRouteId }
}

class RouteViewModel : ViewModel() {
    private val _state = MutableStateFlow(RouteUiState())
    val state: StateFlow<RouteUiState> = _state.asStateFlow()

    fun chooseMode(mode: String) {
        _state.value = _state.value.copy(runMode = mode)
    }

    fun setDistance(value: Float) {
        // Generated routes no longer match a changed target distance.
        _state.value = _state.value.copy(
            distanceKm = value.roundToInt().toFloat(), routes = emptyList(), selectedRouteId = null
        )
    }

    fun selectRoute(routeId: String) {
        _state.value = _state.value.copy(selectedRouteId = routeId)
    }

    @SuppressLint("MissingPermission") // Explicit permission check immediately below.
    fun locate(context: Context) {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (fine != PackageManager.PERMISSION_GRANTED && coarse != PackageManager.PERMISSION_GRANTED) {
            _state.value = _state.value.copy(error = "Enable location access to plan a route.")
            return
        }
        viewModelScope.launch {
            _state.value = _state.value.copy(isFindingLocation = true, error = null)
            try {
                val client = LocationServices.getFusedLocationProviderClient(context.applicationContext)
                val location = client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null).await()
                    ?: client.lastLocation.await()
                if (location == null) {
                    _state.value = _state.value.copy(error = "GPS location unavailable. Try again outside.")
                } else {
                    _state.value = _state.value.copy(
                        start = GeoPoint(location.latitude, location.longitude),
                        routes = emptyList(), selectedRouteId = null
                    )
                }
            } catch (exc: Exception) {
                _state.value = _state.value.copy(error = "Could not obtain GPS: ${exc.localizedMessage}")
            } finally {
                _state.value = _state.value.copy(isFindingLocation = false)
            }
        }
    }

    fun generateRoutes() {
        val start = _state.value.start
        if (start == null) {
            _state.value = _state.value.copy(error = "Get your current location first.")
            return
        }
        if (_state.value.isGenerating) return
        viewModelScope.launch {
            _state.value = _state.value.copy(isGenerating = true, error = null)
            try {
                val result = JoyRunNetwork.api.generateRoutes(
                    GenerateRoutesRequest(start, _state.value.distanceKm.toDouble(), options = 3)
                )
                if (result.routes.isEmpty()) throw IllegalStateException("No route could be generated")
                _state.value = _state.value.copy(
                    routes = result.routes, selectedRouteId = result.routes.first().id
                )
            } catch (exc: Exception) {
                _state.value = _state.value.copy(error = "Route generation failed: ${exc.localizedMessage}")
            } finally {
                _state.value = _state.value.copy(isGenerating = false)
            }
        }
    }
}
