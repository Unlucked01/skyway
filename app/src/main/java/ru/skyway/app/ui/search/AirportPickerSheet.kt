package ru.skyway.app.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import ru.skyway.app.model.Airport
import ru.skyway.app.ui.common.entrance
import ru.skyway.app.ui.common.rememberEntranceClock
import ru.skyway.app.ui.components.SectionHeader
import ru.skyway.app.ui.preview.PreviewData
import ru.skyway.app.ui.theme.SkyWayTheme

/** Mockup "Выбор аэропорта": search field, "Совпадения" with the typed part highlighted, "Недавние". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AirportPickerSheet(
    title: String,
    airports: List<Airport>,
    recent: List<Airport>,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    // Re-filters only when the typed text or the airport list actually changes.
    val matches by remember(airports) { derivedStateOf { matchAirports(airports, query) } }
    val select: (String) -> Unit = { iata ->
        onSelect(iata)
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        // Full height, but the scrim stays visible above it (mockup: sheet starts under the top bar).
        modifier = Modifier
            .statusBarsPadding()
            .padding(top = 8.dp),
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        AirportPickerContent(title, query, { query = it }, matches, airports, recent, select)
    }
}

@Composable
private fun AirportPickerContent(
    title: String,
    query: String,
    onQueryChange: (String) -> Unit,
    matches: List<Airport>,
    airports: List<Airport>,
    recent: List<Airport>,
    onSelect: (String) -> Unit,
) {
    val entrance = rememberEntranceClock()
    Column(Modifier.imePadding()) {
        Text(
            title,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            style = MaterialTheme.typography.titleLarge,
        )
        TextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            placeholder = { Text("Город или код аэропорта") },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Очистить")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
        )
        // Entrance stagger indices continue across sections.
        val shownMatches = if (query.isNotBlank()) matches.size else 0
        LazyColumn(Modifier.fillMaxWidth()) {
            if (query.isNotBlank()) {
                item(key = "matches") { SectionHeader("Совпадения", Modifier.padding(top = 0.dp)) }
                if (matches.isEmpty()) {
                    item(key = "nothing") {
                        Text(
                            "Такого аэропорта нет в справочнике",
                            modifier = Modifier.padding(16.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                itemsIndexed(matches, key = { _, it -> "m-${it.iata}" }) { index, airport ->
                    AirportRow(
                        airport,
                        highlight(airport.city, query),
                        onSelect,
                        Modifier.entrance(entrance, index),
                        subtitle = highlight("Аэропорт ${airport.iata}", query),
                    )
                }
            }
            if (recent.isNotEmpty()) {
                item(key = "recent") { SectionHeader("Недавние") }
                itemsIndexed(recent, key = { _, it -> "r-${it.iata}" }) { index, airport ->
                    RecentAirportRow(airport, onSelect, Modifier.entrance(entrance, shownMatches + index))
                }
            }
            if (query.isBlank()) {
                item(key = "all") { SectionHeader("Все аэропорты") }
                itemsIndexed(airports, key = { _, it -> "a-${it.iata}" }) { index, airport ->
                    AirportRow(
                        airport,
                        AnnotatedString(airport.city),
                        onSelect,
                        Modifier.entrance(entrance, recent.size + index),
                    )
                }
            }
        }
    }
}

@Composable
private fun AirportRow(
    airport: Airport,
    title: AnnotatedString,
    onSelect: (String) -> Unit,
    modifier: Modifier,
    subtitle: AnnotatedString = AnnotatedString("Аэропорт ${airport.iata}"),
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable { onSelect(airport.iata) }
            .padding(start = 16.dp, end = 24.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier
                .size(40.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                airport.iata,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RecentAirportRow(airport: Airport, onSelect: (String) -> Unit, modifier: Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable { onSelect(airport.iata) }
            .padding(start = 16.dp, end = 24.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier
                .size(40.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.Schedule,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        Text(airport.city, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(airport.iata, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** City starts-with first, then contains; IATA prefix matches too. */
internal fun matchAirports(airports: List<Airport>, query: String): List<Airport> {
    val q = query.trim()
    if (q.isEmpty()) return emptyList()
    return airports
        .filter { it.city.contains(q, ignoreCase = true) || it.iata.startsWith(q, ignoreCase = true) }
        .sortedBy { if (it.city.startsWith(q, ignoreCase = true) || it.iata.equals(q, ignoreCase = true)) 0 else 1 }
}

@Composable
private fun highlight(text: String, query: String): AnnotatedString {
    val color = MaterialTheme.colorScheme.primary
    val start = text.indexOf(query.trim(), ignoreCase = true)
    if (query.isBlank() || start < 0) return AnnotatedString(text)
    val end = start + query.trim().length
    return buildAnnotatedString {
        append(text.substring(0, start))
        withStyle(SpanStyle(color = color, fontWeight = FontWeight.SemiBold)) { append(text.substring(start, end)) }
        append(text.substring(end))
    }
}

@Preview(showBackground = true, heightDp = 640)
@Composable
private fun AirportPickerContentPreview() {
    SkyWayTheme {
        Column(Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow)) {
            AirportPickerContent(
                title = "Откуда летим?",
                query = "пар",
                onQueryChange = {},
                matches = matchAirports(PreviewData.airports, "пар"),
                airports = PreviewData.airports,
                recent = listOf(PreviewData.frankfurt),
                onSelect = {},
            )
        }
    }
}
