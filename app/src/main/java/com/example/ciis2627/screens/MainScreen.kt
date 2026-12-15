package com.example.ciis2627.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ciis2627.JoyRunApp
import com.example.ciis2627.icons.add
import com.example.ciis2627.icons.group
import com.example.ciis2627.icons.home
import com.example.ciis2627.icons.map
import com.example.ciis2627.icons.settings
import com.example.ciis2627.theme.JoyRunTextButton
import com.example.ciis2627.theme.JoyRunTheme
import com.example.ciis2627.ui.JoyRunTheme as VoiceNavTheme
import com.example.ciis2627.screens.friends.FriendsScreen
import com.example.ciis2627.screens.profile.ProfileScreen
import androidx.compose.foundation.clickable
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import com.example.ciis2627.R
enum class DESTINATIONS(val route: String, val label: String, val icon: ImageVector ) {
    HOME("home", "Home", home),
    FRIENDS("friends", "Friends", group),
    MAP("map", "Map", map)
}

@Composable
fun MainScreen(
    modifier: Modifier = Modifier,
    userName: String = "Runner",
    userId: String = "",
    onLogout: () -> Unit = {},
    authLoading: Boolean = false
) {
    val navController = rememberNavController()
    val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route
    val goHome: () -> Unit = {
        if (navController.currentDestination?.route != "home") {
            if (!navController.popBackStack("home", false)) {
                navController.navigate("home") {
                    launchSingleTop = true
                }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopBar(
                modifier = modifier,
                isProfileSelected = currentRoute == "profile",
                onHomeClick = goHome,
                onProfileClick = {
                    if (currentRoute == "profile") {
                        goHome()
                    } else {
                        navController.navigate("profile") {
                            launchSingleTop = true
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (
                currentRoute != DESTINATIONS.MAP.route &&
                currentRoute != "profile"
            ) {
                NewRunButton()
            }
        },
        bottomBar = {
            BottomBar(modifier = modifier, navController = navController)
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = DESTINATIONS.HOME.route,
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) {
            composable(DESTINATIONS.HOME.route) {
                Box(Modifier.padding(horizontal = 16.dp)) { HomeScreen(userName = userName) }
            }
            composable(DESTINATIONS.MAP.route) {
                // Full-width map, no side padding.
                VoiceNavTheme { JoyRunApp() }
            }
            composable(DESTINATIONS.FRIENDS.route) {
                Box(Modifier.padding(horizontal = 16.dp)) { FriendsScreen(userId = userId) }
            }
            composable("profile") {
                ProfileScreen(
                    userId = userId,
                    onLogout = onLogout,
                    authLoading = authLoading
                )
            }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopBar(
    modifier: Modifier = Modifier,
    onProfileClick: () -> Unit = {},
    onHomeClick: () -> Unit = {},
    isProfileSelected: Boolean = false
) {
    val darkGreen = Color(0xFF234B35)

    TopAppBar(
        modifier = modifier,
        title = {
            Text(
                text = "JoyRun",
                style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.clickable {
                    onHomeClick()
                }
            )
        },
        actions = {
            IconButton(
                onClick = onProfileClick,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = if (isProfileSelected)
                        darkGreen else Color.Transparent,
                    contentColor = if (isProfileSelected)
                        Color.White else darkGreen
                )
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_profile),
                    contentDescription = "My profile"
                )
            }
        }
    )
}
@Composable
fun BottomBar(modifier: Modifier = Modifier, navController: NavController) {
    NavigationBar {
        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentDestination = navBackStackEntry?.destination

        DESTINATIONS.entries.forEach { screen ->
            NavigationBarItem(
                selected = currentDestination?.route == screen.route,
                onClick = {
                    if (screen == DESTINATIONS.HOME) {
                        if (currentDestination?.route != screen.route) {
                            if (!navController.popBackStack(screen.route, false)) {
                                navController.navigate(screen.route) {
                                    launchSingleTop = true
                                }
                            }
                        }
                    } else {
                        navController.navigate(screen.route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                },
                icon = { Icon(screen.icon, contentDescription = screen.label) },
                label = { Text(screen.label) }
            )
        }
    }
}


@Composable
fun NewRunButton() {
    FloatingActionButton(
        onClick = {},
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary
    ) {
        Icon(
            imageVector = add,
            contentDescription = "Start a new Run"
        )
    }
}

@Preview
@Composable
fun MainScreenPreview() {
    JoyRunTheme {
        MainScreen()
    }

}