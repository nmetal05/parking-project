package com.parking.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.parking.app.data.api.ParkingApi
import com.parking.app.data.models.Reservation
import com.parking.app.data.models.StatsResponse
import com.parking.app.data.notification.ReservationAlarmReceiver
import com.parking.app.data.ws.WebSocketManager
import com.parking.app.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

private val utcFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
private val localFmt = SimpleDateFormat("MMM d, HH:mm", Locale.US).apply { timeZone = TimeZone.getDefault() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReservationsScreen(api: ParkingApi, modifier: Modifier = Modifier) {
    var reservations by remember { mutableStateOf<List<Reservation>>(emptyList()) }
    var stats by remember { mutableStateOf<StatsResponse?>(null) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var cancelling by remember { mutableStateOf<Long?>(null) }
    var showCancelDialog by remember { mutableStateOf<Reservation?>(null) }
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    fun load() {
        scope.launch {
            try {
                val resp = api.getMyReservations()
                if (resp.isSuccessful) reservations = resp.body() ?: emptyList()
            } catch (_: Exception) {}
            try {
                val s = api.getStats()
                if (s.isSuccessful) stats = s.body()
            } catch (_: Exception) {}
            loading = false
            refreshing = false
        }
    }

    LaunchedEffect(Unit) { load() }

    LaunchedEffect(Unit) {
        WebSocketManager.events.collect { msg ->
            if (msg.type == "spot_update" || msg.type == "reservation_update") {
                load()
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
                TopAppBar(
            title = { Text("My Reservations", fontWeight = FontWeight.Bold) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primary, titleContentColor = MaterialTheme.colorScheme.onPrimary),
            actions = {
                IconButton(onClick = { load() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
        )

        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { refreshing = true; load() },
            modifier = Modifier.fillMaxSize()
        ) {
            if (loading && reservations.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    stats?.let { s ->
                        item { StatsHeader(stats = s) }
                    }

                    if (reservations.isEmpty()) {
                        item {
                            Column(modifier = Modifier.fillMaxWidth().padding(top = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(16.dp))
                                Text("No reservations yet", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Reserve a spot from the map", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    items(reservations, key = { it.id }) { res ->
                        ReservationCard(
                            reservation = res,
                            onCancel = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); showCancelDialog = res }
                        )
                    }
                }
            }
        }
    }

    showCancelDialog?.let { res ->
        AlertDialog(
            onDismissRequest = { showCancelDialog = null },
            title = { Text("Cancel Reservation?") },
            text = { Text("Spot will be freed for others.") },
            confirmButton = {
                Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                showCancelDialog = null
                                cancelling = res.id
                                scope.launch {
                                    try {
                                        api.cancelReservation(res.id)
                                        ReservationAlarmReceiver.cancel(ctx, res.id)
                                        load()
                                    } catch (_: Exception) {}
                                    cancelling = null
                                }
                            },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Cancel") }
            },
            dismissButton = { TextButton(onClick = { showCancelDialog = null }) { Text("Keep") } }
        )
    }
}

@Composable
private fun StatsHeader(stats: StatsResponse) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text("Overview", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                StatItem(Icons.Default.Receipt, "${stats.totalReservations}", "Total")
                StatItem(Icons.Default.Schedule, "${stats.activeReservations}", "Active")
                StatItem(Icons.Default.CheckCircle, "${stats.completedReservations}", "Done")
                StatItem(Icons.Default.AccessTime, "${stats.totalMinutesParked}", "Min")
            }
        }
    }
}

@Composable
private fun StatItem(icon: androidx.compose.ui.graphics.vector.ImageVector, value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(4.dp))
        Text(value, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f))
    }
}

@Composable
private fun ReservationCard(
    reservation: Reservation,
    onCancel: () -> Unit
) {
    val (icon, statusColor, label) = when (reservation.status) {
        "active" -> Triple(Icons.Default.Schedule, Orange500, "Active")
        "completed" -> Triple(Icons.Default.CheckCircle, Green500, "Completed")
        "cancelled" -> Triple(Icons.Default.Cancel, Gray400, "Cancelled")
        else -> Triple(Icons.Default.History, Gray600, reservation.status)
    }

    var remaining by remember { mutableIntStateOf(0) }
    LaunchedEffect(reservation.status) {
        if (reservation.status != "active") return@LaunchedEffect
        while (true) {
            remaining = remainingSeconds(reservation.endTime, System.currentTimeMillis())
            if (remaining <= 0) break
            delay(1000)
        }
    }

    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(12.dp), color = statusColor.copy(alpha = 0.12f), modifier = Modifier.size(44.dp)) {
                Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, tint = statusColor, modifier = Modifier.size(22.dp)) }
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("${reservation.lotName} · ${reservation.spotLabel}", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                Text(formatLocal(reservation.startTime) + " → " + formatLocal(reservation.endTime), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (reservation.status == "active") {
                    if (remaining > 0) {
                        val minutes = remaining / 60
                        val seconds = remaining % 60
                        val progress = remaining.toFloat() / (15 * 60)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                progress = { progress },
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = if (remaining < 120) MaterialTheme.colorScheme.error else statusColor,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "%2d:%02d".format(minutes, seconds),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = if (remaining < 120) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    } else {
                        Text("Expired", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Surface(shape = RoundedCornerShape(6.dp), color = statusColor.copy(alpha = 0.12f)) {
                Text(label, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), color = statusColor, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
            }
            if (reservation.status == "active") {
                TextButton(onClick = onCancel) {
                    Text("Cancel", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private fun remainingSeconds(endTime: String, now: Long): Int {
    return try {
        val end = utcFmt.parse(endTime)?.time ?: 0L
        val remaining = (end - now) / 1000
        remaining.coerceAtLeast(0).toInt()
    } catch (_: Exception) { 0 }
}

private fun formatLocal(utcTime: String): String {
    return try {
        localFmt.format(utcFmt.parse(utcTime)!!)
    } catch (_: Exception) { utcTime.take(16) }
}
