package com.parking.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.parking.app.data.api.ParkingApi
import com.parking.app.data.models.ParkingLot
import com.parking.app.data.models.ParkingSpot
import com.parking.app.data.models.Reservation
import com.parking.app.data.models.ReserveRequest
import com.parking.app.data.notification.ReservationAlarmReceiver
import com.parking.app.data.ws.WebSocketManager
import com.parking.app.ui.components.SpotsSheet
import kotlinx.coroutines.launch
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(
    api: ParkingApi,
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var lots by remember { mutableStateOf(emptyList<ParkingLot>()) }
    var selectedLot by remember { mutableStateOf<ParkingLot?>(null) }
    var spots by remember { mutableStateOf(emptyList<ParkingSpot>()) }
    var spotsLoading by remember { mutableStateOf(false) }
    var showSheet by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var locationGranted by remember { mutableStateOf(false) }
    var locationOverlay by remember { mutableStateOf<MyLocationNewOverlay?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var showSearchResults by remember { mutableStateOf(false) }
    var mapViewRef by remember { mutableStateOf<MapView?>(null) }

    val fsac = GeoPoint(33.5454, -7.6566)

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions: Map<String, Boolean> ->
        locationGranted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                          permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (locationGranted) {
            locationOverlay?.enableMyLocation()
            locationOverlay?.enableFollowLocation()
        }
    }

    LaunchedEffect(Unit) {
        try {
            val response = api.getLots()
            if (response.isSuccessful) lots = response.body() ?: emptyList()
        } catch (_: Exception) {}
        loading = false
        locationGranted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(Unit) {
        WebSocketManager.events.collect { msg ->
            if (msg.type == "spot_update") {
                try {
                    val response = api.getLots()
                    if (response.isSuccessful) lots = response.body() ?: emptyList()
                } catch (_: Exception) {}
                if (showSheet && selectedLot != null) {
                    try {
                        val resp = api.getSpots(selectedLot!!.id)
                        if (resp.isSuccessful) spots = resp.body() ?: emptyList()
                    } catch (_: Exception) {}
                }
            }
        }
    }

    fun addMarkers(mv: MapView, ctx: Context) {
        mv.overlays.removeAll { it is Marker }
        lots.forEach { lot ->
            val color = when {
                lot.occupied_pct < 50 -> android.graphics.Color.rgb(76, 175, 80)
                lot.occupied_pct < 80 -> android.graphics.Color.rgb(255, 152, 0)
                else -> android.graphics.Color.rgb(244, 67, 54)
            }

            val size = 192
            val bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bmp)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            paint.color = color
            paint.alpha = 200
            canvas.drawCircle((size / 2).toFloat(), (size / 2).toFloat(), 84f, paint)
            paint.alpha = 255
            paint.textAlign = android.graphics.Paint.Align.CENTER
            paint.textSize = 72f
            paint.color = android.graphics.Color.WHITE
            paint.isFakeBoldText = true
            canvas.drawText("${lot.occupied}", (size / 2).toFloat(), (size / 2 + 26).toFloat(), paint)

            val marker = Marker(mv).apply {
                position = GeoPoint(lot.lat, lot.lng)
                title = "${lot.name} (${lot.occupied}/${lot.total})"
                snippet = "${lot.available} available"
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = android.graphics.drawable.BitmapDrawable(ctx.resources, bmp)
                setOnMarkerClickListener { _, _ ->
                    selectedLot = lot
                    spotsLoading = true
                    scope.launch {
                        try {
                            val resp = api.getSpots(lot.id)
                            if (resp.isSuccessful) {
                                spots = resp.body() ?: emptyList()
                                showSheet = true
                            }
                        } catch (_: Exception) {}
                        spotsLoading = false
                    }
                    true
                }
            }
            mv.overlays.add(marker)
        }
        mv.invalidate()
    }

    fun navigateToLot(lot: ParkingLot) {
        val uri = Uri.parse("geo:${lot.lat},${lot.lng}?q=${lot.lat},${lot.lng}(${Uri.encode(lot.name)})")
        ctx.startActivity(Intent(Intent.ACTION_VIEW, uri))
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.LocalParking, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("ParkingApp", fontWeight = FontWeight.Bold)
                            Text("Casablanca", fontSize = MaterialTheme.typography.bodySmall.fontSize, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primary, titleContentColor = MaterialTheme.colorScheme.onPrimary)
            )
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            AndroidView<MapView>(
                modifier = Modifier.fillMaxSize(),
                factory = { c ->
                    MapView(c).also { mv ->
                        mv.setTileSource(org.osmdroid.tileprovider.tilesource.TileSourceFactory.MAPNIK)
                        mv.setMultiTouchControls(true)
                        mv.controller.setZoom(16.0)
                        mv.controller.setCenter(fsac)
                        mv.overlays.add(0, MapEventsOverlay(object : MapEventsReceiver {
                            override fun singleTapConfirmedHelper(p: GeoPoint?) = true
                            override fun longPressHelper(p: GeoPoint?) = true
                        }))

                        val locOverlay = MyLocationNewOverlay(GpsMyLocationProvider(c), mv)
                        locationOverlay = locOverlay
                        mv.overlays.add(locOverlay)
                    }
                },
                update = { mv ->
                    if (!loading && lots.isNotEmpty()) addMarkers(mv, ctx)
                    mapViewRef = mv
                    if (mv.mapCenter.latitude == 0.0) {
                        mv.controller.setZoom(16.0)
                        mv.controller.setCenter(fsac)
                    }
                    if (locationGranted && locationOverlay != null && !locationOverlay!!.isMyLocationEnabled) {
                        locationOverlay!!.enableMyLocation()
                    }
                }
            )

            ShimmerHint(loading = loading)

            Column(modifier = Modifier.align(Alignment.TopCenter).padding(top = 52.dp).fillMaxWidth().padding(horizontal = 16.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = {
                        searchQuery = it
                        showSearchResults = it.isNotBlank()
                    },
                    placeholder = { Text("Search parking lots...", style = MaterialTheme.typography.bodySmall) },
                    leadingIcon = { Icon(Icons.Default.LocalParking, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    ),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                )
                if (showSearchResults && searchQuery.isNotBlank()) {
                    val filtered = lots.filter { it.name.contains(searchQuery, ignoreCase = true) }
                    if (filtered.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            shadowElevation = 4.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                filtered.take(5).forEach { lot ->
                                    Text(
                                        text = lot.name,
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).clickable {
                                            searchQuery = lot.name
                                            showSearchResults = false
                                            mapViewRef?.controller?.animateTo(GeoPoint(lot.lat, lot.lng), 16.0, 1000L)
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            FloatingActionButton(
                onClick = {
                    if (locationGranted) {
                        locationOverlay?.enableFollowLocation()
                    } else {
                        locationPermissionLauncher.launch(
                            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                        )
                    }
                },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).size(48.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(Icons.Default.MyLocation, contentDescription = "Locate me")
            }

            if (showSheet && selectedLot != null) {
                ModalBottomSheet(
                    onDismissRequest = { showSheet = false },
                    containerColor = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                ) {
                    if (spotsLoading && spots.isEmpty()) {
                        ShimmerSpotsList()
                    } else {
                        SpotsSheet(
                            lotName = selectedLot!!.name,
                            spots = spots,
                            onReserve = { spotId ->
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch {
                                    val lot = selectedLot
                                    if (lot == null) { error = "Try again"; return@launch }
                                    try {
                                        val resp = api.reserveSpot(ReserveRequest(spotId))
                                        if (resp.isSuccessful) {
                                            val reservation = resp.body()
                                            if (reservation != null) {
                                                val label = spots.find { it.id == spotId }?.label ?: ""
                                                try {
                                                    ReservationAlarmReceiver.schedule(
                                                        ctx, reservation.id, lot.name, label, reservation.startTime
                                                    )
                                                } catch (_: Exception) {}
                                            }
                                            try {
                                                val refreshed = api.getSpots(lot.id)
                                                if (refreshed.isSuccessful) spots = refreshed.body() ?: emptyList()
                                            } catch (_: Exception) {}
                                        } else {
                                            error = "Failed to reserve"
                                        }
                                    } catch (e: Exception) {
                                        error = "Network error"
                                    }
                                }
                            },
                            onNavigate = { navigateToLot(selectedLot!!) }
                        )
                    }
                }
            }

            error?.let {
                Snackbar(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    containerColor = MaterialTheme.colorScheme.error,
                    action = { TextButton(onClick = { error = null }) { Text("OK", color = MaterialTheme.colorScheme.onError) } }
                ) { Text(it, color = MaterialTheme.colorScheme.onError) }
            }
        }
    }
}

@Composable
private fun BoxScope.ShimmerHint(loading: Boolean) {
    val infiniteTransition = rememberInfiniteTransition()
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse)
    )
    Surface(
        modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp).widthIn(max = 280.dp).alpha(if (loading) alpha else 1f),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        shadowElevation = 6.dp
    ) {
        Text(
            text = if (loading) "Loading..." else "Tap a marker to see spots",
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ShimmerSpotsList() {
    val infiniteTransition = rememberInfiniteTransition()
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.7f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse)
    )
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Box(modifier = Modifier.height(24.dp).width(200.dp).alpha(alpha).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp)))
        Spacer(Modifier.height(8.dp))
        Box(modifier = Modifier.height(16.dp).width(140.dp).alpha(alpha * 0.7f).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp)))
        Spacer(Modifier.height(20.dp))
        repeat(5) {
            Box(
                modifier = Modifier.fillMaxWidth().height(68.dp).padding(vertical = 4.dp)
                    .alpha(alpha * (1f - it * 0.1f))
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp))
            )
        }
    }
}
