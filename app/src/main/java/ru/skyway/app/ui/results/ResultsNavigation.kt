package ru.skyway.app.ui.results

import androidx.navigation.NavGraphBuilder
import ru.skyway.app.model.SearchQuery
import ru.skyway.app.ui.navigation.Results
import androidx.navigation.compose.composable

fun NavGraphBuilder.resultsScreen(
    onOpenFlight: (String) -> Unit,
    onOpenDate: (SearchQuery) -> Unit,
    onNavigateBack: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    composable<Results> {
        ResultsRoute(
            onOpenFlight = onOpenFlight,
            onOpenDate = onOpenDate,
            onNavigateBack = onNavigateBack,
            onShowMessage = onShowMessage,
        )
    }
}
