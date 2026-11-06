package ru.skyway.app.ui.scanner

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import ru.skyway.app.SkyWayApplication
import ru.skyway.app.model.*
import ru.skyway.app.scanner.*
import ru.skyway.app.ui.components.TripCard

data class ScannerUiState(val payload:String?=null,val running:Boolean=false,val busy:Boolean=false,val error:String?=null)
class ScannerViewModel(private val saved:SavedStateHandle):ViewModel() {
    private val _state=MutableStateFlow(ScannerUiState(payload=saved["payload"]))
    val state=_state.asStateFlow()
    fun start() { saved["payload"]=null;_state.value=ScannerUiState(running=true) }
    fun pause() { _state.update { it.copy(running=false) } }
    fun busy(v:Boolean) { _state.update { it.copy(busy=v,running=false) } }
    fun error(message:String) { _state.value=ScannerUiState(error=message) }
    fun accept(bytes:ByteArray) {
        runCatching { TripCodec.decode(bytes) }.onSuccess {
            val value=String(TripCodec.encode(it),Charsets.UTF_8);saved["payload"]=value;_state.value=ScannerUiState(payload=value)
        }.onFailure { error(it.message?:"Неподходящий QR SkyWay") }
    }
}
private fun Context.activity():Activity?=when(this){is Activity->this;is ContextWrapper->baseContext.activity();else->null}

@Composable fun ScannerRoute(app:SkyWayApplication,onOpenTrip:(String)->Unit,onMessage:(String)->Unit) {
    val vm:ScannerViewModel=viewModel { ScannerViewModel(createSavedStateHandle()) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context=LocalContext.current;val owner=LocalLifecycleOwner.current;val scope=rememberCoroutineScope()
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED) }
    var requested by rememberSaveable { mutableStateOf(false) }
    var resumeAfterPicker by rememberSaveable { mutableStateOf(false) }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { result->granted=result;requested=true;if(result) vm.start() else vm.pause() }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri->
        if(uri==null && resumeAfterPicker) vm.start()
        resumeAfterPicker=false
        if(uri!=null) scope.launch {
            vm.busy(true)
            try { vm.accept(readQrImage(context,uri)) }
            catch(e:CancellationException){throw e}
            catch(e:Exception){vm.error(e.message?:"Ошибка чтения изображения")}
            finally {vm.busy(false)}
        }
    }
    DisposableEffect(owner) {
        val observer=LifecycleEventObserver { _,event->if(event==Lifecycle.Event.ON_RESUME) granted=ContextCompat.checkSelfPermission(context,Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED }
        owner.lifecycle.addObserver(observer);onDispose {owner.lifecycle.removeObserver(observer)}
    }
    val trip=remember(state.payload) { state.payload?.let { runCatching { TripCodec.decode(it.toByteArray()) }.getOrNull() } }
    ScannerScreen(
        state=state, trip=trip, cameraGranted=granted,
        onImport={if(trip!=null) scope.launch(Dispatchers.Main.immediate) {
                vm.busy(true)
                try {
                    when(val result=app.trips.importTrip(trip)) {
                        is ImportResult.Saved->{vm.pause();onOpenTrip(result.id)}
                        is ImportResult.Duplicate->{onMessage("Поездка уже добавлена");onOpenTrip(result.id)}
                        is ImportResult.Conflict->{onMessage("Конфликт с сохранённой поездкой — открыта существующая");onOpenTrip(result.id)}
                        is ImportResult.Rejected->vm.error(result.reason)
                    }
                } catch(e:Exception) { if(e is CancellationException) throw e;vm.error("Не удалось сохранить поездку") }
                finally {vm.busy(false)}
        }},
        onScan={
            if(granted) vm.start()
            else if(requested && context.activity()?.let { !ActivityCompat.shouldShowRequestPermissionRationale(it,Manifest.permission.CAMERA) }==true) {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:${context.packageName}")))
            } else permission.launch(Manifest.permission.CAMERA)
        },
        onPickImage={resumeAfterPicker=state.running;vm.pause();picker.launch("image/*")},
        cameraContent={CameraSurface(onCode=vm::accept,onError=vm::error)},
    )
}

@Composable fun ScannerScreen(
    state:ScannerUiState,
    trip:SavedTrip?,
    cameraGranted:Boolean,
    onImport:()->Unit,
    onScan:()->Unit,
    onPickImage:()->Unit,
    cameraContent:@Composable ()->Unit,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        Text("Добавить поездку",style=MaterialTheme.typography.headlineMedium)
        Text("Наведите камеру на QR SkyWay или выберите его изображение. Код авиакомпании не поддерживается.")
        if(trip!=null) {
            TripCard(trip,{}) { Text("План поездки. Билет не приобретён") }
            Button(onClick=onImport,enabled=!state.busy,modifier=Modifier.fillMaxWidth()) { Text("Добавить в мои поездки") }
        } else if(cameraGranted && state.running) cameraContent()
        if(state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
        if(!cameraGranted) Text("Разрешение камеры нужно только для сканирования. Можно выбрать изображение.",style=MaterialTheme.typography.bodyMedium)
        Button(onClick=onScan,enabled=!state.busy,modifier=Modifier.fillMaxWidth()) { Text(if(cameraGranted) "Сканировать ещё" else "Разрешить камеру") }
        OutlinedButton(onClick=onPickImage,enabled=!state.busy,modifier=Modifier.fillMaxWidth()) {Text("Выбрать изображение")}
    }
}
@Composable private fun CameraSurface(onCode:(ByteArray)->Unit,onError:(String)->Unit) {
    val context=LocalContext.current;val owner=LocalLifecycleOwner.current
    val preview=remember(context){PreviewView(context).apply { implementationMode=PreviewView.ImplementationMode.COMPATIBLE }}
    val currentCode by rememberUpdatedState(onCode);val currentError by rememberUpdatedState(onError)
    AndroidView(factory={preview},modifier=Modifier.fillMaxWidth().height(320.dp))
    DisposableEffect(owner,preview) {
        val session=ScannerSession(context,owner,preview,{currentCode(it)},{currentError(it)})
        val observer=LifecycleEventObserver { _,event->when(event){Lifecycle.Event.ON_START->session.start();Lifecycle.Event.ON_STOP->session.stop();else->Unit} }
        owner.lifecycle.addObserver(observer)
        onDispose {owner.lifecycle.removeObserver(observer);session.close()}
    }
}
