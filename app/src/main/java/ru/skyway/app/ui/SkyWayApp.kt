package ru.skyway.app.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.core.content.ContextCompat
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.launch
import ru.skyway.app.data.reminders.shouldRequestNotificationPermission
import ru.skyway.app.ui.components.SkyWayScaffold
import ru.skyway.app.ui.navigation.AppActions
import ru.skyway.app.ui.navigation.Results
import ru.skyway.app.ui.navigation.SkyWayNavHost
import ru.skyway.app.ui.navigation.TopLevelDestination
import ru.skyway.app.ui.navigation.navigateToTopLevel
import ru.skyway.app.ui.navigation.topLevelDestination
import ru.skyway.app.ui.navigation.topLevelForDeepLink
import ru.skyway.app.ui.theme.MotionDurations

@Composable
fun SkyWayApp(navController: NavHostController = rememberNavController()) {
    val context = LocalContext.current
    // Survives recompositions; snackbars are UI-only, the text comes from ViewModel effects.
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Asked once, when the first trip is saved; denial only means no departure reminders.
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) {
            scope.launch {
                snackbarHostState.showSnackbar("Без уведомлений напоминаний о вылете не будет. Их можно включить в настройках Android")
            }
        }
    }

    val actions = remember(scope, snackbarHostState) {
        AppActions(
            showMessage = { text -> scope.launch { snackbarHostState.showSnackbar(text) } },
            showUndo = { text, onUndo ->
                scope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val result = snackbarHostState.showSnackbar(text, actionLabel = "Отменить", duration = SnackbarDuration.Short)
                    if (result == SnackbarResult.ActionPerformed) onUndo()
                }
            },
            requestNotificationPermission = {
                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
                if (shouldRequestNotificationPermission(isFirstTrip = true, alreadyGranted = granted)) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            },
        )
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val currentTopLevel = destination.topLevelDestination()

    // Inner screens (results, details) keep the tab they were opened from highlighted.
    var selectedTab by rememberSaveable { mutableStateOf(TopLevelDestination.SEARCH) }
    LaunchedEffect(currentTopLevel) {
        if (currentTopLevel != null) selectedTab = currentTopLevel
    }

    // Launcher shortcut: open its tab once (not again after rotation, the intent is unchanged).
    val activity = LocalActivity.current
    var shortcutHandled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!shortcutHandled) {
            shortcutHandled = true
            topLevelForDeepLink(activity?.intent?.dataString)?.let { navController.navigateToTopLevel(it) }
        }
    }

    SkyWayScaffold(
        bottomBar = {
            AnimatedVisibility(
                visible = destination.showsBottomBar(),
                enter = expandVertically(tween(MotionDurations.MEDIUM)),
                exit = shrinkVertically(tween(MotionDurations.MEDIUM)),
            ) {
                SkyWayBottomBar(
                    selected = selectedTab,
                    onSelect = { tab ->
                        selectedTab = tab
                        navController.navigateToTopLevel(tab)
                    },
                )
            }
        },
        snackbarHostState = snackbarHostState,
    ) { padding ->
        SkyWayNavHost(
            navController = navController,
            actions = actions,
            // Screens below draw their own top bars; the bottom inset is already taken by the bar.
            modifier = Modifier
                .padding(padding)
                .consumeWindowInsets(padding),
        )
    }
}

// Details and settings are full-screen, as in the mockups.
private fun NavDestination?.showsBottomBar(): Boolean =
    this == null || topLevelDestination() != null || hasRoute<Results>()

@Composable
private fun SkyWayBottomBar(selected: TopLevelDestination, onSelect: (TopLevelDestination) -> Unit) {
    // With very large fonts labels do not fit: show icons and keep the label for TalkBack.
    val largeText = LocalDensity.current.fontScale >= 1.5f
    NavigationBar {
        TopLevelDestination.entries.forEach { tab ->
            val isSelected = tab == selected
            NavigationBarItem(
                selected = isSelected,
                onClick = { onSelect(tab) },
                icon = {
                    Icon(
                        if (isSelected) tab.selectedIcon else tab.icon,
                        contentDescription = if (largeText) tab.label else null,
                    )
                },
                label = if (largeText) null else { { Text(tab.label) } },
            )
        }
    }
}
