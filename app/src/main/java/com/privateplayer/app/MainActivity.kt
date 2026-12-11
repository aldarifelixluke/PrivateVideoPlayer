package com.privateplayer.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CollectionsBookmark
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.privateplayer.app.ui.MainViewModel
import com.privateplayer.app.ui.screens.CollectionScreen
import com.privateplayer.app.ui.screens.HomeScreen
import com.privateplayer.app.ui.screens.LockScreen
import com.privateplayer.app.ui.screens.PlayerScreen
import com.privateplayer.app.ui.screens.SettingsScreen
import com.privateplayer.app.ui.theme.PrivateVideoPlayerTheme

class MainActivity : FragmentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // FLAG_SECURE aktif permanen: blokir screenshot, perekaman layar, dan pratinjau Recent Apps
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        enableEdgeToEdge()

        setContent {
            PrivateVideoPlayerTheme {
                PrivatePlayerRoot(viewModel = viewModel)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            viewModel.authManager.lockIfRequired()
        }
    }
}

private enum class BottomTab(val route: String, val label: String) {
    HOME("beranda", "Beranda"),
    COLLECTION("koleksi", "Koleksi"),
    SETTINGS("pengaturan", "Pengaturan")
}

@Composable
private fun PrivatePlayerRoot(viewModel: MainViewModel) {
    val isLocked by viewModel.authManager.isLocked.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusMessage) {
        statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomBar = currentRoute in BottomTab.entries.map { it.route }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (showBottomBar) {
                    NavigationBar {
                        BottomTab.entries.forEach { tab ->
                            val icon = when (tab) {
                                BottomTab.HOME -> Icons.Default.Home
                                BottomTab.COLLECTION -> Icons.Default.CollectionsBookmark
                                BottomTab.SETTINGS -> Icons.Default.Settings
                            }
                            NavigationBarItem(
                                selected = currentRoute == tab.route,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(icon, contentDescription = tab.label) },
                                label = { Text(tab.label) }
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = BottomTab.HOME.route,
                modifier = Modifier.padding(innerPadding)
            ) {
                composable(BottomTab.HOME.route) {
                    HomeScreen(
                        viewModel = viewModel,
                        onPlayVideo = { video ->
                            navController.navigate("pemutar/${video.id}")
                        }
                    )
                }
                composable(BottomTab.COLLECTION.route) {
                    CollectionScreen(
                        viewModel = viewModel,
                        onPlayVideo = { video ->
                            navController.navigate("pemutar/${video.id}")
                        }
                    )
                }
                composable(BottomTab.SETTINGS.route) {
                    SettingsScreen(viewModel = viewModel)
                }
                composable(
                    route = "pemutar/{videoId}",
                    arguments = listOf(navArgument("videoId") { type = NavType.LongType })
                ) { backStackEntry ->
                    val vid = backStackEntry.arguments?.getLong("videoId") ?: 0L
                    PlayerScreen(
                        videoId = vid,
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }

        if (isLocked) {
            LockScreen(authManager = viewModel.authManager)
        }
    }
}
