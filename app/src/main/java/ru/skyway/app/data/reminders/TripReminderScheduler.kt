package ru.skyway.app.data.reminders

import ru.skyway.app.model.SavedTrip

/** Keeps departure reminders in step with the trips table; called by the trip repository. */
interface TripReminderScheduler {
    fun schedule(trip: SavedTrip)
    fun cancel(tripId: String)

    object None : TripReminderScheduler {
        override fun schedule(trip: SavedTrip) = Unit
        override fun cancel(tripId: String) = Unit
    }
}
