package ru.skyway.app.ui.search

import androidx.navigation.NavGraphBuilder
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.ui.navigation.Search
import ru.skyway.app.ui.navigation.skyWayComposable

fun NavGraphBuilder.searchScreen(
    onNavigateToResults: (SearchQuery) -> Unit,
    onOpenTrip: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    skyWayComposable<Search> {
        SearchRoute(onNavigateToResults = onNavigateToResults, onOpenTrip = onOpenTrip, onOpenSettings = onOpenSettings)
    }
}
