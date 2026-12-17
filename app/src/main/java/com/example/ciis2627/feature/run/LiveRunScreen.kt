package com.example.ciis2627.feature.run

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.content.Context
import android.content.ContextWrapper
import android.location.Location
import android.os.Looper
import android.util.Log
import android.os.SystemClock
import com.example.ciis2627.feature.voice.VoiceAssistant
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.ciis2627.data.RouteOption
import com.example.ciis2627.data.GeoPoint
import com.example.ciis2627.data.RouteStep
import com.example.ciis2627.ui.*
import com.google.android.gms.location.*
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.maps.android.compose.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.*

private tailrec fun findActivity(context: Context): ComponentActivity? = when(context) {
    is ComponentActivity -> context
    is ContextWrapper -> if(context.baseContext === context) null else findActivity(context.baseContext)
    else -> null
}

private fun meters(a: LatLng, b: LatLng): Double {
    val result = FloatArray(1)
    Location.distanceBetween(a.latitude, a.longitude, b.latitude, b.longitude, result)
    return result[0].toDouble()
}

// Match only a forward window of route segments so a loop's finish cannot
// be mistaken for its start. Local projection is suitable for short segments.
private data class Match(val along: Double, val gap: Double)
private fun matchRoute(p: LatLng, points: List<LatLng>, cumulative: List<Double>, progress: Double): Match? {
    val scale = 111320.0 * cos(Math.toRadians(p.latitude))
    var best: Match? = null
    for (i in 0 until points.lastIndex) {
        if (cumulative[i + 1] < progress - 25 || cumulative[i] > progress + 180) continue
        val a = points[i]; val b = points[i + 1]
        val ax = (a.longitude-p.longitude)*scale; val ay = (a.latitude-p.latitude)*111320
        val dx = (b.longitude-a.longitude)*scale; val dy = (b.latitude-a.latitude)*111320
        val denom = dx*dx+dy*dy
        val t = if (denom == 0.0) 0.0 else (-(ax*dx+ay*dy)/denom).coerceIn(0.0,1.0)
        val candidate = Match(cumulative[i]+t*(cumulative[i+1]-cumulative[i]), hypot(ax+t*dx,ay+t*dy))
        if (candidate.along > progress + 180) continue
        if (best == null || candidate.gap < best.gap) best = candidate
    }
    return best
}

// Synthetic test geometry only: never use for actual outdoor navigation.
private fun voiceTestRoute(): RouteOption = RouteOption(
    id = "voice-test", distanceKm = 0.48, durationMin = 3, source = "voice-test",
    points = listOf(GeoPoint(49.9456,11.5713), GeoPoint(49.9465,11.5713),
        GeoPoint(49.9465,11.5730), GeoPoint(49.9456,11.5730), GeoPoint(49.9456,11.5713)),
    steps = listOf(RouteStep("Head north",0), RouteStep("Turn right",1),
        RouteStep("Turn right",2), RouteStep("Turn right",3))
)

private fun pointAt(points: List<LatLng>, cumulative: List<Double>, distance: Double): LatLng {
    val i = (1..points.lastIndex).firstOrNull { cumulative[it] >= distance } ?: points.lastIndex
    val a = points[i-1]; val b = points[i]
    val length = cumulative[i] - cumulative[i-1]
    val t = if(length > 0) ((distance-cumulative[i-1])/length).coerceIn(0.0,1.0) else 1.0
    return LatLng(a.latitude+(b.latitude-a.latitude)*t, a.longitude+(b.longitude-a.longitude)*t)
}

@SuppressLint("MissingPermission")
@Composable
fun LiveRunScreen(selectedRoute: RouteOption?, onFinish: () -> Unit, initialDemo: Boolean = false, runMode: String = "solo") {
    val demo = initialDemo
    var speed by remember { mutableFloatStateOf(4f) }
    val route = selectedRoute
    val context = LocalContext.current
    val client = remember { LocationServices.getFusedLocationProviderClient(context.applicationContext) }
    fun hasPermission() = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    var permitted by remember { mutableStateOf(hasPermission()) }
    var running by remember { mutableStateOf(false) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var accumulated by remember { mutableLongStateOf(0L) }
    var startedAt by remember { mutableLongStateOf(0L) }
    var distance by remember { mutableDoubleStateOf(0.0) }
    var last by remember { mutableStateOf<Location?>(null) }
    var current by remember { mutableStateOf<LatLng?>(null) }
    val tracks = remember { mutableStateListOf<List<LatLng>>() }
    var muted by remember { mutableStateOf(false) }
    val voice = remember { VoiceAssistant(context) }
    val ttsReady = voice.ready
    val ttsInitialized = voice.initialized
    val ttsStatus = voice.status
    var lastKm by remember { mutableIntStateOf(0) }
    var demoJoin by remember { mutableStateOf(false) }
    // The demo runners ask one after the other: the first after 20 s, each next one 15–35 s after you
    // accepted or dismissed the previous one, also while you are still running to meet someone.
    var demoAsking by remember { mutableStateOf("") }
    var nextAskAt by remember { mutableLongStateOf(20_000L) }
    fun askAgainLater() { nextAskAt = elapsed + kotlin.random.Random.nextLong(15_000L, 35_000L) }
    // Accepted demo runners: the host leaves the route for the meeting point, then everyone runs back to it.
    val partner = remember { DemoPartner() }
    val scope = rememberCoroutineScope()
    var detourMeters by remember { mutableDoubleStateOf(0.0) } // along the current way to/from the meeting point
    var routeOffset by remember { mutableDoubleStateOf(0.0) }  // metres run off the route
    var rejoined by remember { mutableStateOf(false) }
    var leftRouteAt by remember { mutableStateOf<com.example.ciis2627.backend.LatLon?>(null) } // where the way back to the run ends
    var gpsMessage by remember { mutableStateOf("Waiting for GPS…") }
    var confirmStop by remember { mutableStateOf(false) }
    // Demo runs start with a small stats panel so the map (and the demo runners on it) stays visible.
    var compact by remember { mutableStateOf(demo) }
    var finished by remember { mutableStateOf(false) }
    // A demo group run spawns you at a random place in Bayreuth, like the demo runners; other demo runs
    // lap the fixed test square.
    val randomSpawn = demo && route == null && runMode == "group"
    var spawnedRun by remember { mutableStateOf<List<LatLng>?>(null) }
    val spawning = randomSpawn && spawnedRun == null // loading the streets: the run can't start yet
    val points = remember(route, demo, spawnedRun) {
        route?.points?.map { LatLng(it.lat,it.lng) }
            ?: if (randomSpawn) spawnedRun.orEmpty()
            else if (demo) List(4) { voiceTestRoute().points }.flatten().map { LatLng(it.lat,it.lng) }
            else emptyList()
    }
    val cumulative = remember(points) { buildList { var d = 0.0; add(d); for(i in 1 until points.size) { d += meters(points[i-1],points[i]); add(d) } } }
    val steps = remember(route) { if(route?.source == "ors" || route?.source == "voice-test") route.steps.orEmpty().filter { it.pointIndex in points.indices }.sortedBy { it.pointIndex } else emptyList() }
    var progress by remember { mutableDoubleStateOf(0.0) }
    var nextStep by remember { mutableIntStateOf(0) }
    var offRoute by remember { mutableStateOf(false) }
    var arrived by remember { mutableStateOf(false) }
    var announcedPhase by remember { mutableIntStateOf(0) }
    var automaticCount by remember { mutableIntStateOf(0) }
    var startupSpoken by remember { mutableStateOf(false) }
    fun say(text: String, flush: Boolean = false): Boolean {
        if (muted || !voice.ready) return false
        voice.announce("speech-${SystemClock.elapsedRealtime()}", text, if (flush) 90 else 40)
        return true
    }
    /** A new meeting plan starts: the host runs the first of its ways. */
    fun followPlan() {
        val leg = partner.hostLeg ?: return
        val meeting = partner.hostMeeting ?: return
        rejoined = false; detourMeters = 0.0
        voice.announce("demo-meet-${partner.requests}", "Meeting point set. Follow the purple line for ${leg.path.lengthMeters.roundToInt()} meters to meet ${partner.namesToMeet(meeting)}" +
            (if (leg.via != null) ", with a detour so you all arrive together." else "."), 70)
    }
    LaunchedEffect(distance, running) {
        val km = (distance / 1000).toInt()
        if (running && km > lastKm) { lastKm = km; voice.announce("km-$km", "You have completed $km kilometers.") }
    }
    LaunchedEffect(elapsed, running) {
        if (demo && running && !finished && !demoJoin && elapsed >= nextAskAt && partner.canAsk) {
            demoAsking = partner.ask(); demoJoin = true
            voice.announce("demo-join-$demoAsking", "$demoAsking in Bayreuth would like to join your run.", 60)
        }
    }
    LaunchedEffect(running, muted, finished) { voice.pause(!running && !finished); voice.mute(muted) }
    fun resume() { if ((!permitted && !demo) || running || finished || (demo && points.size < 2)) return; last = null; tracks.add(emptyList()); startedAt = SystemClock.elapsedRealtime(); running = true; gpsMessage = if(demo) "Simulated GPS" else "Waiting for GPS…"; voice.pause(false); if(route == null) voice.announce("start-$startedAt", "Run started") }
    fun pause() { if (!running) return; accumulated += SystemClock.elapsedRealtime() - startedAt; elapsed = accumulated; running = false; last = null; voice.pause(true) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permitted = hasPermission(); if(permitted) resume() }
    fun requestLocation() { permissions.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }
    LaunchedEffect(Unit) { if(!demo) { if(permitted) resume() else requestLocation() } }
    LaunchedEffect(randomSpawn) {
        if (!randomSpawn || spawnedRun != null) return@LaunchedEffect
        gpsMessage = "Spawning you somewhere in Bayreuth…"
        spawnedRun = try {
            partner.spawnHost().points.map { it.toLatLng() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("JoyRunJoin", "Could not spawn you in Bayreuth, using the test square", e)
            List(4) { voiceTestRoute().points }.flatten().map { LatLng(it.lat,it.lng) }
        }
    }
    LaunchedEffect(demo, ttsInitialized, points) {
        if (demo && points.size >= 2 && (route == null || steps.isEmpty() || ttsInitialized)) resume()
    }
    DisposableEffect(voice) { onDispose { voice.close() } }
    val activity = findActivity(context)
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event -> if(event == Lifecycle.Event.ON_STOP) pause() }
        activity?.lifecycle?.addObserver(observer)
        onDispose { activity?.lifecycle?.removeObserver(observer) }
    }
    LaunchedEffect(running) { while(running) { elapsed = accumulated + SystemClock.elapsedRealtime() - startedAt; delay(250) } }
    fun guide(p: LatLng, simulatedAlong: Double? = null) {
        if (steps.isEmpty() || arrived) return
        val match = if (simulatedAlong != null) Match(simulatedAlong, 0.0)
                    else matchRoute(p, points, cumulative, progress)
        val outside = match == null || match.gap > 45
        if (outside && !offRoute) say("You are off the planned route. Check the map when safe.")
        offRoute = outside
        if (!outside && match != null) progress = max(progress, match.along)
    }
    // Separate speech scheduling from GPS callbacks and demo movement.
    // Reading Compose state on every tick also handles late TTS initialization.
    LaunchedEffect(route, running, ttsReady, muted) {
        if (!running || !ttsReady || muted || route == null) return@LaunchedEffect
        if (!startupSpoken) {
            startupSpoken = say(if (steps.isEmpty())
                "Run started. No navigation instructions are available for this route."
                else "Navigation started. Follow the selected route.")
        }
        while (running && ttsReady && !muted && !arrived) {
            if (steps.isNotEmpty() && !offRoute) {
                // Retire instructions already passed, but keep upcoming close turns.
                while (nextStep < steps.lastIndex &&
                    cumulative[steps[nextStep].pointIndex] < progress - 8) {
                    nextStep++
                    voice.clearNavigation()
                    announcedPhase = 0
                }
                val remaining = cumulative[steps[nextStep].pointIndex] - progress
                voice.navigationBusy(remaining in -8.0..80.0)
                val phase = if (remaining <= 12) 2 else if (remaining <= 55) 1 else 0
                if (phase > announcedPhase && remaining >= -8) {
                    val instruction = steps[nextStep].instruction
                    val message = if (remaining > 12)
                        "In ${remaining.roundToInt()} meters, $instruction" else instruction
                    if (voice.ready && !muted) {
                        voice.announce("ors-$nextStep-$phase", message, if (phase == 2) 100 else 90, 8000)
                        announcedPhase = phase
                        automaticCount++
                        Log.d("JoyRunVoice", "Automatic step $nextStep at $progress m")
                    }
                }
                if (progress >= cumulative.last() - 8 && progress > cumulative.last() * 0.8) {
                    arrived = true
                    if (!demo) say("You have reached the end of your route")
                }
            }
            delay(200)
        }
    }
    LaunchedEffect(demo, running, points, speed) {
        if(!demo || !running || points.size < 2) return@LaunchedEffect
        gpsMessage = "Simulated GPS · ${speed.toInt()} m/s"
        val total = cumulative.last()
        // The host's street path to the meeting point, then back to where they left the route.
        fun detour(): com.example.ciis2627.backend.StreetPath? = when (partner.stage) {
            JoinStage.Meeting -> partner.hostLeg?.path
            JoinStage.Together -> if (rejoined) null else partner.plan?.returnPath
            else -> null
        }
        while(running && demo) {
            val way = detour()
            when {
                partner.holding -> Unit // hold position: the meeting is planned from here
                way != null -> {
                    val p = way.positionAt(detourMeters).toLatLng()
                    current = p
                    if(tracks.isNotEmpty()) tracks[tracks.lastIndex] = tracks.last() + p
                    partner.advance(0.5)
                    partner.follow(p.toLatLon())
                    if (detourMeters >= way.lengthMeters) {
                        if (partner.stage == JoinStage.Meeting) {
                            // Wait at the meeting point until all demo runners are there too.
                            if (partner.atMeetingPoint) {
                                val names = partner.met().joinToString(" and ") { it.name }
                                detourMeters = 0.0
                                // Others still to meet: this was only a checkpoint, run on to them together.
                                val others = partner.hostMeeting?.let { partner.namesToMeet(it) }
                                voice.announce("demo-met-$names", "You have met $names. " +
                                    if (others != null) "Run on together at the same pace to meet $others." else "Run back to your route together.", 80)
                            }
                        } else {
                            rejoined = true; detourMeters = 0.0
                            val n = partner.companions.size
                            voice.announce("demo-rejoined-$n", "You are back on your run, now with $n demo runner${if (n == 1) "" else "s"}.", 60)
                        }
                    }
                }
                else -> {
                    val along = distance - routeOffset
                    val p = pointAt(points, cumulative, along.coerceAtMost(total))
                    current = p
                    if(tracks.isNotEmpty()) tracks[tracks.lastIndex] = tracks.last() + p
                    partner.follow(p.toLatLon())
                    guide(p, along)
                    if(along >= total) {
                        pause()
                        if(!arrived) arrived = true
                        // pause stops speech; explicitly announce the finish again.
                        voice.pause(false); voice.announce("finish", if(route == null) "Demo run complete" else "You have reached the end of your route", 90)
                        finished = true
                        break
                    }
                }
            }
            delay(500)
            if(!running) continue
            val step = speed * partner.paceFactor * 0.5 // together everyone runs at the slowest one's pace
            val next = detour()
            when {
                partner.holding -> Unit
                next != null -> {
                    val moved = min(step, (next.lengthMeters - detourMeters).coerceAtLeast(0.0))
                    detourMeters += moved; distance += moved; routeOffset += moved
                }
                else -> distance = (distance + step).coerceAtMost(total + routeOffset)
            }
        }
    }
    DisposableEffect(running, permitted, demo) {
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                if(!running || demo) return
                for(location in result.locations) {
                    if(!location.hasAccuracy() || location.accuracy > 35f || SystemClock.elapsedRealtimeNanos()-location.elapsedRealtimeNanos > 15_000_000_000L) continue
                    val p = LatLng(location.latitude,location.longitude)
                    current = p; gpsMessage = "GPS active"
                    val old = last
                    val delta = old?.distanceTo(location)?.toDouble() ?: 0.0
                    val seconds = if(old == null) 0.0 else (location.elapsedRealtimeNanos-old.elapsedRealtimeNanos)/1e9
                    if(old == null || (seconds > 0 && delta >= 3 && delta/seconds <= 12)) {
                        if(old != null) distance += delta
                        last = location
                        if(tracks.isNotEmpty()) tracks[tracks.lastIndex] = tracks.last() + p
                    }
                    guide(p)
                }
            }
        }
        if(running && permitted && !demo) {
            val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000L).setMinUpdateIntervalMillis(1000L).build()
            try { client.requestLocationUpdates(req,callback,Looper.getMainLooper()).addOnFailureListener { gpsMessage = "GPS unavailable: check location settings" } } catch(_: SecurityException) { gpsMessage = "Location permission required" }
        }
        onDispose { client.removeLocationUpdates(callback) }
    }
    BackHandler { if(finished) onFinish() else confirmStop = true }
    val camera = rememberCameraPositionState { position = CameraPosition.fromLatLngZoom(points.firstOrNull() ?: LatLng(49.9456,11.5713),15f) }
    var loaded by remember { mutableStateOf(false) }
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(current,loaded,follow,partner.stage,partner.selectedOption) {
        if(!loaded || !follow) return@LaunchedEffect
        val here = current ?: return@LaunchedEffect
        if(partner.stage == JoinStage.Meeting || partner.stage == JoinStage.Choosing) {
            // Keep you, every demo runner and the meeting points in view while everyone heads there.
            val bounds = LatLngBounds.builder().include(here)
            partner.shownRoute.meetings.forEach { bounds.include(it.position.toLatLng()) }
            partner.markers.forEach { bounds.include(it.position.toLatLng()) }
            camera.animate(CameraUpdateFactory.newLatLngBounds(bounds.build(), 80), 500)
        } else camera.animate(CameraUpdateFactory.newLatLngZoom(here,17f),500)
    }
    val time = elapsed/1000
    val timer = String.format(Locale.US,"%02d:%02d:%02d",time/3600,time/60%60,time%60)
    val paceSeconds = if(distance >= 20) (elapsed/1000.0/(distance/1000)).roundToInt() else 0
    val pace = if(paceSeconds > 0) String.format(Locale.US,"%d:%02d",paceSeconds/60,paceSeconds%60) else "—"
    val choosing = partner.stage == JoinStage.Choosing // less text on screen, so the options' routes are well visible
    Box(Modifier.fillMaxSize()) {
        GoogleMap(Modifier.fillMaxSize(), cameraPositionState = camera, onMapLoaded = { loaded = true }, contentPadding = PaddingValues(top=if(choosing) 130.dp else 200.dp,bottom=if(choosing) 350.dp else if(compact) 170.dp else 420.dp), properties = MapProperties(isMyLocationEnabled=permitted && !demo), uiSettings = MapUiSettings(zoomControlsEnabled=false,myLocationButtonEnabled=false,mapToolbarEnabled=false)) {
            if(demo) current?.let { p ->
                val marker = remember { MarkerState(position = p) }
                SideEffect { marker.position = p }
                Marker(state = marker, title = "Simulated runner")
            }
            if(route != null && points.size > 1) Polyline(points=points,color=JoyGreen,width=12f)
            tracks.forEach { if(it.size > 1) Polyline(points=it,color=Color(0xFF3984D5),width=9f) }
            DemoPartnerOverlay(partner, showReturn = !rejoined)
        }
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth().safeDrawingPadding().padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Surface(color=JoyGreen,shape=MaterialTheme.shapes.medium) { Row(Modifier.fillMaxWidth().padding(12.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) { Text(if(demo) "DEMO · ${if(runMode == "group") "Group" else "Solo"} run" else if(route==null) "Random run" else "Route navigation",color=Color.White); TextButton(onClick={ muted=!muted; voice.mute(muted) }) { Text(if(muted) "Voice off" else "Voice on",color=JoyLime) } } }
            if(!choosing) Surface(shape=MaterialTheme.shapes.medium,color=Color.White) { Text(when { route==null -> if(demo) "Simulated free run · no turn directions" else "Free run · no destination"; route.source!="ors" && route.source!="voice-test" -> "Demo route · no navigation"; steps.isEmpty() -> "Generate a new route for voice directions"; arrived -> "Route completed"; offRoute -> "Off route · check map"; else -> "${(cumulative[steps[nextStep].pointIndex] - progress).coerceAtLeast(0.0).roundToInt()} m · ${steps[nextStep].instruction}" },Modifier.fillMaxWidth().padding(12.dp),color=JoyGreen) }
            if(!choosing) Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) { FilledTonalButton(onClick={follow=!follow}) { Text(if(follow) "Explore map" else "Follow me") } }
        }
        Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth().safeDrawingPadding().padding(14.dp),color=JoyBackground,shape=MaterialTheme.shapes.extraLarge,shadowElevation=5.dp) {
            Column(Modifier.padding(if(compact) 10.dp else 16.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(if(compact) 4.dp else 8.dp)) {
                if(compact && !finished) {
                    // Small panel so the map stays visible: time, distance and pace in one row.
                    if(!choosing) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                        Text(timer,style=MaterialTheme.typography.titleLarge,color=JoyGreen)
                        Text("${String.format(Locale.US,"%.2f",distance/1000)} km",style=MaterialTheme.typography.titleMedium)
                        Text("$pace /km",style=MaterialTheme.typography.titleMedium)
                        TextButton(onClick={compact=false}) { Text("More") }
                    }
                    if(spawning) Text(gpsMessage,style=MaterialTheme.typography.bodySmall)
                } else {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                        Text(if(finished) "Run complete" else if(running) "YOUR RUN · LIVE" else "YOUR RUN · PAUSED",color=JoyGreen)
                        if(!finished) TextButton(onClick={compact=true}) { Text("Less") }
                    }
                    Text(timer,style=MaterialTheme.typography.displayMedium,color=JoyGreen)
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
                        Column(horizontalAlignment=Alignment.CenterHorizontally) { Text(String.format(Locale.US,"%.2f",distance/1000),style=MaterialTheme.typography.headlineSmall); Text("DISTANCE · KM") }
                        Column(horizontalAlignment=Alignment.CenterHorizontally) { Text(pace,style=MaterialTheme.typography.headlineSmall); Text("AVG PACE · MIN/KM") }
                    }
                    Text(if(!permitted && !demo) "Precise location required" else gpsMessage,style=MaterialTheme.typography.bodySmall)
                }
                if (demoJoin) Row { Text("$demoAsking wants to join", Modifier.weight(1f)); TextButton(onClick={
                    demoJoin=false
                    askAgainLater() // before anything else, or the next demo runner asks right away
                    val name = demoAsking
                    voice.announce("demo-accept-$name", "$name accepted. Finding a meeting point.",60)
                    // Still off the run (meeting someone or running back): everyone returns to where you left it.
                    val onRun = partner.stage == JoinStage.Idle || partner.stage == JoinStage.Failed ||
                        (partner.stage == JoinStage.Together && rejoined)
                    scope.launch {
                        val host = (current ?: points.firstOrNull())?.toLatLon() ?: return@launch
                        if (onRun || leftRouteAt == null) leftRouteAt = host
                        val planned = partner.start(host, speed.toDouble(), returnTo = leftRouteAt ?: host, hostMeters = detourMeters)
                        when {
                            !planned -> voice.announce("demo-meet-failed-$name", "The meeting point could not be planned.", 60)
                            partner.stage == JoinStage.Choosing -> {
                                compact = true // room for the map next to the options
                                voice.announce("demo-choose-$name", "Choose how $name should join.", 60)
                            }
                            else -> followPlan()
                        }
                    }
                }) { Text("Accept") }; TextButton(onClick={ demoJoin=false; askAgainLater() }) { Text("Dismiss") } }
                DemoPartnerOptions(partner, onChoose = { partner.choose(); askAgainLater(); followPlan() }, onDecline = { partner.decline(); askAgainLater() })
                DemoPartnerStatus(partner, hostRemainingMeters = partner.hostLeg?.let { (it.path.lengthMeters - detourMeters).coerceAtLeast(0.0) })
                if (route != null && !compact) {
                    Text("${steps.size} navigation steps · $ttsStatus", style=MaterialTheme.typography.bodySmall)
                    Text("Automatic cues queued: $automaticCount", style=MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = { say("JoyRun voice navigation is working. In fifty meters, turn right.", flush = true) }, enabled = ttsReady && !muted, modifier=Modifier.fillMaxWidth()) { Text("Test voice") }
                }
                if(demo && !finished && !compact) {
                    Text("Demo speed: ${speed.toInt()} m/s", style=MaterialTheme.typography.bodySmall)
                    Slider(value=speed, onValueChange={speed=it}, valueRange=2f..20f, steps=8)
                }
                if(finished) Button(onClick=onFinish,modifier=Modifier.fillMaxWidth()) { Text("Back to map") }
                else if(compact) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Button(onClick={ if(!permitted && !demo) requestLocation() else if(running) pause() else resume() },enabled=!spawning,modifier=Modifier.weight(1f)) { Text(if(!permitted && !demo) "Enable GPS" else if(spawning) "Starting…" else if(running) "Pause" else "Resume") }
                    OutlinedButton(onClick={confirmStop=true},modifier=Modifier.weight(1f)) { Text("Stop") }
                }
                else {
                    Button(onClick={ if(!permitted && !demo) requestLocation() else if(running) pause() else resume() },enabled=!spawning,modifier=Modifier.fillMaxWidth()) { Text(if(!permitted && !demo) "Enable GPS" else if(spawning) "Starting…" else if(running) "Pause run" else "Resume run") }
                    OutlinedButton(onClick={confirmStop=true},modifier=Modifier.fillMaxWidth()) { Text("Stop run") }
                }
            }
        }
    }
    if(confirmStop) AlertDialog(onDismissRequest={confirmStop=false},title={Text("Finish your run?")},text={Text("Your timer and GPS tracking will stop.")},confirmButton={TextButton(onClick={pause(); finished=true; confirmStop=false}) {Text("Finish")}},dismissButton={TextButton(onClick={confirmStop=false}){Text("Keep running")}})
}
