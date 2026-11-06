package ru.skyway.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.skyway.app.data.settings.ThemeMode
import ru.skyway.app.ui.navigation.SkyWayNavHost

class MainActivity:ComponentActivity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState);enableEdgeToEdge()
        val app=application as SkyWayApplication
        setContent {
            val theme by app.themes.theme.collectAsStateWithLifecycle(ThemeMode.SYSTEM)
            val dark=theme==ThemeMode.DARK || (theme==ThemeMode.SYSTEM && isSystemInDarkTheme())
            val colors=if(dark) darkColorScheme(primary=Color(0xFF9CCAFF),background=Color(0xFF101419),surface=Color(0xFF101419),surfaceContainer=Color(0xFF1B222B),surfaceContainerLowest=Color(0xFF1B222B),onSurface=Color(0xFFF3F5F8),onSurfaceVariant=Color(0xFFA7B0BD),secondaryContainer=Color(0xFF233C60))
                else lightColorScheme(primary=Color(0xFF2463EB),background=Color(0xFFF4F6F8),surface=Color(0xFFF4F6F8),surfaceContainer=Color.White,surfaceContainerLowest=Color.White,onSurface=Color(0xFF171C25),onSurfaceVariant=Color(0xFF727B89),secondaryContainer=Color(0xFFE8EFFF))
            MaterialTheme(colorScheme=colors) {SkyWayNavHost(app,theme)}
        }
    }
}
