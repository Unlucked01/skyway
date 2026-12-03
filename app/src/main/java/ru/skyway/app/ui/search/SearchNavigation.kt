package ru.skyway.app.ui.search

import androidx.navigation.NavGraphBuilder
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.ui.navigation.Search
import androidx.navigation.compose.composable

fun NavGraphBuilder.searchScreen(
    onNavigateToResults: (SearchQuery) -> Unit,
    onOpenTrip: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    composable<Search> {
        SearchRoute(onNavigateToResults = onNavigateToResults, onOpenTrip = onOpenTrip, onOpenSettings = onOpenSettings)
    }
}
