package ru.skyway.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ru.skyway.app.model.*

@Composable fun SkyWayScaffold(topBar:@Composable ()->Unit,bottomBar:@Composable ()->Unit,snackbar:@Composable ()->Unit={},content:@Composable (PaddingValues)->Unit) {
    Scaffold(topBar=topBar,bottomBar=bottomBar,snackbarHost=snackbar,content=content)
}
@Composable fun StateContent(loading:Boolean,empty:Boolean,error:String?,content:@Composable ()->Unit) {
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        if(loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
        if(empty && !loading) Text(if(error==null) "Предложения не найдены. Попробуйте другую дату или маршрут." else "Сохранённой выдачи пока нет.",style=MaterialTheme.typography.bodyLarge)
        content()
    }
}
@Composable fun FlightCard(flight:Flight,onClick:()->Unit,actions:@Composable ()->Unit={}) {
    Card(onClick=onClick,shape=RoundedCornerShape(24.dp),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainerLowest),modifier=Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                Text(flight.airline,modifier=Modifier.weight(1f),style=MaterialTheme.typography.labelLarge)
                Text(flight.priceLabel(),style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
            }
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(flight.origin.iata,style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold);Text(localTime(flight.departureUtc,flight.origin.timezone),style=MaterialTheme.typography.bodyMedium) }
                Icon(Icons.Default.Flight,null,Modifier.padding(horizontal=12.dp))
                Column(Modifier.weight(1f),horizontalAlignment=Alignment.End) { Text(flight.destination.iata,style=MaterialTheme.typography.headlineMedium,fontWeight=FontWeight.Bold);Text(localTime(flight.arrivalUtc,flight.destination.timezone),style=MaterialTheme.typography.bodyMedium) }
            }
            Text("${flight.flightNumber} · ${flight.durationMinutes/60} ч ${flight.durationMinutes%60} мин · Прямой",style=MaterialTheme.typography.bodySmall)
            actions()
        }
    }
}
@Composable fun TripCard(trip:SavedTrip,onClick:()->Unit,actions:@Composable ()->Unit) = FlightCard(trip.flight,onClick,actions)
object UiDiagnostics {
    @Volatile var snapshot:String="";private set
    fun publish(route:String,theme:String) { val v="$route · $theme";if(snapshot!=v) snapshot=v }
}
