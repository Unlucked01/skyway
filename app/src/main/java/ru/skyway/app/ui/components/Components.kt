package ru.skyway.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.skyway.app.ui.theme.SkyWayTheme

/** App frame built from slots: the caller decides what goes into each area. */
@Composable
fun SkyWayScaffold(
    bottomBar: @Composable () -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = modifier,
        bottomBar = bottomBar,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        // Each screen owns its top app bar and status-bar inset.
        contentWindowInsets = WindowInsets(0),
        content = content,
    )
}

/** Small top app bar with an optional Back button; the title is a slot (may carry a shared element). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkyWayTopBar(
    title: @Composable () -> Unit,
    onNavigateBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = title,
        modifier = modifier,
        navigationIcon = {
            if (onNavigateBack != null) {
                IconButton(onClick = onNavigateBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                }
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

/** Section title in primary, as in "Недавние поиски", "Дальше", "Оформление". */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

/** 40 dp tonal circle with an icon: leading element of list items. */
@Composable
fun TonalIcon(
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .background(containerColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(iconSize))
    }
}

/** Rounded label: "прямой", "через 14 дней", "−12% к обычному". */
@Composable
fun Pill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 28.dp,
    leadingIcon: ImageVector? = null,
) {
    Row(
        modifier = modifier
            .height(height)
            .background(containerColor, RoundedCornerShape(height / 2))
            .padding(horizontal = if (height < 24.dp) 8.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        leadingIcon?.let { Icon(it, contentDescription = null, tint = contentColor, modifier = Modifier.size(12.dp)) }
        Text(
            text,
            color = contentColor,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = if (height < 24.dp) 11.sp else 12.sp),
            maxLines = 1,
        )
    }
}

/** Key/value row with a primary leading icon; [value] is a slot so it can hold chips. */
@Composable
fun InfoRow(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    showDivider: Boolean = true,
    value: @Composable RowScope.() -> Unit = {},
) {
    Column(modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text(
                label,
                modifier = Modifier.weight(1f),
                style = InfoRowTextStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically, content = value)
        }
        if (showDivider) HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
    }
}

@Composable
fun InfoValue(text: String) {
    Text(text, style = InfoRowTextStyle, color = MaterialTheme.colorScheme.onSurface)
}

private val InfoRowTextStyle = TextStyle(fontSize = 15.sp, lineHeight = 20.sp)

/** Icon + text + action, shown instead of an empty list. */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    action: @Composable () -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        TonalIcon(
            icon = icon,
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            size = 72.dp,
            iconSize = 32.dp,
        )
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        action()
    }
}

@Composable
fun LoadingContent(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
fun MessageContent(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
}

/** Tabular figures keep times and prices aligned in columns. */
val TabularNums = TextStyle(fontFeatureSettings = "tnum")

@Preview(showBackground = true)
@Composable
private fun EmptyStatePreview() {
    SkyWayTheme {
        EmptyState(Icons.Outlined.FavoriteBorder, "Здесь пока пусто", "Отмечайте рейсы сердечком в выдаче.") {
            Button(onClick = {}) { Text("Найти рейсы") }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun InfoRowPreview() {
    SkyWayTheme {
        InfoRow(Icons.Outlined.Payments, "Цена при сохранении") { InfoValue("8 450 ₽") }
    }
}
