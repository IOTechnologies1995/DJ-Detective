package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.ui.screens.CaseLogScreen
import com.example.ui.screens.CuratorScreen
import com.example.ui.screens.InvestigateScreen
import com.example.ui.theme.DjDetectiveTheme
import kotlinx.coroutines.launch

private const val ROUTE_INVESTIGATE = "investigate"
private const val ROUTE_CASE_LOG = "case_log"
private const val ROUTE_CURATOR = "curator"

private data class NavDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val destinations = listOf(
    NavDestination(
        route = ROUTE_INVESTIGATE,
        labelRes = R.string.nav_investigate,
        selectedIcon = Icons.Filled.Search,
        unselectedIcon = Icons.Outlined.Search
    ),
    NavDestination(
        route = ROUTE_CASE_LOG,
        labelRes = R.string.nav_case_log,
        selectedIcon = Icons.Filled.History,
        unselectedIcon = Icons.Outlined.History
    ),
    NavDestination(
        route = ROUTE_CURATOR,
        labelRes = R.string.nav_curator,
        selectedIcon = Icons.Filled.AutoAwesome,
        unselectedIcon = Icons.Outlined.AutoAwesome
    )
)

@Composable
fun DjDetectiveApp(
    viewModel: DetectiveViewModel = viewModel()
) {
    val lyricsQuery by viewModel.lyricsQuery.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val recommendationState by viewModel.recommendationState.collectAsStateWithLifecycle()
    val micState by viewModel.micState.collectAsStateWithLifecycle()
    val curatorState by viewModel.curatorState.collectAsStateWithLifecycle()
    val bookmarkedSongs by viewModel.bookmarkedSongs.collectAsStateWithLifecycle()
    val isDarkConsole by viewModel.isDarkConsole.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val caseHistory by viewModel.caseHistory.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_INVESTIGATE

    val bookmarkedKeys = remember(bookmarkedSongs) {
        bookmarkedSongs.map { it.songKey }.toSet()
    }

    LaunchedEffect(playbackState.errorMessage) {
        val message = playbackState.errorMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            viewModel.clearPlaybackError()
        }
    }

    DjDetectiveTheme(darkTheme = isDarkConsole) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            val useNavRail = maxWidth >= 600.dp
            val isScanning = uiState is DetectiveUiState.Investigating || micState is MicRecordingState.Recording

            val navigateTo: (String) -> Unit = { route ->
                navController.navigate(route) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.navigationBars,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    DetectiveTopBar(
                        isScanning = isScanning,
                        isListening = micState is MicRecordingState.Recording,
                        isDarkConsole = isDarkConsole,
                        onToggleTheme = viewModel::toggleTheme
                    )
                },
                bottomBar = {
                    if (!useNavRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            destinations.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTo(dest.route) },
                                    icon = {
                                        DestinationIconWithBadge(
                                            dest = dest,
                                            selected = selected,
                                            caseCount = caseHistory.size,
                                            bookmarkCount = bookmarkedSongs.size
                                        )
                                    },
                                    label = { Text(stringResource(dest.labelRes)) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primary,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag("nav_${dest.route}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            Spacer(modifier = Modifier.padding(top = 12.dp))
                            destinations.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTo(dest.route) },
                                    icon = {
                                        DestinationIconWithBadge(
                                            dest = dest,
                                            selected = selected,
                                            caseCount = caseHistory.size,
                                            bookmarkCount = bookmarkedSongs.size
                                        )
                                    },
                                    label = { Text(stringResource(dest.labelRes)) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primary,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag("rail_${dest.route}")
                                )
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_INVESTIGATE,
                        modifier = Modifier.weight(1f)
                    ) {
                        composable(ROUTE_INVESTIGATE) {
                            InvestigateScreen(
                                lyricsQuery = lyricsQuery,
                                uiState = uiState,
                                recommendationState = recommendationState,
                                micState = micState,
                                bookmarkedKeys = bookmarkedKeys,
                                playbackState = playbackState,
                                onLyricsChanged = viewModel::onLyricsChanged,
                                onClearLyrics = viewModel::clearLyrics,
                                onInvestigate = viewModel::investigateLyrics,
                                onStartMic = viewModel::startMicListening,
                                onStopMic = viewModel::stopMicAndIdentify,
                                onCancelMic = viewModel::cancelMicListening,
                                onMicPermissionDenied = {
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            context.getString(R.string.mic_permission_denied)
                                        )
                                    }
                                },
                                onRetryMisidentified = viewModel::retryAnalysisForMisidentified,
                                onRetryAfterError = viewModel::retryAfterError,
                                onConfirmMatch = viewModel::confirmSongMatch,
                                onRetryRecommendations = viewModel::retryRecommendations,
                                onToggleBookmarkSong = viewModel::toggleBookmarkSong,
                                onTogglePreview = viewModel::togglePreview
                            )
                        }

                        composable(ROUTE_CASE_LOG) {
                            CaseLogScreen(
                                cases = caseHistory,
                                onOpenCase = { savedCase ->
                                    viewModel.openSavedCase(savedCase)
                                    navigateTo(ROUTE_INVESTIGATE)
                                },
                                onTogglePin = viewModel::togglePinCase,
                                onDeleteCase = viewModel::deleteCase,
                                onClearUnpinned = viewModel::clearUnpinnedCases
                            )
                        }

                        composable(ROUTE_CURATOR) {
                            CuratorScreen(
                                bookmarkedSongs = bookmarkedSongs,
                                curatorState = curatorState,
                                playbackState = playbackState,
                                onRemoveBookmark = viewModel::removeBookmark,
                                onToggleBookmarkTrack = viewModel::toggleBookmarkRecommended,
                                onRefreshCurator = viewModel::refreshCuratorSuggestions,
                                onTogglePreview = viewModel::togglePreview
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DestinationIconWithBadge(
    dest: NavDestination,
    selected: Boolean,
    caseCount: Int,
    bookmarkCount: Int
) {
    val icon = if (selected) dest.selectedIcon else dest.unselectedIcon
    val badgeCount = when (dest.route) {
        ROUTE_CASE_LOG -> caseCount
        ROUTE_CURATOR -> bookmarkCount
        else -> 0
    }

    if (badgeCount > 0) {
        BadgedBox(
            badge = {
                Badge(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Text(if (badgeCount > 99) "99+" else "$badgeCount")
                }
            }
        ) {
            Icon(imageVector = icon, contentDescription = null)
        }
    } else {
        Icon(imageVector = icon, contentDescription = null)
    }
}

@Composable
private fun DetectiveTopBar(
    isScanning: Boolean,
    isListening: Boolean,
    isDarkConsole: Boolean,
    onToggleTheme: () -> Unit
) {
    val cyan = MaterialTheme.colorScheme.primary
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, cyan.copy(alpha = 0.6f))
                ) {
                    Box(
                        modifier = Modifier.size(36.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            tint = cyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(cyan)
                                )
                                Text(
                                    text = when {
                                        isListening -> "LISTENING"
                                        isScanning -> "TRACING"
                                        else -> "READY"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cyan
                                )
                            }
                        }
                    }
                }
            }

            IconButton(
                onClick = onToggleTheme,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("theme_toggle_button")
            ) {
                Icon(
                    imageVector = if (isDarkConsole) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                    contentDescription = stringResource(R.string.cd_toggle_theme),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}
