package com.example.ciis2627.feature.run

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.location.Location
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.PolylineOptions
import com.example.ciis2627.feature.voice.*
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentContainerView
import android.view.View
import androidx.core.view.doOnAttach
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.ciis2627.data.RouteOption
import com.example.ciis2627.ui.*
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.libraries.navigation.*
import androidx.compose.ui.graphics.toArgb
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.Dash
import com.google.android.gms.maps.model.Gap
import com.google.android.gms.maps.model.MarkerOptions
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

private tailrec fun host(context: Context): FragmentActivity? = when (context) {
    is FragmentActivity -> context
    is ContextWrapper -> if (context.baseContext === context) null else host(context.baseContext)
    else -> null
}

// Sample the ORS loop by cumulative distance, not by raw vertex count.
// Google recalculates a pedestrian route through these ordered stops.
private fun stops(route: RouteOption): List<Waypoint> {
    val points = route.points
    if (points.size < 2) return emptyList()
    val cumulative = DoubleArray(points.size)
    for (i in 1 until points.size) {
        val a = points[i - 1]; val b = points[i]; val d = FloatArray(1)
        Location.distanceBetween(a.lat, a.lng, b.lat, b.lng, d)
        cumulative[i] = cumulative[i - 1] + d[0]
    }
    val total = cumulative.last()
    if (total < 100) return emptyList()
    val indices = (1..5).map { n -> cumulative.indexOfFirst { it >= total * n / 6 } }
        .filter { it in 1 until points.lastIndex }.distinct() + points.lastIndex
    return indices.map { points[it] }.fold(mutableListOf<com.example.ciis2627.data.GeoPoint>()) { list, p ->
        if (list.lastOrNull() != p) list.add(p)
        list
    }.mapIndexed { i, p -> Waypoint.builder().setLatLng(p.lat, p.lng).setTitle(if (i == indices.lastIndex) "Finish" else "Route point ${i + 1}").build() }
}

@Composable
private fun GoogleGuidanceMap(activity: FragmentActivity, active: Boolean, route: RouteOption, partner: DemoPartner,
                              modifier: Modifier = Modifier, onAttached: () -> Unit) {
    val manager = activity.supportFragmentManager
    val id = remember { View.generateViewId() }
    val fragment = remember { NavigationFragment.newInstance() }
    val latestAttached by rememberUpdatedState(onAttached)
    var map by remember { mutableStateOf<GoogleMap?>(null) }
    var preview by remember { mutableStateOf<com.google.android.gms.maps.model.Polyline?>(null) }
    var disposed by remember { mutableStateOf(false) }
    AndroidView(factory = { ctx ->
        FragmentContainerView(ctx).apply {
            this.id = id
            doOnAttach {
                // Run after the view has joined the Activity's hierarchy.
                post {
                    if (!disposed && isAttachedToWindow && !fragment.isAdded && !manager.isStateSaved) {
                        manager.beginTransaction().add(id, fragment).commitNow()
                        latestAttached()
                        fragment.getMapAsync { if (!disposed) map = it }
                    }
                }
            }
        }
    }, modifier = modifier)
    DisposableEffect(fragment) {
        onDispose {
            disposed = true
            if (fragment.isAdded && !manager.isDestroyed) {
                manager.beginTransaction().remove(fragment).commitNowAllowingStateLoss()
            }
        }
    }
    LaunchedEffect(map, active, route.id) {
        val googleMap = map ?: return@LaunchedEffect
        if (active) {
            fragment.setNavigationUiEnabled(true)
            googleMap.followMyLocation(GoogleMap.CameraPerspective.TOP_DOWN_NORTH_UP)
            preview?.remove(); preview = null
        } else {
            fragment.setNavigationUiEnabled(false)
            val points = route.points.map { LatLng(it.lat, it.lng) }
            if (points.isNotEmpty()) {
                preview?.remove()
                preview = googleMap.addPolyline(PolylineOptions().addAll(points).color(android.graphics.Color.rgb(18,63,49)).width(10f))
                googleMap.moveCamera(CameraUpdateFactory.newLatLngZoom(points.first(), 13f))
            }
        }
    }
    // Accepted demo runners: everyone's street way to the meeting point, the meeting point and the demo runners.
    val overlays = remember { mutableListOf<() -> Unit>() }
    val runnerMarkers = remember { mutableMapOf<Int, com.google.android.gms.maps.model.Marker>() } // by DemoRunner.index
    var previewing by remember { mutableStateOf(false) }
    LaunchedEffect(map, partner.shownRoute, partner.stage) {
        val googleMap = map ?: return@LaunchedEffect
        overlays.forEach { it() }; overlays.clear()
        val joinRoute = partner.shownRoute
        // While choosing how a new runner joins, show the whole option instead of following the host.
        if (partner.stage == JoinStage.Choosing) {
            delay(100) // the map gets its new size next to the options first
            val bounds = LatLngBounds.builder()
            joinRoute.meetings.flatMap { it.legs }.flatMap { it.path.points }.forEach { bounds.include(it.toLatLng()) }
            googleMap.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds.build(), 60))
            previewing = true
        } else if (previewing) {
            googleMap.followMyLocation(GoogleMap.CameraPerspective.TOP_DOWN_NORTH_UP)
            previewing = false
        }
        if (partner.stage != JoinStage.Meeting && partner.stage != JoinStage.Choosing) return@LaunchedEffect
        val dashed = listOf(Dash(24f), Gap(12f))
        for (leg in joinRoute.meetings.flatMap { it.legs }) {
            val line = googleMap.addPolyline(PolylineOptions().addAll(leg.path.points.map { it.toLatLng() })
                .color(partner.legColor(leg).toArgb()).width(11f).pattern(dashed).zIndex(2f))
            overlays += { line.remove() }
        }
        for (meeting in joinRoute.meetings) {
            googleMap.addMarker(MarkerOptions().position(meeting.position.toLatLng())
                .title(meetingTitle(joinRoute, meeting)).snippet(describeMeeting(meeting))
                .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_VIOLET)))?.let { overlays += { it.remove() } }
        }
    }
    val runners = partner.markers
    LaunchedEffect(map, runners) {
        val googleMap = map ?: return@LaunchedEffect
        (runnerMarkers.keys - runners.map { it.index }.toSet()).forEach { runnerMarkers.remove(it)?.remove() }
        for (runner in runners) {
            val marker = runnerMarkers[runner.index]
            if (marker != null) marker.setPosition(runner.position.toLatLng())
            else googleMap.addMarker(MarkerOptions().position(runner.position.toLatLng()).zIndex(3f)
                .title(runner.name)
                .icon(BitmapDescriptorFactory.defaultMarker(demoRunnerColor(runner.index).second)))?.let { runnerMarkers[runner.index] = it }
        }
    }
    DisposableEffect(Unit) { onDispose { overlays.forEach { it() }; overlays.clear(); runnerMarkers.values.forEach { it.remove() }; runnerMarkers.clear() } }
}

private fun setNativeAudio(nav: Navigator?, enabled: Boolean) {
    nav?.setAudioGuidanceSettings(AudioGuidanceSettings.builder()
        .setGuidanceMode(if (enabled) AudioGuidanceSettings.GuidanceMode.VOICE_ALERTS_AND_GUIDANCE else AudioGuidanceSettings.GuidanceMode.SILENT)
        .setBluetoothAudioEnabled(true).setVibrationEnabled(false).build())
}

@Composable
fun GuidedRunScreen(route: RouteOption, demo: Boolean, runMode: String, onFinish: () -> Unit) {
    val context = LocalContext.current
    val activity = host(context)
    fun hasLocation() = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    var permitted by remember { mutableStateOf(hasLocation()) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permitted = hasLocation() }
    fun requestLocation() = permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    var navigator by remember { mutableStateOf<Navigator?>(null) }
    var status by remember { mutableStateOf("Preparing Google navigation…") }
    var ready by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var finished by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var accumulated by remember { mutableLongStateOf(0L) }
    var startedAt by remember { mutableLongStateOf(0L) }
    var distance by remember { mutableDoubleStateOf(0.0) }
    var last by remember { mutableStateOf<Location?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var singleDestinationTest by remember { mutableStateOf(false) }
    val voice = remember { VoiceAssistant(context) }
    var feedRegistered by remember { mutableStateOf(false) }
    var lastFeed by remember { mutableLongStateOf(0L) }
    var feedCount by remember { mutableIntStateOf(0) }
    var lastProgressAt by remember { mutableLongStateOf(0L) }
    var progressDistance by remember { mutableDoubleStateOf(0.0) }
    var feedSignature by remember { mutableStateOf("") }
    var feedStalled by remember { mutableStateOf(false) }
    var lastMovement by remember { mutableLongStateOf(0L) }
    var nativeFallback by remember { mutableStateOf(true) }
    var nativeTest by remember { mutableStateOf(true) }
    var fragmentAttached by remember { mutableStateOf(false) }
    var rawUpdates by remember { mutableIntStateOf(0) }
    var cueText by remember { mutableStateOf("") }
    var stepKey by remember { mutableStateOf("") }
    var phase by remember { mutableIntStateOf(0) }
    var leg by remember { mutableIntStateOf(0) }
    var lastKm by remember { mutableIntStateOf(0) }
    var demoJoin by remember { mutableStateOf(false) }
    // The demo runners ask one after the other: the first after 20 s, each next one 15–35 s after you
    // accepted or dismissed the previous one, also while you are still on your way to meet someone.
    var demoAsking by remember { mutableStateOf("") }
    var nextAskAt by remember { mutableLongStateOf(20_000L) }
    fun askAgainLater() { nextAskAt = elapsed + kotlin.random.Random.nextLong(15_000L, 35_000L) }
    // Accepted demo runners: the meeting point becomes Google's next destination, before the remaining stops.
    val partner = remember { DemoPartner() }
    val scope = rememberCoroutineScope()
    var hostAtMeeting by remember { mutableStateOf(false) }
    var meetingIsLastStop by remember { mutableStateOf(false) }
    var reroutes by remember { mutableIntStateOf(0) } // keeps voice cue ids unique after routing via the meeting point
    var locationUpdates by remember { mutableIntStateOf(0) }
    var startupUpdates by remember { mutableIntStateOf(0) }
    DisposableEffect(voice) { onDispose { voice.close() } }
    LaunchedEffect(running, muted, nativeFallback) {
        voice.pause(!running); voice.mute(muted || nativeFallback)
    }
    LaunchedEffect(distance, running) {
        val km = (distance / 1000).toInt()
        if (running && km > lastKm) {
            lastKm = km
            voice.announce("km-$km", "You have completed $km ${if(km == 1) "kilometer" else "kilometers"}.", 40)
        }
    }
    LaunchedEffect(elapsed, running) {
        if (demo && runMode == "group" && running && !finished && !demoJoin && elapsed >= nextAskAt && partner.canAsk) {
            demoAsking = partner.ask(); demoJoin = true
            voice.announce("demo-join-$demoAsking", "$demoAsking in Bayreuth would like to join your run.", 60)
        }
    }
    // Fall back to native guidance if the preview data feed or TTS is unavailable.
    LaunchedEffect(ready, running, muted, feedRegistered, nativeTest) {
        if (!ready || !running) return@LaunchedEffect
        while (running) {
            val now = SystemClock.elapsedRealtime()
            feedStalled = now - lastFeed > 8000 ||
                    (now - lastProgressAt > 10000 && distance - progressDistance > 25.0)
            val fallback = nativeTest || !feedRegistered || !voice.ready || feedStalled || feedCount == 0
            if (feedStalled) {
                cueText = "Waiting for fresh navigation instructions…"
                voice.clearNavigation()
            }
            if (fallback != nativeFallback) {
                nativeFallback = fallback; phase = 0; voice.mute(muted || fallback)
                setNativeAudio(navigator, fallback && !muted)
            }
            delay(500)
        }
    }
    fun startClock() { if (!running) { voice.pause(false); last = null; startedAt = SystemClock.elapsedRealtime(); running = true } }
    fun stopClock() { voice.pause(true); if (running) { accumulated += SystemClock.elapsedRealtime() - startedAt; elapsed = accumulated; running = false; last = null } }
    fun finish() { stopClock(); navigator?.stopGuidance(); if (demo) navigator?.simulator?.unsetUserLocation(); finished = true; status = "Run complete" }
    fun resetFeed() {
        voice.clearNavigation(); stepKey = ""; phase = 0; feedSignature = ""
        lastFeed = SystemClock.elapsedRealtime(); lastMovement = lastFeed; lastProgressAt = lastFeed; progressDistance = distance
    }
    /** Moves the simulated host along the current Google route; with companions at the slowest one's pace. */
    fun simulate(nav: Navigator) {
        nav.simulator.simulateLocationsAlongExistingRoute(SimulationOptions().speedMultiplier(2f * partner.paceFactor.toFloat()))
    }
    /** Sends Google guidance to the host's next meeting point first, then on to the stops not reached yet. */
    fun routeViaMeeting() {
        val nav = navigator ?: return
        val next = partner.hostMeeting ?: return
        val names = partner.namesToMeet(next)
        val meeting = next.position
        val rest = stops(route).let { if (singleDestinationTest) it.take(1) else it }.drop(leg)
        val waypoint = Waypoint.builder().setLatLng(meeting.lat, meeting.lon).setTitle(MEETING_WAYPOINT_TITLE).build()
        // Much closer than the demo runners: a detour through a via point, so everyone arrives together.
        val detour = partner.hostLeg?.via?.let { Waypoint.builder().setLatLng(it.lat, it.lon).setTitle(DETOUR_WAYPOINT_TITLE).build() }
        meetingIsLastStop = rest.isEmpty()
        reroutes++
        if (demo) nav.simulator.pause()
        nav.setDestinations(listOfNotNull(detour, waypoint) + rest, RoutingOptions().travelMode(RoutingOptions.TravelMode.WALKING)) { description ->
            activity?.runOnUiThread {
                if (finished) return@runOnUiThread
                resetFeed()
                if (description.routeStatus == Navigator.RouteStatus.OK) {
                    nav.startGuidance()
                    if (demo && running) simulate(nav)
                    voice.announce("demo-meet-$reroutes", "Meeting point set. Follow the guidance to meet $names.", 70)
                } else {
                    android.util.Log.w("JoyRunNav", "Route to meeting point failed: ${description.routeStatus}")
                    if (demo && running) nav.simulator.resume()
                    voice.announce("demo-meet-failed-$reroutes", "Google could not route to the meeting point.", 60)
                }
            }
        }
    }
    /** Everyone is at the meeting point: on to the next one, or carry on with the run together. */
    fun continueTogether() {
        val names = partner.met().joinToString(" and ") { it.name }
        hostAtMeeting = false
        partner.hostMeeting?.let {
            // Only a checkpoint: run on together to the others first.
            voice.announce("demo-met-$names", "You have met $names. Run on together to meet ${partner.namesToMeet(it)}.", 80)
            routeViaMeeting()
            return
        }
        voice.announce("demo-met-$names", "You have met $names. Continue your run together.", 80)
        val nav = navigator ?: return
        if (meetingIsLastStop) { finish(); return }
        reroutes++
        resetFeed()
        nav.continueToNextDestination()
        nav.startGuidance()
        if (demo) simulate(nav)
    }
    /** The host carries on to the meeting point they were already heading to. */
    fun resumeToMeeting() {
        resetFeed()
        if (demo && running && !hostAtMeeting) navigator?.simulator?.resume()
    }
    // Moves the demo runners while the run is going; meets the host once everyone is at the meeting point.
    LaunchedEffect(partner.stage, running) {
        while (running && (partner.stage == JoinStage.Meeting || partner.stage == JoinStage.Together)) {
            last?.let { partner.follow(com.example.ciis2627.backend.LatLon(it.latitude, it.longitude)) }
            if (partner.stage == JoinStage.Meeting) {
                partner.advance(0.5)
                if (hostAtMeeting && partner.atMeetingPoint) continueTogether()
            }
            delay(500)
        }
    }
    LaunchedEffect(Unit) { if (!permitted) requestLocation() }
    LaunchedEffect(attempt, permitted, fragmentAttached, status) {
        val stage = status
        if (permitted && fragmentAttached && !ready && !finished && stage in listOf("Preparing Google navigation…", "Connecting to Google Navigator…", "Setting simulated start location…", "Calculating Google walking route…")) {
            delay(25000)
            if (!ready && !finished && status == stage) {
                status = if (stage == "Calculating Google walking route…") "Google route request timed out" else "Google Navigator initialization timed out"
                android.util.Log.w("JoyRunNav", status)
            }
        }
    }
    LaunchedEffect(running) { while (running) { elapsed = accumulated + SystemClock.elapsedRealtime() - startedAt; delay(250) } }
    DisposableEffect(activity, permitted, fragmentAttached, route.id, attempt) {
        var disposed = false
        var owned: Navigator? = null
        var arrival: Navigator.ArrivalListener? = null
        var provider: RoadSnappedLocationProvider? = null
        var listener: RoadSnappedLocationProvider.LocationListener? = null
        var registered = false
        val handler = Handler(Looper.getMainLooper())
        if (activity != null && permitted && fragmentAttached) {
            status = "Preparing Google navigation…"
            val navListener = object : NavigationApi.NavigatorListener {
                override fun onNavigatorReady(nav: Navigator) {
                    if (disposed) return
                    owned = nav; navigator = nav
                    status = "Google Navigator ready — setting up route…"
                    android.util.Log.i("JoyRunNav", "onNavigatorReady")
                    try {
                        val waypoints = stops(route).let { if (singleDestinationTest) it.take(1) else it }
                        if (waypoints.isEmpty()) { status = "Route has insufficient geometry"; return }
                        // Fresh Navigator: do not stop or clear before requesting the first route.
                        NavigationUpdateService.receiver = receiver@{ info ->
                            if (disposed || !running) return@receiver
                            feedCount++
                            android.util.Log.d("JoyRunNav", "Google feed #$feedCount state=${info.navState}")
                            val step = info.currentStep
                            val meters = info.distanceToCurrentStepMeters
                            val text = step?.fullInstructionText?.takeIf { it.isNotBlank() }
                            if (step == null || meters == null || meters < 0 || text == null) {
                                cueText = "Waiting for navigation instructions…"
                                voice.navigationBusy(true); voice.clearNavigation(); return@receiver
                            }
                            val now = SystemClock.elapsedRealtime()
                            lastFeed = now
                            val key = "$leg/$reroutes:${step.stepNumber}:$text"
                            if (info.routeChanged) { voice.clearNavigation(); stepKey = ""; phase = 0 }
                            val signature = "$key:$meters"
                            if (signature != feedSignature) {
                                feedSignature = signature
                                lastProgressAt = now
                                progressDistance = distance
                                feedStalled = false
                            }
                            android.util.Log.d("JoyRunNav", "feed=$feedCount step=${step.stepNumber} remaining=$meters m traveled=${distance.toInt()} m gps=$locationUpdates")
                            // Always refresh the display, even when speech is muted or native fallback is active.
                            if (!feedStalled) cueText = "$meters m · $text"
                            if (key != stepKey) { voice.clearNavigation(); stepKey = key; phase = 0 }
                            voice.navigationBusy(meters <= 80 || (info.timeToCurrentStepSeconds ?: Int.MAX_VALUE) <= 20)
                            if (nativeFallback || muted || !voice.ready || feedStalled) return@receiver
                            // One cue per maneuver, only when close enough.
                            if (phase == 0 && (meters <= 45 || (info.timeToCurrentStepSeconds ?: Int.MAX_VALUE) <= 10)) {
                                phase = 1
                                val message = if (meters <= 12) text else "In $meters meters, $text"
                                voice.announce("$key-turn", message, 100, 8000)
                            }
                        }
                        registered = try { nav.registerServiceForNavUpdates(activity.packageName, NavigationUpdateService::class.java.name, 1) } catch (e: Exception) { android.util.Log.e("JoyRunNav", "Optional voice feed unavailable", e); false }
                        feedRegistered = registered
                        android.util.Log.i("JoyRunNav", "Google turn-by-turn service registered=$registered")
                        var requested = false
                        fun calculate() {
                            if (disposed || requested || finished) return
                            requested = true
                            status = "Calculating Google walking route…"
                            android.util.Log.i("JoyRunNav", "Requesting ${waypoints.size} walking waypoints; demo=$demo")
                            try {
                                nav.setDestinations(waypoints, RoutingOptions().travelMode(RoutingOptions.TravelMode.WALKING).locationTimeoutMs(15000L)) { description ->
                                    val result = description.routeStatus
                                    activity.runOnUiThread {
                                        if (!disposed && !finished) {
                                            android.util.Log.i("JoyRunNav", "Route result: $result")
                                            if (result == Navigator.RouteStatus.OK) {
                                                try {
                                                    lastFeed = SystemClock.elapsedRealtime(); lastMovement = lastFeed; lastProgressAt = lastFeed; progressDistance = distance; feedSignature = ""; feedStalled = false
                                                    nativeFallback = true // Start with working native voice; custom speech is opt-in after feed arrives.
                                                    setNativeAudio(nav, nativeFallback && !muted)
                                                    ready = true
                                                    startClock(); voice.navigationBusy(true)
                                                    // Google official sample: simulate the calculated route, then start guidance.
                                                    if (demo) nav.simulator.simulateLocationsAlongExistingRoute(SimulationOptions().speedMultiplier(8f))
                                                    nav.startGuidance()
                                                    status = if (demo) "Google route · simulation requested" else "Google walking guidance active"
                                                    android.util.Log.i("JoyRunNav", "Google guidance started; demo=$demo")
                                                } catch (e: Exception) {
                                                    android.util.Log.e("JoyRunNav", "Guidance startup failed", e)
                                                    stopClock(); ready = false; status = "Guidance failed: ${e.message}"
                                                }
                                            } else status = "Google route failed: $result"
                                        }
                                    }
                                }
                            } catch (e: Exception) {
                                android.util.Log.e("JoyRunNav", "Route request failed", e)
                                status = "Google route failed: ${e.message}"
                            }
                        }
                        fun handleLocation(location: Location) {
                            if (disposed || finished) return
                            startupUpdates++

                            if (running) {
                                locationUpdates++
                                val previous = last
                                if (previous != null) {
                                    val d = previous.distanceTo(location).toDouble()
                                    if (d in 0.0..100.0) { distance += d; if (d > 1.0) lastMovement = SystemClock.elapsedRealtime() }
                                }
                                last = Location(location)
                            }
                        }
                        val locationListener = object : RoadSnappedLocationProvider.LocationListener {
                            override fun onLocationChanged(location: Location) { activity.runOnUiThread { handleLocation(location) } }
                            override fun onRawLocationUpdate(location: Location) { activity.runOnUiThread { if (!disposed) { rawUpdates++;  } } }
                        }
                        listener = locationListener
                        try {
                            provider = NavigationApi.getRoadSnappedLocationProvider(activity.application)
                            provider?.addLocationListener(locationListener)
                        } catch (e: Exception) { android.util.Log.e("JoyRunNav", "Location tracking registration failed", e) }
                        val arrivalListener = Navigator.ArrivalListener { event ->
                            activity.runOnUiThread {
                                if (!disposed && !finished && running) {
                                    if (event.waypoint?.title == MEETING_WAYPOINT_TITLE) {
                                        // Wait here until the demo runners arrive too (see the partner loop below).
                                        if (demo) nav.simulator.pause()
                                        hostAtMeeting = true
                                        voice.announce("demo-at-meeting", "You are at the meeting point.", 70)
                                    }
                                    else if (event.waypoint?.title == DETOUR_WAYPOINT_TITLE) {
                                        // Via point of the detour to the meeting point: carry on without counting a stop.
                                        stepKey = ""; phase = 0; voice.clearNavigation()
                                        feedSignature = ""; lastProgressAt = SystemClock.elapsedRealtime(); progressDistance = distance
                                        nav.continueToNextDestination()
                                        nav.startGuidance()
                                        if (demo) simulate(nav)
                                    }
                                    else if (event.isFinalDestination) finish()
                                    else {
                                        leg++; stepKey = ""; phase = 0; voice.clearNavigation()
                                        if (demo) nav.simulator.pause()
                                        feedSignature = ""; lastProgressAt = SystemClock.elapsedRealtime(); progressDistance = distance
                                        nav.continueToNextDestination()
                                        nav.startGuidance()
                                        if (demo) simulate(nav)
                                    }
                                }
                            }
                        }
                        arrival = arrivalListener
                        nav.addArrivalListener(arrivalListener)
                        // Seed the navigation engine with the selected start only in demo mode.
                        // Real runs continue to use the actual device location.
                        if (demo) {
                            val start = route.points.first()
                            status = "Setting simulated start location…"
                            nav.simulator.setUserLocation(LatLng(start.lat, start.lng))
                            android.util.Log.i("JoyRunNav", "Simulated start set; singleDestinationTest=$singleDestinationTest")
                            handler.postDelayed({ calculate() }, 1500L)
                        } else {
                            handler.post { calculate() }
                        }

                    } catch (e: Exception) {
                        android.util.Log.e("JoyRunNav", "Navigation setup failed", e)
                        status = "Navigation setup failed: ${e.message}"
                    }
                }
                override fun onError(errorCode: Int) {
                    if (disposed) return
                    val reason = "See Google Navigation SDK Logcat for details"
                    status = "Google initialization failed ($errorCode): $reason"
                    android.util.Log.e("JoyRunNav", status)
                }
            }
            fun connectNavigator() {
                if (disposed || finished || activity.isFinishing || activity.isDestroyed) return
                status = "Connecting to Google Navigator…"
                android.util.Log.i("JoyRunNav", "Calling getNavigator; SDK=${NavigationApi.getNavSDKVersion()}")
                try {
                    NavigationApi.getNavigator(activity, navListener)
                } catch (e: Exception) {
                    status = "getNavigator failed: ${e.message}"
                    android.util.Log.e("JoyRunNav", "getNavigator failed", e)
                }
            }
            // The working VoiceWalk app uses getNavigator directly; it handles terms.
            handler.post { connectNavigator() }
        }
        onDispose {
            disposed = true
            handler.removeCallbacksAndMessages(null)
            NavigationUpdateService.receiver = null
            if (registered) owned?.unregisterServiceForNavUpdates()
            listener?.let { provider?.removeLocationListener(it) }
            arrival?.let { owned?.removeArrivalListener(it) }
            owned?.stopGuidance()
            if (demo) owned?.simulator?.unsetUserLocation()
            owned?.clearDestinations()
            owned?.cleanup()
        }
    }
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && running) {
                stopClock(); if (demo) navigator?.simulator?.pause()
                navigator?.stopGuidance()
            }
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose { activity?.lifecycle?.removeObserver(observer) }
    }
    BackHandler { if (finished) onFinish() else confirm = true }
    val seconds = elapsed / 1000
    val timer = String.format(Locale.US, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
    val pace = if (distance >= 20) (elapsed / distance).roundToInt() else 0
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Surface(color = JoyGreen) {
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${if (demo) "DEMO · " else ""}${if (runMode == "group") "Group" else "Solo"} run", color = androidx.compose.ui.graphics.Color.White)
                TextButton(enabled = ready && !finished, onClick = {
                    muted = !muted
                    voice.mute(muted || nativeFallback)
                    setNativeAudio(navigator, !muted && nativeFallback)
                }) { Text(if (muted) "Voice off" else "Voice on", color = JoyLime) }
            }
        }
        if (activity != null && permitted) GoogleGuidanceMap(activity, ready && !finished, route, partner, Modifier.weight(1f).fillMaxWidth()) { fragmentAttached = true }
        else Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("Precise location is needed for Google Navigation") }
        Surface(color = JoyBackground, shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!ready || finished) {
                    Text(status, style = MaterialTheme.typography.bodySmall)
                }
                if (demo) {
                    if (ready && running && !hostAtMeeting && partner.stage != JoinStage.Choosing && SystemClock.elapsedRealtime() - lastMovement > 8000) {
                        Text("Simulator not moving — restart simulation", style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { navigator?.let { simulate(it) }; lastMovement = SystemClock.elapsedRealtime() }) { Text("Restart simulation") }
                    }
                }
                if (demoJoin) Row { Text("$demoAsking wants to join", Modifier.weight(1f)); TextButton(onClick = {
                    demoJoin = false
                    voice.announce("demo-accept-$demoAsking", "$demoAsking accepted. Finding a meeting point.", 60)
                    val start = route.points.first()
                    val host = last?.let { com.example.ciis2627.backend.LatLon(it.latitude, it.longitude) }
                        ?: com.example.ciis2627.backend.LatLon(start.lat, start.lng)
                    val seconds = elapsed / 1000.0
                    val hostSpeed = if (seconds > 10 && distance > 50) distance / seconds else 2.8
                    askAgainLater()
                    scope.launch {
                        val planned = partner.start(host, hostSpeed, hostMeters = if (hostAtMeeting) partner.hostLeg?.path?.lengthMeters else null)
                        when {
                            !planned -> voice.announce("demo-meet-failed-${partner.requests}", "The meeting point could not be planned.", 60)
                            partner.stage == JoinStage.Choosing -> {
                                // Hold position: both options are planned from here.
                                if (demo) navigator?.simulator?.pause()
                                voice.announce("demo-choose-${partner.requests}", "Choose how $demoAsking should join.", 60)
                            }
                            else -> { hostAtMeeting = false; routeViaMeeting() }
                        }
                    }
                }) { Text("Accept") }; TextButton(onClick = { demoJoin = false; askAgainLater() }) { Text("Dismiss") } }
                DemoPartnerOptions(partner, enabled = running, onChoose = {
                    partner.choose(); askAgainLater()
                    // The kept meeting point is already Google's next destination; otherwise there is a new one.
                    if (partner.plan?.strategy == JoinStrategy.KeepMeetingPoint) resumeToMeeting()
                    else { hostAtMeeting = false; routeViaMeeting() }
                }, onDecline = { partner.decline(); askAgainLater(); resumeToMeeting() })
                if (hostAtMeeting && partner.stage == JoinStage.Meeting) Text("Waiting at the meeting point…", style = MaterialTheme.typography.bodySmall)
                DemoPartnerStatus(partner, hostRemainingMeters = null)
                if (ready && !finished && singleDestinationTest) {
                    Text("Single-destination test (not full loop)", style = MaterialTheme.typography.bodySmall)
                }
                val choosing = partner.stage == JoinStage.Choosing // less text on screen, so the options' routes are well visible
                if (ready && !finished && !choosing) TextButton(onClick = { nativeTest = !nativeTest; voice.clearNavigation() }) { Text(if (nativeTest) "Try JoyRun unified voice" else "Use Google native voice") }
                if (!choosing) Text(timer, style = MaterialTheme.typography.displayMedium, color = JoyGreen)
                if (!choosing) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    Text(String.format(Locale.US, "%.2f km", distance / 1000))
                    Text(if (pace > 0) String.format(Locale.US, "%d:%02d /km", pace / 60, pace % 60) else "— /km")
                }
                if (!ready && !finished && demo && (status.contains("timed out", ignoreCase = true) || status.startsWith("Google route failed"))) {
                    TextButton(onClick = {
                        singleDestinationTest = !singleDestinationTest
                        attempt++; locationUpdates = 0; startupUpdates = 0; rawUpdates = 0; feedCount = 0; phase = 0; stepKey = ""; cueText = ""
                    }) { Text(if (singleDestinationTest) "Retry full loop" else "Test one Google destination") }
                }
                if (finished) Button(onClick = onFinish, modifier = Modifier.fillMaxWidth()) { Text("Back to map") }
                else {
                    Button(modifier = Modifier.fillMaxWidth(), enabled = ready || status !in listOf("Preparing Google navigation…", "Connecting to Google Navigator…", "Accept Google Navigation terms to continue", "Calculating Google walking route…", "Google Navigator ready — setting up route…", "Waiting for Google location…", "Setting simulated start location…"), onClick = {
                        if (!permitted) requestLocation()
                        else if (!ready) { attempt++; locationUpdates = 0; startupUpdates = 0; rawUpdates = 0; feedCount = 0; phase = 0; stepKey = ""; cueText = "" }
                        else if (running) { stopClock(); if (demo) navigator?.simulator?.pause(); navigator?.stopGuidance() }
                        else { lastFeed = SystemClock.elapsedRealtime(); lastMovement = lastFeed; lastProgressAt = lastFeed; progressDistance = distance; feedSignature = ""; feedStalled = false; navigator?.startGuidance(); if (demo && partner.stage != JoinStage.Choosing) navigator?.simulator?.resume(); startClock() }
                    }) { Text(if (!permitted) "Enable GPS" else if (!ready) "Retry navigation" else if (running) "Pause run" else "Resume run") }
                    OutlinedButton(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth()) { Text("Stop run") }
                }
            }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Finish your run?") }, text = { Text("This stops Google guidance and the running timer.") }, confirmButton = { TextButton(onClick = { confirm = false; finish() }) { Text("Finish") } }, dismissButton = { TextButton(onClick = { confirm = false }) { Text("Keep running") } })
}

