package ru.skyway.app

import android.app.Application
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import ru.skyway.app.di.AppContainer
import ru.skyway.app.di.DefaultAppContainer
import ru.skyway.app.notifications.DepartureNotifications

class SkyWayApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = DefaultAppContainer(this)
        DepartureNotifications.createChannels(this)
    }
}

/** Used inside `viewModelFactory { initializer { ... } }` blocks. */
val CreationExtras.appContainer: AppContainer
    get() = (checkNotNull(this[APPLICATION_KEY]) as SkyWayApplication).container
