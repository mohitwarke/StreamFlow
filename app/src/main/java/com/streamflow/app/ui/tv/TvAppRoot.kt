package com.streamflow.app.ui.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.streamflow.app.core.navigation.StreamFlowDestination
import com.streamflow.app.ui.theme.StreamFlowColors

@Composable
fun TvAppRoot() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: StreamFlowDestination.HOME.route

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(StreamFlowColors.Background),
    ) {
        TvNavigationRail(
            currentRoute = currentRoute,
            onSelectDestination = { destination ->
                navController.navigate(destination.route) {
                    popUpTo(StreamFlowDestination.HOME.route) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            },
        )

        NavHost(
            navController = navController,
            startDestination = StreamFlowDestination.HOME.route,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = 36.dp, vertical = 28.dp),
        ) {
            StreamFlowDestination.entries.forEach { destination ->
                composable(destination.route) {
                    TvPlaceholderScreen(destination = destination)
                }
            }
        }
    }
}

@Composable
private fun TvNavigationRail(
    currentRoute: String,
    onSelectDestination: (StreamFlowDestination) -> Unit,
) {
    Column(
        modifier = Modifier
            .width(210.dp)
            .fillMaxHeight()
            .background(StreamFlowColors.Surface)
            .padding(horizontal = 16.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "StreamFlow",
            color = StreamFlowColors.Primary,
            fontSize = 24.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))

        StreamFlowDestination.entries.forEach { destination ->
            val selected = currentRoute == destination.route
            Surface(
                onClick = { onSelectDestination(destination) },
                modifier = Modifier.fillMaxWidth(),
                shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(12.dp)),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = if (selected) StreamFlowColors.SurfaceVariant else StreamFlowColors.Surface,
                    focusedContainerColor = StreamFlowColors.Primary,
                    contentColor = StreamFlowColors.OnSurface,
                    focusedContentColor = StreamFlowColors.OnPrimary,
                ),
                border = ClickableSurfaceDefaults.border(
                    focusedBorder = Border(
                        border = BorderStroke(2.dp, StreamFlowColors.FocusBorder),
                        shape = RoundedCornerShape(12.dp),
                    ),
                ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = destination.icon(),
                        contentDescription = destination.label,
                    )
                    Text(
                        text = destination.label,
                        fontSize = 16.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun TvPlaceholderScreen(destination: StreamFlowDestination) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopStart,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = destination.label,
                color = StreamFlowColors.OnBackground,
                fontSize = 32.sp,
            )
            Text(
                text = "Android TV Mode • Phase 1 Foundation Ready",
                color = StreamFlowColors.Muted,
                fontSize = 18.sp,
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
