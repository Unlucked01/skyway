package ru.skyway.app.ui.search

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.tooling.preview.Preview
import ru.skyway.app.model.*
import ru.skyway.app.ui.components.*
import java.time.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun SearchScreen(state:SearchUiState,airports:List<Airport>,onOriginChange:(String)->Unit,onDestinationChange:(String)->Unit,onDateChange:(String)->Unit,onSwap:()->Unit,onSearch:()->Unit) {
    var selecting by rememberSaveable { mutableStateOf<String?>(null) }
    var calendar by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=24.dp,vertical=20.dp),verticalArrangement=Arrangement.spacedBy(24.dp)) {
        Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("ПОЛЁТ НАЧИНАЕТСЯ ЗДЕСЬ",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)
            Text("Куда\nотправимся?",style=MaterialTheme.typography.displayMedium,fontWeight=FontWeight.SemiBold)
            Text("Выберите маршрут. Остальное — ближе, чем кажется.",style=MaterialTheme.typography.bodyLarge,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Card(shape=RoundedCornerShape(24.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainerLowest)) {
                Column {
                    AirportField("Откуда",airports.find {it.iata==state.origin},state.origin){selecting="origin"}
                    Row(Modifier.padding(start=24.dp,end=12.dp),verticalAlignment=Alignment.CenterVertically) {
                        HorizontalDivider(Modifier.weight(1f),color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.45f))
                        IconButton(onClick=onSwap) { Icon(Icons.Default.SwapVert,"Поменять аэропорты",tint=MaterialTheme.colorScheme.primary) }
                    }
                    AirportField("Куда",airports.find {it.iata==state.destination},state.destination){selecting="destination"}
                }
            }
            Card(onClick={calendar=true},shape=RoundedCornerShape(20.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainerLowest)) {
                Row(Modifier.fillMaxWidth().padding(24.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                    Icon(Icons.Default.CalendarToday,null,tint=MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                        Text("Дата вылета",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(runCatching {LocalDate.parse(state.date).format(java.time.format.DateTimeFormatter.ofPattern("d MMMM, EEE",java.util.Locale.forLanguageTag("ru")))}.getOrDefault(state.date),style=MaterialTheme.typography.titleMedium)
                    }
                    Icon(Icons.Default.ExpandMore,null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically) {
            Icon(Icons.Default.PersonOutline,null,Modifier.size(18.dp),tint=MaterialTheme.colorScheme.onSurfaceVariant)
            Text("1 взрослый  ·  Эконом  ·  В одну сторону",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        state.error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
        Button(onClick=onSearch,shape=RoundedCornerShape(18.dp),modifier=Modifier.fillMaxWidth().heightIn(min=58.dp)) { Text("Найти рейсы",style=MaterialTheme.typography.titleMedium);Spacer(Modifier.width(12.dp));Icon(Icons.AutoMirrored.Filled.ArrowForward,null) }
    }
    selecting?.let { target ->
        var filter by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest={selecting=null},title={Text("Выберите аэропорт")},text={Column {
            OutlinedTextField(filter,{filter=it},label={Text("Город или IATA")},singleLine=true)
            LazyColumn(Modifier.heightIn(max=360.dp)) { items(airports.filter { it.city.contains(filter,true)||it.iata.contains(filter,true) }) { a->
                TextButton(onClick={if(target=="origin") onOriginChange(a.iata) else onDestinationChange(a.iata);selecting=null},modifier=Modifier.fillMaxWidth()) { Text("${a.city} · ${a.iata}") }
            } }
        }},confirmButton={TextButton(onClick={selecting=null}) { Text("Закрыть") }})
    }
    if(calendar) {
        val dateState=rememberDatePickerState(initialSelectedDateMillis=runCatching { LocalDate.parse(state.date).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull())
        DatePickerDialog(onDismissRequest={calendar=false},confirmButton={TextButton(onClick={dateState.selectedDateMillis?.let { onDateChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()) };calendar=false}){Text("Выбрать")}},dismissButton={TextButton(onClick={calendar=false}){Text("Отмена")}}) { DatePicker(dateState) }
    }
}
@Composable private fun AirportField(label:String,airport:Airport?,code:String,onClick:()->Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick=onClick).padding(horizontal=24.dp,vertical=20.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text(label,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Text(airport?.city?:code,style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Medium)
        }
        Text(code,style=MaterialTheme.typography.titleMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
@Preview(showBackground=true) @Composable private fun SearchPreview() {
    MaterialTheme {SearchScreen(SearchUiState(),listOf(Airport("CDG","Париж","Europe/Paris"),Airport("FRA","Франкфурт","Europe/Berlin")),{},{},{},{},{})}
}
@Preview(showBackground=true) @Composable private fun EmptyResultsPreview() {MaterialTheme {ResultsScreen(SearchUiState(),emptySet(),{},{},{},{_,_->})}}
@Preview(showBackground=true) @Composable private fun ErrorResultsPreview() {MaterialTheme(colorScheme=darkColorScheme()) {ResultsScreen(SearchUiState(error="Источник недоступен"),emptySet(),{},{},{},{_,_->})}}
@Composable fun ResultsScreen(state:SearchUiState,favorites:Set<String>,onSort:(String)->Unit,onRefresh:()->Unit,onOpen:(String)->Unit,onFavorite:(String,Boolean)->Unit) {
    val flights=when(state.sort){"DURATION"->state.snapshot.flights.sortedBy { it.durationMinutes };"DEPARTURE"->state.snapshot.flights.sortedBy { it.departureUtc };else->state.snapshot.flights.sortedBy { it.priceMinor }}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item { Text("${state.origin} → ${state.destination}",style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold);Text(state.date) }
        item { Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { listOf("PRICE" to "Цена","DURATION" to "В пути","DEPARTURE" to "Вылет").forEach { (v,t)->FilterChip(state.sort==v,{onSort(v)},label={Text(t)}) } } }
        item { OutlinedButton(onClick=onRefresh,enabled=!state.loading) { Icon(Icons.Default.Refresh,null);Text("Обновить") };state.snapshot.fetchedAt?.let { Text("Получено ${localTime(it,ZoneId.systemDefault().id)}",style=MaterialTheme.typography.bodySmall) } }
        item { StateContent(state.loading,flights.isEmpty(),state.error) {} }
        items(flights,key={it.flightId}) { f -> FlightCard(f,{onOpen(f.flightId)}) { TextButton(onClick={onFavorite(f.flightId,f.flightId !in favorites)}) { Icon(if(f.flightId in favorites) Icons.Default.Favorite else Icons.Default.FavoriteBorder,null);Spacer(Modifier.width(8.dp));Text(if(f.flightId in favorites) "В избранном" else "В избранное") } } }
    }
}
