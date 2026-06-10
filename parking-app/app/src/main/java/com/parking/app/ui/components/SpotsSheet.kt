package com.parking.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.parking.app.data.models.ParkingSpot
import com.parking.app.ui.theme.*

@Composable
fun SpotsSheet(
    lotName: String,
    spots: List<ParkingSpot>,
    onReserve: (Long) -> Unit,
    onNavigate: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
    ) {
        Text(
            text = lotName,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "${spots.size} spots • ${spots.count { it.state == "available" }} available",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(16.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            items(spots) { spot ->
                SpotCard(spot = spot, onReserve = onReserve, onNavigate = onNavigate)
            }
        }
    }
}

@Composable
private fun SpotCard(
    spot: ParkingSpot,
    onReserve: (Long) -> Unit,
    onNavigate: () -> Unit
) {
    val (bgColor, stateColor, stateLabel) = when (spot.state) {
        "available" -> Triple(Green100, Green500, "Available")
        "reserved" -> Triple(Orange100, Orange500, "Reserved")
        "parked" -> Triple(Red100, Red500, "Occupied")
        else -> Triple(Gray200, Gray400, spot.state)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = bgColor,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = spot.label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = stateColor
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Spot ${spot.label}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stateLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = stateColor,
                    fontWeight = FontWeight.Medium
                )
            }
            IconButton(onClick = onNavigate) {
                Icon(Icons.Default.NearMe, contentDescription = "Navigate", tint = MaterialTheme.colorScheme.primary)
            }
            if (spot.state == "available") {
                Spacer(Modifier.width(4.dp))
                Button(
                    onClick = { onReserve(spot.id) },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text(
                        "Reserve",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            } else {
                Spacer(Modifier.width(4.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = bgColor
                ) {
                    Text(
                        text = stateLabel,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        color = stateColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

