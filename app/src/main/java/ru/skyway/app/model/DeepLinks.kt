package ru.skyway.app.model

/** Shared deep-link URI contract used by navigation and system notifications without cross-layer coupling. */
object DeepLinks {
    const val TRIP_BASE = "skyway://trip"
    const val TRIPS = "skyway://trips"
    const val SCANNER = "skyway://scanner"

    fun tripUri(tripId: String): String = "$TRIP_BASE/$tripId"
}
