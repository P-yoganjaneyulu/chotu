package com.chotu.ui.navigation

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import android.content.Intent
import com.chotu.core.memory.TaskHistoryEntity
import com.chotu.ui.components.ChotuNavigationDrawer
import com.chotu.ui.foundation.ChotuTheme
import com.chotu.mcp.ui.MCPServerScreen
import com.chotu.ui.screens.*
import com.chotu.voice.PreferencesManager
import kotlinx.coroutines.launch

sealed class Screen(val route: String) {
    object Splash : Screen("splash")
    object Onboarding : Screen("onboarding")
    object Home : Screen("home")
    object Account : Screen("account")
    object MCPServers : Screen("mcp_servers")
    object SessionDetail : Screen("session/{sessionId}") {
        fun createRoute(sessionId: String) = "session/$sessionId"
    }
    object ChatSession : Screen("chat/{sessionId}") {
        fun createRoute(sessionId: String) = "chat/$sessionId"
    }
}

@Composable
fun ChotuNavGraph(
    modifier: Modifier = Modifier,
    startDestination: String = Screen.Splash.route,
    preferencesManager: PreferencesManager,
    deepLinkIntent: Intent? = null
) {
    val navController = rememberNavController()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()

    // Handle deep links
    LaunchedEffect(deepLinkIntent) {
        deepLinkIntent?.let { intent ->
            navController.handleDeepLink(intent)
        }
    }

    // Shared sessions state - updated by HomeScreen when it's active
    var recentSessions by rememberSaveable { mutableStateOf<List<TaskHistoryEntity>>(emptyList()) }

    ChotuTheme {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ChotuNavigationDrawer(
                    recentSessions = recentSessions,
                    onSessionClick = { sessionId ->
                        coroutineScope.launch { drawerState.close() }
                        navController.navigate(Screen.SessionDetail.createRoute(sessionId))
                    },
                    onClose = {
                        coroutineScope.launch { drawerState.close() }
                    }
                )
            },
            gesturesEnabled = true
        ) {
            NavHost(
                navController = navController,
                startDestination = startDestination,
                modifier = modifier.fillMaxSize()
            ) {
                composable(
                    route = Screen.Splash.route,
                    enterTransition = { null },
                    exitTransition = { null }
                ) {
                    SplashScreen(
                        preferencesManager = preferencesManager,
                        onComplete = {
                            val destination = if (preferencesManager.isOnboardingCompleted()) {
                                Screen.Home.route
                            } else {
                                Screen.Onboarding.route
                            }
                            navController.navigate(destination) {
                                popUpTo(Screen.Splash.route) { inclusive = true }
                            }
                        }
                    )
                }

                composable(
                    route = Screen.Onboarding.route,
                    enterTransition = {
                        slideInHorizontally(
                            initialOffsetX = { it },
                            animationSpec = tween(durationMillis = 300)
                        ) + fadeIn()
                    },
                    exitTransition = {
                        slideOutHorizontally(
                            targetOffsetX = { -it },
                            animationSpec = tween(durationMillis = 250)
                        ) + fadeOut()
                    }
                ) {
                    OnboardingScreen(
                        preferencesManager = preferencesManager,
                        onComplete = {
                            preferencesManager.setOnboardingCompleted(true)
                            navController.navigate(Screen.Home.route) {
                                popUpTo(Screen.Onboarding.route) { inclusive = true }
                            }
                        }
                    )
                }

                composable(
                    route = Screen.Home.route,
                    enterTransition = {
                        slideInHorizontally(
                            initialOffsetX = { it },
                            animationSpec = tween(durationMillis = 300)
                        ) + fadeIn()
                    },
                    exitTransition = {
                        slideOutHorizontally(
                            targetOffsetX = { -it },
                            animationSpec = tween(durationMillis = 250)
                        ) + fadeOut()
                    }
                ) {
                    val viewModel: HomeViewModel = hiltViewModel()
                    val uiState by viewModel.uiState.collectAsState()

                    // Sync sessions to drawer
                    LaunchedEffect(uiState.recentSessions) {
                        recentSessions = uiState.recentSessions
                    }

                    HomeScreen(
                        onOpenDrawer = { coroutineScope.launch { drawerState.open() } },
                        onNavigateToAccount = {
                            navController.navigate(Screen.Account.route)
                        },
                        onNavigateToChat = { sessionId ->
                            navController.navigate(Screen.ChatSession.createRoute(sessionId))
                        },
                        viewModel = viewModel
                    )
                }

                composable(
                    route = Screen.ChatSession.route,
                    arguments = listOf(
                        navArgument("sessionId") { type = NavType.StringType }
                    ),
                    enterTransition = {
                        slideInHorizontally(
                            initialOffsetX = { it },
                            animationSpec = tween(durationMillis = 300)
                        ) + fadeIn()
                    },
                    exitTransition = {
                        slideOutHorizontally(
                            targetOffsetX = { -it },
                            animationSpec = tween(durationMillis = 250)
                        ) + fadeOut()
                    }
                ) { backStackEntry ->
                    val sessionId = backStackEntry.arguments?.getString("sessionId") ?: ""

                    if (sessionId.isBlank()) {
                        LaunchedEffect(Unit) {
                            navController.popBackStack()
                        }
                        return@composable
                    }

                    // Share the same HomeViewModel instance as HomeScreen
                    // Note: Home route must be on back stack when navigating to ChatSession
                    val homeBackStackEntry = navController.getBackStackEntry(Screen.Home.route)
                    val homeViewModel: HomeViewModel = hiltViewModel(homeBackStackEntry)

                    ChatSessionScreen(
                        sessionId = sessionId,
                        onNavigateBack = {
                            navController.popBackStack()
                        },
                        onOpenDrawer = {
                            coroutineScope.launch { drawerState.open() }
                        },
                        viewModel = homeViewModel
                    )
                }

                composable(
                    route = Screen.Account.route,
                    enterTransition = {
                        slideInHorizontally(
                            initialOffsetX = { it },
                            animationSpec = tween(durationMillis = 300)
                        ) + fadeIn()
                    },
                    exitTransition = {
                        slideOutHorizontally(
                            targetOffsetX = { -it },
                            animationSpec = tween(durationMillis = 250)
                        ) + fadeOut()
                    }
                ) {
                    AccountScreen(
                        onNavigateBack = {
                            navController.popBackStack()
                        },
                        onNavigateToMCPServers = {
                            navController.navigate(Screen.MCPServers.route)
                        }
                    )
                }

                composable(
                    route = Screen.MCPServers.route,
                    enterTransition = {
                        slideInHorizontally(
                            initialOffsetX = { it },
                            animationSpec = tween(durationMillis = 300)
                        ) + fadeIn()
                    },
                    exitTransition = {
                        slideOutHorizontally(
                            targetOffsetX = { -it },
                            animationSpec = tween(durationMillis = 250)
                        ) + fadeOut()
                    }
                ) {
                    MCPServerScreen(
                        onNavigateBack = {
                            navController.popBackStack()
                        }
                    )
                }

                composable(
                    route = Screen.SessionDetail.route,
                    arguments = listOf(
                        navArgument("sessionId") { type = NavType.StringType }
                    ),
                    deepLinks = listOf(
                        navDeepLink { uriPattern = "chotu://session/{sessionId}" }
                    ),
                    enterTransition = {
                        slideInHorizontally(
                            initialOffsetX = { it },
                            animationSpec = tween(durationMillis = 300)
                        ) + fadeIn()
                    },
                    exitTransition = {
                        slideOutHorizontally(
                            targetOffsetX = { -it },
                            animationSpec = tween(durationMillis = 250)
                        ) + fadeOut()
                    }
                ) { backStackEntry ->
                    val sessionId = backStackEntry.arguments?.getString("sessionId") ?: ""

                    if (sessionId.isBlank()) {
                        LaunchedEffect(Unit) {
                            navController.popBackStack()
                        }
                        return@composable
                    }

                    SessionDetailScreen(
                        sessionId = sessionId,
                        onNavigateBack = {
                            navController.popBackStack()
                        }
                    )
                }
            }
        }
    }
}
