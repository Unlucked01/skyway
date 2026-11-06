package ru.skyway.app.ui.scanner

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CurrencyRuble
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ru.skyway.app.data.settings.ThemeMode
import ru.skyway.app.model.SavedTrip
import ru.skyway.app.model.departureDayLabel
import ru.skyway.app.model.priceLabel
import ru.skyway.app.scanner.ScannerSession
import ru.skyway.app.sharing.SystemIntents
import ru.skyway.app.ui.common.ObserveAsEvents
import ru.skyway.app.ui.components.HorizontalFlightTimeline
import ru.skyway.app.ui.components.TonalIcon
import ru.skyway.app.ui.preview.PreviewData
import ru.skyway.app.ui.theme.EmphasizedEasing
import ru.skyway.app.ui.theme.SkyWayTheme

// Camera viewport colours are fixed (dark glass over the feed) in both themes, as in the mockup.
private val ViewportColor = Color(0xFF1B1F26)
private val FrameColor = Color(0xFFAAC7FF)
private val LockedColor = Color(0xFF7BD88F)

@Composable
fun ScannerRoute(
    onOpenTrip: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    viewModel: ScannerViewModel = viewModel(factory = ScannerViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current

    var hasCameraPermission by remember { mutableStateOf(context.hasCameraPermission()) }
    var permissionRequested by rememberSaveable { mutableStateOf(false) }
    var showRationale by rememberSaveable { mutableStateOf(false) }

    // Activity Result API: runtime permission and the system photo picker.
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPermission = granted
        permissionRequested = true
        viewModel.onEvent(if (granted) ScannerEvent.StartScanning else ScannerEvent.StopScanning)
    }
    val pickImageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        viewModel.onEvent(ScannerEvent.ImagePicked(uri))
    }

    // The user may grant or revoke the permission in system settings while we are paused.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) hasCameraPermission = context.hasCameraPermission()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // With the permission already granted the camera starts by itself.
    LaunchedEffect(hasCameraPermission) {
        val current = viewModel.uiState.value
        if (hasCameraPermission && current.preview == null && !current.isScanning && current.error == null) {
            viewModel.onEvent(ScannerEvent.StartScanning)
        }
    }

    ObserveAsEvents(viewModel.effects) { effect ->
        when (effect) {
            is ScannerEffect.OpenTrip -> onOpenTrip(effect.tripId)
            is ScannerEffect.ShowMessage -> onShowMessage(effect.text)
            ScannerEffect.CodeFound -> haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            ScannerEffect.RequestNotificationPermission -> onRequestNotificationPermission()
        }
    }

    ScannerScreen(
        state = state,
        hasCameraPermission = hasCameraPermission,
        onEvent = viewModel::onEvent,
        onScan = {
            val activity = context.findActivity()
            when {
                hasCameraPermission -> viewModel.onEvent(ScannerEvent.StartScanning)
                activity != null &&
                    ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA) ->
                    showRationale = true
                // Denied with "don't ask again": only system settings can grant it now.
                permissionRequested -> if (!SystemIntents.openAppSettings(context)) {
                    onShowMessage("Откройте настройки приложения вручную")
                }
                else -> permissionLauncher.launch(Manifest.permission.CAMERA)
            }
        },
        onPickImage = {
            viewModel.onEvent(ScannerEvent.ImagePickerOpened)
            pickImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        cameraContent = {
            CameraPreview(
                onCode = { viewModel.onEvent(ScannerEvent.CodeDetected(it)) },
                onError = { viewModel.onEvent(ScannerEvent.CameraFailed(it)) },
            )
        },
    )

    if (showRationale) {
        AlertDialog(
            onDismissRequest = { showRationale = false },
            title = { Text("Доступ к камере") },
            text = { Text("Камера нужна только для сканирования QR SkyWay. Снимки не сохраняются и никуда не отправляются.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRationale = false
                        permissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                ) { Text("Продолжить") }
            },
            dismissButton = { TextButton(onClick = { showRationale = false }) { Text("Не сейчас") } },
        )
    }
}

/**
 * Stateless screen. [onScan]/[onPickImage] are resolved by the route (permission, picker);
 * the camera preview is a slot so previews and tests can replace it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScannerScreen(
    state: ScannerUiState,
    hasCameraPermission: Boolean,
    onEvent: (ScannerEvent) -> Unit,
    onScan: () -> Unit,
    onPickImage: () -> Unit,
    modifier: Modifier = Modifier,
    cameraContent: @Composable () -> Unit,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            Column(Modifier.statusBarsPadding()) {
                Text(
                    "Сканер",
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(
                    "QR-код поездки SkyWay — с экрана друга или из картинки",
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CameraCard(state, hasCameraPermission, onScan, cameraContent)
            if (state.isBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            OutlinedButton(
                onClick = onPickImage,
                enabled = !state.isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Выбрать изображение", fontSize = 15.sp)
            }
        }
    }

    state.preview?.let { trip ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            // Closing the sheet means "not this one": back to scanning.
            onDismissRequest = { onEvent(ScannerEvent.StartScanning) },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            FoundTripContent(
                trip = trip,
                isBusy = state.isBusy,
                onScanAgain = { onEvent(ScannerEvent.StartScanning) },
                onImport = { onEvent(ScannerEvent.ImportClicked) },
            )
        }
    }
}

@Composable
private fun CameraCard(
    state: ScannerUiState,
    hasCameraPermission: Boolean,
    onScan: () -> Unit,
    cameraContent: @Composable () -> Unit,
) {
    val scanning = hasCameraPermission && state.isScanning
    val locked = state.preview != null
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(380.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(ViewportColor),
        contentAlignment = Alignment.Center,
    ) {
        if (scanning) cameraContent()
        when {
            scanning || locked -> ScanFrame(scanning = scanning, locked = locked)
            !hasCameraPermission -> CameraPrompt(
                icon = Icons.Outlined.PhotoCamera,
                text = "Разрешение камеры нужно только для сканирования. Можно выбрать изображение.",
                action = "Разрешить камеру",
                onClick = onScan,
            )
            else -> CameraPrompt(Icons.Outlined.PhotoCamera, "Камера на паузе", "Сканировать", onScan)
        }
        if (scanning) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(16.dp)
                    .height(28.dp)
                    .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.size(8.dp).background(LockedColor, CircleShape))
                Text("Камера активна", color = Color.White, fontSize = 12.sp, lineHeight = 16.sp)
            }
        }
    }
}

@Composable
private fun CameraPrompt(icon: ImageVector, text: String, action: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = FrameColor, modifier = Modifier.size(40.dp))
        Text(text, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium)
        FilledTonalButton(onClick = onClick) { Text(action) }
    }
}

/**
 * Corner brackets with a moving scan line; when a code is found the frame "locks":
 * shrinks, turns green and the line stops (mockup keyframes scan/breathe/lock).
 */
@Composable
private fun ScanFrame(scanning: Boolean, locked: Boolean) {
    val inspection = LocalInspectionMode.current
    val transition = rememberInfiniteTransition(label = "scan")
    val line by transition.animateFloat(
        initialValue = 0.06f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(1_200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "scanLine",
    )
    val breathe by transition.animateFloat(
        initialValue = 1f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(tween(1_200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breathe",
    )
    val lockScale by animateFloatAsState(if (locked) 0.72f else 1f, tween(350, easing = EmphasizedEasing), label = "lock")
    val color by animateColorAsState(if (locked) LockedColor else FrameColor, tween(350), label = "frameColor")
    Canvas(
        Modifier
            .size(220.dp)
            .graphicsLayer {
                val scale = lockScale * if (scanning && !inspection) breathe else 1f
                scaleX = scale
                scaleY = scale
            },
    ) {
        drawCorners(color)
        if (scanning) {
            val y = size.height * (if (inspection) 0.4f else line)
            val inset = 8.dp.toPx()
            clipRect {
                drawLine(color.copy(alpha = 0.25f), Offset(inset, y), Offset(size.width - inset, y), 6.dp.toPx(), StrokeCap.Round)
                drawLine(color, Offset(inset, y), Offset(size.width - inset, y), 2.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}

private fun DrawScope.drawCorners(color: Color) {
    val stroke = 3.dp.toPx()
    val arm = 36.dp.toPx()
    val radius = 16.dp.toPx()
    val half = stroke / 2
    val style = Stroke(width = stroke, cap = StrokeCap.Round)
    // Each corner: a quarter of a rounded rectangle, clipped to an arm-sized square.
    listOf(
        Offset(0f, 0f),
        Offset(size.width - arm, 0f),
        Offset(0f, size.height - arm),
        Offset(size.width - arm, size.height - arm),
    ).forEach { corner ->
        clipRect(corner.x, corner.y, corner.x + arm, corner.y + arm) {
            drawRoundRect(
                color = color,
                topLeft = Offset(half, half),
                size = Size(size.width - stroke, size.height - stroke),
                cornerRadius = CornerRadius(radius),
                style = style,
            )
        }
    }
}

/** Mockup "Сканер: найден QR": horizontal timeline card, two rows, two buttons. */
@Composable
private fun FoundTripContent(trip: SavedTrip, isBusy: Boolean, onScanAgain: () -> Unit, onImport: () -> Unit) {
    val flight = trip.flight
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TonalIcon(Icons.Filled.Check, colors.tertiaryContainer, colors.onTertiaryContainer)
            Column {
                Text("Найдена поездка", style = MaterialTheme.typography.titleLarge)
                Text("QR SkyWay · формат v1", fontSize = 13.sp, lineHeight = 18.sp, color = colors.onSurfaceVariant)
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.primaryContainer, RoundedCornerShape(20.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            HorizontalFlightTimeline(flight, colors.onPrimaryContainer, timeSize = 22.sp, lineDelayMillis = 700)
            Text(
                "${flight.departureDayLabel()} · ${flight.airline} ${flight.flightNumber} · прямой",
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = colors.onPrimaryContainer,
            )
        }
        Column {
            SheetRow(Icons.Outlined.CurrencyRuble, "Цена при сохранении", flight.priceLabel())
            HorizontalDivider(color = colors.surfaceContainerHigh)
            SheetRow(Icons.Outlined.WarningAmber, "Данные из QR не сверяются с источником цен", null)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Equal halves: at 360 dp the mockup's 1 : 1.4 split wraps "Сканировать ещё".
            val padding = PaddingValues(horizontal = 12.dp)
            OutlinedButton(
                onClick = onScanAgain,
                enabled = !isBusy,
                modifier = Modifier.weight(1f).height(48.dp),
                contentPadding = padding,
            ) {
                Text("Сканировать ещё", maxLines = 1)
            }
            Button(
                onClick = onImport,
                enabled = !isBusy,
                modifier = Modifier.weight(1f).height(48.dp),
                contentPadding = padding,
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Добавить")
            }
        }
    }
}

@Composable
private fun SheetRow(icon: ImageVector, label: String, value: String?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        value?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun CameraPreview(onCode: (ByteArray) -> Unit, onError: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember(context) {
        PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE }
    }
    val currentOnCode by rememberUpdatedState(onCode)
    val currentOnError by rememberUpdatedState(onError)

    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
    // Camera is bound to STARTED and fully released when the preview leaves composition.
    DisposableEffect(lifecycleOwner, previewView) {
        val session = ScannerSession(
            context = context,
            owner = lifecycleOwner,
            view = previewView,
            onCode = { currentOnCode(it) },
            onError = { currentOnError(it) },
        )
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> session.start()
                Lifecycle.Event.ON_STOP -> session.stop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            session.close()
        }
    }
}

private fun Context.hasCameraPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun CameraPlaceholder() {
    Box(Modifier.fillMaxSize().background(Color(0xFF2A3038)))
}

@Preview(name = "Сканер — без разрешения", showBackground = true, heightDp = 760)
@Composable
private fun ScannerNoPermissionPreview() {
    SkyWayTheme {
        ScannerScreen(
            state = ScannerUiState(),
            hasCameraPermission = false,
            onEvent = {},
            onScan = {},
            onPickImage = {},
            cameraContent = { CameraPlaceholder() },
        )
    }
}

@Preview(name = "Сканер — идёт сканирование, тёмная", showBackground = true, heightDp = 760)
@Composable
private fun ScannerScanningPreview() {
    SkyWayTheme(themeMode = ThemeMode.DARK) {
        ScannerScreen(
            state = ScannerUiState(isScanning = true),
            hasCameraPermission = true,
            onEvent = {},
            onScan = {},
            onPickImage = {},
            cameraContent = { CameraPlaceholder() },
        )
    }
}

@Preview(name = "Сканер — найдена поездка (лист)", showBackground = true)
@Composable
private fun FoundTripPreview() {
    SkyWayTheme {
        Box(Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow)) {
            FoundTripContent(PreviewData.trip, isBusy = false, onScanAgain = {}, onImport = {})
        }
    }
}
