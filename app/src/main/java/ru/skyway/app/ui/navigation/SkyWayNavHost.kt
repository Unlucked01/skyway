package ru.skyway.app.ui.navigation

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.*
import kotlinx.coroutines.*
import ru.skyway.app.SkyWayApplication
import ru.skyway.app.BuildConfig
import ru.skyway.app.model.*
import ru.skyway.app.data.settings.ThemeMode
import ru.skyway.app.ui.components.*
import ru.skyway.app.ui.search.*
import ru.skyway.app.ui.scanner.ScannerRoute
import ru.skyway.app.sharing.*
import java.time.Instant
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun SkyWayNavHost(app:SkyWayApplication,theme:ThemeMode) {
    val nav=rememberNavController();val back by nav.currentBackStackEntryAsState();val route=back?.destination?.route?:"search"
    val vm:SearchViewModel=viewModel {SearchViewModel(app.flights,app.airports,createSavedStateHandle())}
    val search by vm.state.collectAsStateWithLifecycle()
    val favorites by remember {app.flights.observeFavorites()}.collectAsStateWithLifecycle(emptyList())
    val trips by remember {app.trips.observeTrips()}.collectAsStateWithLifecycle(emptyList())
    val message by vm.message.collectAsStateWithLifecycle()
    val host=remember {SnackbarHostState()};val scope=rememberCoroutineScope()
    LaunchedEffect(message?.id) {message?.let {host.showSnackbar(it.text);vm.acknowledge(it.id)}}
    SideEffect {UiDiagnostics.publish(route,theme.name)}
    val roots=listOf("search","favorites","trips","scanner")
    val titles=listOf("Поиск","Избранное","Мои поездки","Сканер")
    val largeText=LocalDensity.current.fontScale>=1.5f
    val icons=listOf(Icons.Default.Search,Icons.Default.FavoriteBorder,Icons.Default.Luggage,Icons.Default.QrCodeScanner)
    val openTrip:(String)->Unit={id->scope.launch(Dispatchers.Main.immediate) {nav.navigate("trip/$id"){launchSingleTop=true}};Unit}
    val favorite:(String,Boolean)->Unit={id,enabled->scope.launch {try {app.flights.setFavorite(id,enabled)} catch(e:Exception){if(e is CancellationException) throw e;vm.notify("Не удалось обновить избранное")}}}
    SkyWayScaffold(topBar={TopAppBar(title={Text(if(route in roots) "SkyWay" else when(route){"results"->"Рейсы";"settings"->"Настройки";"flight/{id}"->"Детали рейса";else->"План поездки"},fontWeight=FontWeight.Bold)},
        navigationIcon={if(route !in roots) IconButton(onClick={nav.popBackStack()}) {Icon(Icons.AutoMirrored.Filled.ArrowBack,"Назад")}},
        actions={if(route=="search") IconButton(onClick={nav.navigate("settings")}) {Icon(Icons.Default.Settings,"Настройки")}})},
        bottomBar={NavigationBar {roots.forEachIndexed { i,r->NavigationBarItem(selected=route==r,onClick={nav.navigate(r){popUpTo(nav.graph.findStartDestination().id){saveState=true};launchSingleTop=true;restoreState=true}},icon={Icon(icons[i],if(largeText) titles[i] else null)},label=if(largeText) null else {{Text(titles[i])}})}}},
        snackbar={SnackbarHost(host)}) {padding->
        NavHost(nav,startDestination="search",modifier=Modifier.padding(padding)) {
            composable("search") {SearchScreen(search,app.airports,vm::setOrigin,vm::setDestination,vm::setDate,vm::swap) {if(vm.validate()){vm.search();nav.navigate("results"){launchSingleTop=true}}}}
            composable("results") {ResultsScreen(search,favorites.map{it.flightId}.toSet(),vm::sort,{vm.search(true)},{nav.navigate("flight/$it")},favorite)}
            composable("favorites") {
                LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                    item {Text("Избранные рейсы",style=MaterialTheme.typography.headlineMedium);if(favorites.isEmpty()) Text("Нажмите сердечко у рейса, чтобы сохранить его здесь.")}
                    items(favorites,key={it.flightId}) {f->FlightCard(f,{nav.navigate("flight/${f.flightId}")}) {TextButton(onClick={favorite(f.flightId,false)}){Text("Убрать из избранного")}}}
                }
            }
            composable("flight/{id}") {entry->
                val id=entry.arguments?.getString("id")?:""
                val flight by remember(id){app.flights.observeFlight(id)}.collectAsStateWithLifecycle(null)
                var pending by remember {mutableStateOf<Flight?>(null)};var busy by remember {mutableStateOf(false)}
                flight?.let {f-> FlightDetailsScreen(f,favorites.any{it.flightId==id},{favorite(id,it)},{pending=f}) } ?: MissingScreen()
                pending?.let {expected->AlertDialog(onDismissRequest={if(!busy) pending=null},title={Text("Сохранить рейс?")},text={Text("${expected.origin.iata} → ${expected.destination.iata} · ${expected.priceLabel()}\nПлан поездки. Билет не приобретён")},confirmButton={TextButton(enabled=!busy,onClick={scope.launch {
                    busy=true
                    try {when(val result=app.trips.save(expected)) {
                        is SaveResult.Saved->{pending=null;openTrip(result.id)}
                        is SaveResult.Existing->{pending=null;openTrip(result.id)}
                        is SaveResult.Changed->{pending=result.flight;vm.notify("Условия изменились. Подтвердите новую цену")}
                        is SaveResult.Rejected->{pending=null;vm.notify(result.reason)}
                    }} catch(e:Exception){if(e is CancellationException) throw e;vm.notify("Не удалось сохранить поездку")}
                    finally {busy=false}
                }}){Text("Сохранить")}},dismissButton={TextButton(onClick={pending=null},enabled=!busy){Text("Отмена")}})}
            }
            composable("trips") {
                val now=Instant.now().toString();val future=trips.filter {it.flight.departureUtc>=now};val past=trips.filter{it.flight.departureUtc<now}.reversed()
                LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
                    item {Text("Мои поездки",style=MaterialTheme.typography.headlineMedium);if(trips.isEmpty()) Text("Сохраните рейс из поиска или добавьте план по QR.")}
                    if(future.isNotEmpty()) item {Text("Предстоящие",style=MaterialTheme.typography.titleMedium)}
                    items(future,key={it.tripId}) {t->TripCard(t,{openTrip(t.tripId)}){Text("Билет не приобретён",style=MaterialTheme.typography.bodySmall)}}
                    if(past.isNotEmpty()) item {Text("Прошедшие",style=MaterialTheme.typography.titleMedium)}
                    items(past,key={it.tripId}) {t->TripCard(t,{openTrip(t.tripId)}){}}
                }
            }
            composable("trip/{id}") {entry->
                val id=entry.arguments?.getString("id")?:""
                val trip by remember(id){app.trips.observeTrip(id)}.collectAsStateWithLifecycle(null)
                var deleting by rememberSaveable {mutableStateOf(false)}
                trip?.let {t->TripDetailsScreen(t,{deleting=true},vm::notify)} ?: MissingScreen()
                if(deleting) AlertDialog(onDismissRequest={deleting=false},title={Text("Удалить план поездки?")},text={Text("Удалится только запись на этом устройстве.")},confirmButton={TextButton(onClick={scope.launch(Dispatchers.Main.immediate) {try {app.trips.deleteTrip(id);deleting=false;nav.popBackStack()}catch(e:Exception){if(e is CancellationException) throw e;vm.notify("Не удалось удалить поездку")}}}){Text("Удалить")}},dismissButton={TextButton(onClick={deleting=false}){Text("Отмена")}})
            }
            composable("scanner") {ScannerRoute(app,openTrip,vm::notify)}
            composable("settings") {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    Text("Оформление",style=MaterialTheme.typography.headlineSmall)
                    ThemeMode.entries.forEach {mode->Row {RadioButton(selected=theme==mode,onClick={scope.launch{app.themes.setTheme(mode)}});TextButton(onClick={scope.launch{app.themes.setTheme(mode)}}){Text(when(mode){ThemeMode.SYSTEM->"Как в системе";ThemeMode.LIGHT->"Светлая";ThemeMode.DARK->"Тёмная"})}}}
                    HorizontalDivider();Text("Рейсы и цены: Google Flights через SerpApi. Цены могут измениться. Сохранение создаёт план поездки без бронирования.")
                    if(BuildConfig.DEBUG) {var diagnostics by remember {mutableStateOf("")};OutlinedButton(onClick={diagnostics=UiDiagnostics.snapshot}){Text("Диагностика Compose")};Text(diagnostics)}
                }
            }
        }
    }
}
@Composable private fun MissingScreen() {Box(Modifier.padding(24.dp)){Text("Запись загружается или отсутствует. Можно вернуться назад.")}}
@Composable fun FlightDetailsScreen(flight:Flight,favorite:Boolean,onFavorite:(Boolean)->Unit,onSave:()->Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        FlightCard(flight,{}) {}
        Text("${flight.origin.city} → ${flight.destination.city}",style=MaterialTheme.typography.titleLarge)
        Text("Вылет: ${localTime(flight.departureUtc,flight.origin.timezone)} (${flight.origin.timezone})")
        Text("Прилёт: ${localTime(flight.arrivalUtc,flight.destination.timezone)} (${flight.destination.timezone})")
        Text("Багаж: ${flight.baggage?:"Нет данных"}")
        Text("Получено ${localTime(flight.fetchedAt,ZoneId.systemDefault().id)}\n${flight.source}",style=MaterialTheme.typography.bodySmall)
        flight.providerObservedAt?.let {Text("Цена по данным на $it")}
        Button(onClick=onSave,modifier=Modifier.fillMaxWidth()){Text("Сохранить рейс")}
        OutlinedButton(onClick={onFavorite(!favorite)},modifier=Modifier.fillMaxWidth()){Text(if(favorite) "Убрать из избранного" else "В избранное")}
    }
}
@Composable private fun TripDetailsScreen(trip:SavedTrip,onDelete:()->Unit,onMessage:(String)->Unit) {
    val context=LocalContext.current;val scope=rememberCoroutineScope();var busy by remember {mutableStateOf(false)}
    val qr by produceState<android.graphics.Bitmap?>(null,trip.tripId) {value=withContext(Dispatchers.Default){qrBitmap(trip)}}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        TripCard(trip,{}) {Text("План поездки. Билет не приобретён")}
        Text("Получено ${localTime(trip.flight.fetchedAt,ZoneId.systemDefault().id)}",style=MaterialTheme.typography.bodySmall)
        if(trip.importSource=="QR") Text("Добавлено из QR. Данные не проверялись у источника.",style=MaterialTheme.typography.bodySmall)
        qr?.let {Image(it.asImageBitmap(),"QR плана поездки SkyWay",Modifier.fillMaxWidth().heightIn(max=360.dp))} ?: CircularProgressIndicator()
        Button(onClick={scope.launch(Dispatchers.Main.immediate) {busy=true;try {val uri=withContext(Dispatchers.IO){exportTrip(context,trip)};shareTrip(context,uri)}catch(e:Exception){if(e is CancellationException) throw e;onMessage("Не удалось подготовить или передать изображение")};busy=false}},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text(if(busy) "Подготовка…" else "Поделиться")}
        OutlinedButton(onClick=onDelete,modifier=Modifier.fillMaxWidth()){Text("Удалить план поездки")}
    }
}
