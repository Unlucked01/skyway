package ru.skyway.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.skyway.app.data.settings.ThemeMode
import ru.skyway.app.ui.common.ObserveAsEvents
import ru.skyway.app.ui.common.entrance
import ru.skyway.app.ui.common.rememberEntranceClock
import ru.skyway.app.ui.components.LoadingContent
import ru.skyway.app.ui.components.SectionHeader
import ru.skyway.app.ui.components.SkyWayTopBar
import ru.skyway.app.ui.components.TonalIcon
import ru.skyway.app.ui.theme.SkyWayTheme

@Composable
fun SettingsRoute(
    onNavigateBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ObserveAsEvents(viewModel.effects) { effect ->
        when (effect) {
            is SettingsEffect.ShowMessage -> onShowMessage(effect.text)
            SettingsEffect.NavigateBack -> onNavigateBack()
        }
    }
    SettingsScreen(state = state, onEvent = viewModel::onEvent)
}

@Composable
fun SettingsScreen(state: SettingsUiState, onEvent: (SettingsEvent) -> Unit, modifier: Modifier = Modifier) {
    Scaffold(
        modifier = modifier,
        topBar = { SkyWayTopBar(title = { Text("Настройки") }, onNavigateBack = { onEvent(SettingsEvent.BackClicked) }) },
    ) { padding ->
        when (state) {
            SettingsUiState.Loading -> LoadingContent(Modifier.padding(padding))
            is SettingsUiState.Content -> SettingsContent(state, onEvent, Modifier.padding(padding))
        }
    }
}

@Composable
private fun SettingsContent(state: SettingsUiState.Content, onEvent: (SettingsEvent) -> Unit, modifier: Modifier) {
    val entrance = rememberEntranceClock()
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        SectionHeader("Оформление", Modifier.entrance(entrance, 0))
        SingleChoiceSegmentedButtonRow(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp)
                .entrance(entrance, 1),
        ) {
            ThemeMode.entries.forEachIndexed { index, mode ->
                SegmentedButton(
                    selected = state.themeMode == mode,
                    onClick = { onEvent(SettingsEvent.ThemeSelected(mode)) },
                    shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size),
                ) {
                    Text(mode.label())
                }
            }
        }
        SettingsItem(
            icon = Icons.Outlined.Palette,
            iconContainer = colors.tertiaryContainer,
            iconContent = colors.onTertiaryContainer,
            title = "Цвета из обоев",
            subtitle = if (state.dynamicColorSupported) "Material You, Android 12 и новее" else "Доступно на Android 12 и новее",
            modifier = Modifier
                .toggleable(
                    value = state.dynamicColor,
                    enabled = state.dynamicColorSupported,
                    role = Role.Switch,
                    onValueChange = { onEvent(SettingsEvent.DynamicColorChanged(it)) },
                )
                .entrance(entrance, 2),
        ) {
            // The row handles the click so the whole line is one touch target.
            Switch(
                checked = state.dynamicColor,
                onCheckedChange = null,
                enabled = state.dynamicColorSupported,
                thumbContent = if (state.dynamicColor) {
                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
                } else {
                    null
                },
            )
        }
        SectionHeader("Данные", Modifier.entrance(entrance, 3))
        SettingsItem(
            icon = Icons.AutoMirrored.Outlined.ArrowForward,
            iconContainer = colors.primaryContainer,
            iconContent = colors.onPrimaryContainer,
            title = "Источник цен",
            subtitle = "Google Flights через SerpApi",
            modifier = Modifier.entrance(entrance, 4),
        )
        SettingsItem(
            icon = Icons.Outlined.Storage,
            iconContainer = colors.secondaryContainer,
            iconContent = colors.onSecondaryContainer,
            title = "Очистить кэш поиска",
            subtitle = "Поездки и избранное останутся",
            modifier = Modifier
                .clickable(role = Role.Button) { onEvent(SettingsEvent.ClearCacheClicked) }
                .entrance(entrance, 5),
        )
        SectionHeader("О приложении", Modifier.entrance(entrance, 6))
        SettingsItem(
            icon = Icons.Outlined.Info,
            iconContainer = colors.surfaceContainerHigh,
            iconContent = colors.onSurfaceVariant,
            title = "SkyWay ${state.appVersion}".trim(),
            subtitle = "Учебный проект. Билеты не продаются.",
            modifier = Modifier.entrance(entrance, 7),
        )
    }
}

@Composable
private fun SettingsItem(
    icon: ImageVector,
    iconContainer: Color,
    iconContent: Color,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TonalIcon(icon, iconContainer, iconContent)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
    }
}

private fun ThemeMode.label(): String = when (this) {
    ThemeMode.SYSTEM -> "Система"
    ThemeMode.LIGHT -> "Светлая"
    ThemeMode.DARK -> "Тёмная"
}

@Preview(name = "Настройки", showBackground = true, heightDp = 760)
@Composable
private fun SettingsPreview() {
    SkyWayTheme {
        SettingsScreen(
            SettingsUiState.Content(ThemeMode.SYSTEM, dynamicColor = true, dynamicColorSupported = true, appVersion = "1.0"),
            onEvent = {},
        )
    }
}

@Preview(name = "Настройки — тёмная", showBackground = true, heightDp = 760)
@Composable
private fun SettingsDarkPreview() {
    SkyWayTheme(themeMode = ThemeMode.DARK) {
        SettingsScreen(
            SettingsUiState.Content(ThemeMode.DARK, dynamicColor = false, dynamicColorSupported = true, appVersion = "1.0"),
            onEvent = {},
        )
    }
}
