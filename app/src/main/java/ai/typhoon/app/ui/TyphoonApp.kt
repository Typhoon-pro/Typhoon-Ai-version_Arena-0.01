package ai.typhoon.app.ui

import ai.typhoon.app.features.chat.ChatScreen
import ai.typhoon.app.features.memory.MemoryScreen
import ai.typhoon.app.features.settings.SettingsScreen
import ai.typhoon.app.features.vision.VisionScreen
import ai.typhoon.app.features.voice.VoiceScreen
import ai.typhoon.app.ui.components.GlassCard
import ai.typhoon.app.ui.theme.TyphoonTheme
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController

/** Top-level destinations. Kept small on purpose — five is plenty. */
private enum class Destination(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    Chat("chat", "Chat", Icons.Default.ChatBubbleOutline),
    Voice("voice", "Voice", Icons.Default.Mic),
    Vision("vision", "Vision", Icons.Default.CenterFocusStrong),
    Memory("memory", "Memory", Icons.Default.Memory),
    Settings("settings", "Settings", Icons.Default.Settings),
}

/**
 * Root composable: theme + scaffold + navigation graph.
 * Transitions are short cross-fades so the app feels instant rather than animated.
 */
@Composable
fun TyphoonApp(
    themeMode: String,
    dynamicColor: Boolean,
    startInVoiceMode: Boolean,
    onScanRequested: () -> Unit,
) {
    TyphoonTheme(themeMode = themeMode, dynamicColor = dynamicColor) {
        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination

        val startRoute = if (startInVoiceMode) Destination.Voice.route else Destination.Chat.route

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.background,
                            MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                    ),
                ),
        ) {
            Column(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .weight(1f)
                        .statusBarsPadding(),
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = startRoute,
                        enterTransition = {
                            fadeIn(tween(220)) + slideIntoContainer(
                                AnimatedContentTransitionScope.SlideDirection.Up,
                                tween(240),
                            )
                        },
                        exitTransition = { fadeOut(tween(160)) },
                        popEnterTransition = { fadeIn(tween(220)) },
                        popExitTransition = {
                            fadeOut(tween(160)) + slideOutOfContainer(
                                AnimatedContentTransitionScope.SlideDirection.Down,
                                tween(220),
                            )
                        },
                    ) {
                        composable(Destination.Chat.route) {
                            ChatScreen(
                                onOpenVoice = { navController.navigate(Destination.Voice.route) },
                                onOpenSettings = { navController.navigate(Destination.Settings.route) },
                            )
                        }
                        composable(Destination.Voice.route) {
                            VoiceScreen(onBackToChat = { navController.navigate(Destination.Chat.route) })
                        }
                        composable(Destination.Vision.route) {
                            VisionScreen(onScanRequested = onScanRequested)
                        }
                        composable(Destination.Memory.route) {
                            MemoryScreen()
                        }
                        composable(Destination.Settings.route) {
                            SettingsScreen(
                                onAbout = {
                                    navController.navigate("about")
                                },
                            )
                        }
                        composable("about") {
                            AboutScreen(onBack = { navController.popBackStack() })
                        }
                    }
                }

                TyphoonNavigationBar(
                    destinations = Destination.entries,
                    selectedRoute = when {
                        currentRoute == null -> startRoute
                        else -> Destination.entries.firstOrNull { d ->
                            currentRoute.hierarchy.any { it.route == d.route }
                        }?.route ?: startRoute
                    },
                    onSelect = { destination ->
                        navController.navigate(destination.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun TyphoonNavigationBar(
    destinations: List<Destination>,
    selectedRoute: String,
    onSelect: (Destination) -> Unit,
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        tonalElevation = 0.dp,
        modifier = Modifier
            .navigationBarsPadding()
            .padding(horizontal = 12.dp)
            .padding(bottom = 8.dp)
            .clip(RoundedCornerShape(26.dp)),
    ) {
        destinations.forEach { destination ->
            val selected = destination.route == selectedRoute
            NavigationBarItem(
                selected = selected,
                onClick = { onSelect(destination) },
                icon = {
                    Icon(
                        destination.icon,
                        contentDescription = destination.label,
                        modifier = Modifier.size(22.dp),
                    )
                },
                label = {
                    Text(
                        destination.label,
                        style = MaterialTheme.typography.labelSmall,
                    )
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}

@Composable
private fun AboutScreen(onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                "Typhoon",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "A calm, capable assistant that runs on your phone and answers to you.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                "Principles",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "• On-device first: skills, memory and vision work without a network.\n" +
                    "• Consent before capability: nothing sensitive happens until you allow it.\n" +
                    "• No dark patterns: no analytics, no ads, no hidden uploads.\n" +
                    "• Honest limits: if it can't do something, it says so.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(
            "Back",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color(0x14FFFFFF))
                .clickable(onClick = onBack)
                .padding(horizontal = 28.dp, vertical = 12.dp),
        )
    }
}
