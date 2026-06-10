package com.parking.app

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.outlined.LocalParking
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.parking.app.data.api.RetrofitClient
import com.parking.app.data.ws.WebSocketManager
import com.parking.app.ui.*
import com.parking.app.ui.theme.ParkingAppTheme

data class BottomNavItem(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val navItems = listOf(
    BottomNavItem("Map", Icons.Filled.LocalParking, Icons.Outlined.LocalParking),
    BottomNavItem("Reservations", Icons.Filled.Receipt, Icons.Outlined.Receipt),
    BottomNavItem("Profile", Icons.Filled.Person, Icons.Outlined.Person)
)

@Composable
fun ParkingApp() {
    val context = LocalContext.current
    val activity = context as MainActivity
    var isLoggedIn by remember { mutableStateOf(activity.tokenManager.isLoggedIn()) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var isDarkMode by remember { mutableStateOf(false) }
    var showSplash by remember { mutableStateOf(true) }

    if (showSplash) {
        ParkingAppTheme(darkTheme = isDarkMode) {
            SplashScreen(onFinished = { showSplash = false })
        }
        return
    }

    if (!isLoggedIn) {
        LaunchedEffect(Unit) { WebSocketManager.disconnect() }
        ParkingAppTheme(darkTheme = isDarkMode) {
            LoginScreen(
                api = remember { RetrofitClient.create(activity.tokenManager) },
                tokenManager = activity.tokenManager,
                onLoginSuccess = {
                    isLoggedIn = true
                    selectedTab = 0
                }
            )
        }
        return
    }

    val api = remember { RetrofitClient.create(activity.tokenManager) }

    LaunchedEffect(isLoggedIn) {
        if (isLoggedIn) WebSocketManager.connect()
    }

    ParkingAppTheme(darkTheme = isDarkMode) {
        Scaffold(
            bottomBar = {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = NavigationBarDefaults.Elevation
                ) {
                    navItems.forEachIndexed { index, item ->
                        NavigationBarItem(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            icon = {
                                Icon(
                                    if (selectedTab == index) item.selectedIcon else item.unselectedIcon,
                                    contentDescription = item.label
                                )
                            },
                            label = {
                                Text(
                                    item.label,
                                    fontSize = 11.sp,
                                    fontWeight = if (selectedTab == index) FontWeight.SemiBold else FontWeight.Normal
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        )
                    }
                }
            }
        ) { padding ->
            val bottomPad = Modifier.padding(bottom = padding.calculateBottomPadding())
            when (selectedTab) {
                0 -> MapScreen(api = api, modifier = bottomPad)
                1 -> ReservationsScreen(api = api, modifier = bottomPad)
                2 -> ProfileScreen(
                    api = api,
                    isDarkMode = isDarkMode,
                    onToggleDarkMode = { isDarkMode = !isDarkMode },
                    onLogout = {
                        activity.tokenManager.clearToken()
                        isLoggedIn = false
                        selectedTab = 0
                    },
                    modifier = bottomPad
                )
            }
        }
    }
}
