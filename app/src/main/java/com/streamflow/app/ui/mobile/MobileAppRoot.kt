package com.streamflow.app.ui.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.streamflow.app.core.navigation.StreamFlowDestination
import com.streamflow.app.ui.theme.StreamFlowColors

@Composable
fun MobileAppRoot() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: StreamFlowDestination.HOME.route

    Scaffold(
        containerColor = StreamFlowColors.Background,
        bottomBar = {
            NavigationBar(containerColor = StreamFlowColors.Surface) {
                StreamFlowDestination.entries.forEach { destination ->
                    NavigationBarItem(
                        selected = currentRoute == destination.route,
                        onClick = {
                            navController.navigate(destination.route) {
                                popUpTo(StreamFlowDestination.HOME.route) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = destination.icon(),
                                contentDescription = destination.label,
                            )
                        },
                        label = { Text(destination.label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = StreamFlowDestination.HOME.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp),
        ) {
            StreamFlowDestination.entries.forEach { destination ->
                composable(destination.route) {
                    MobilePlaceholderScreen(destination = destination)
                }
            }
        }
    }
}

@Composable
private fun MobilePlaceholderScreen(destination: StreamFlowDestination) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopStart,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = destination.label,
                style = MaterialTheme.typography.headlineMedium,
                color = StreamFlowColors.OnBackground,
            )
            Text(
                text = "Smartphone Mode • Phase 1 Foundation Ready",
                style = MaterialTheme.typography.bodyMedium,
                color = StreamFlowColors.Muted,
            )
        }
    }
}

private fun StreamFlowDestination.icon(): ImageVector = when (this) {
    StreamFlowDestination.HOME -> Icons.Filled.Home
    StreamFlowDestination.LIBRARY -> Icons.Filled.Language
    StreamFlowDestination.FAVORITES -> Icons.Filled.Favorite
    StreamFlowDestination.HISTORY -> Icons.Filled.History
    StreamFlowDestination.SETTINGS -> Icons.Filled.Settings
}
