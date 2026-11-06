package ru.skyway.app.ui.navigation

import kotlinx.serialization.Serializable
import ru.skyway.app.model.SearchQuery

// Type-safe destinations (Navigation Compose 2.8+). Arguments are read with toRoute().

@Serializable
data object Search

@Serializable
data class Results(val origin: String, val destination: String, val date: String) {
    constructor(query: SearchQuery) : this(query.origin, query.destination, query.date)

    fun toQuery() = SearchQuery(origin, destination, date)
}

@Serializable
data class FlightDetails(val id: String)

@Serializable
data object Favorites

@Serializable
data object Trips {
    const val DEEP_LINK = "skyway://trips"
}

@Serializable
data class TripDetails(val id: String) {
    companion object {
        const val DEEP_LINK_BASE = "skyway://trip"
    }
}

@Serializable
data object Scanner {
    const val DEEP_LINK = "skyway://scanner"
}

@Serializable
data object Settings
