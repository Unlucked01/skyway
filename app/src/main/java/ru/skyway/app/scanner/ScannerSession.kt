package ru.skyway.app.scanner

import android.content.Context
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

/** CameraX preview + ML Kit analysis bound to a lifecycle; delivers at most one code per start. */
class ScannerSession(
    private val context: Context,
    private val owner: LifecycleOwner,
    private val view: PreviewView,
    private val onCode: (ByteArray) -> Unit,
    private val onError: (String) -> Unit,
) {
    private val executor = Executors.newSingleThreadExecutor()
    private val scanner = BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build(),
    )
    private val gate = CaptureGate()
    private var closed = false
    private var provider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var preview: Preview? = null
    private var generation = 0L

    fun start() {
        if (closed) return
        generation = gate.begin()
        val sessionGeneration = generation
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                if (closed || generation != sessionGeneration) return@addListener
                try {
                    bind(future.get(), sessionGeneration)
                } catch (e: Exception) {
                    if (!closed) onError("Не удалось открыть камеру. Выберите изображение")
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    private fun bind(cameraProvider: ProcessCameraProvider, sessionGeneration: Long) {
        provider = cameraProvider
        if (!cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
            onError("Камера недоступна. Выберите изображение")
            return
        }
        val newPreview = Preview.Builder().build().also { it.setSurfaceProvider(view.surfaceProvider) }
        val newAnalysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
        newAnalysis.setAnalyzer(executor) { frame -> analyze(frame, sessionGeneration) }
        preview = newPreview
        analysis = newAnalysis
        cameraProvider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, newPreview, newAnalysis)
    }

    @androidx.annotation.OptIn(ExperimentalGetImage::class)
    private fun analyze(frame: ImageProxy, id: Long) {
        val media = frame.image
        if (media == null || closed) {
            frame.close()
            return
        }
        try {
            scanner.process(InputImage.fromMediaImage(media, frame.imageInfo.rotationDegrees))
                .addOnSuccessListener { codes ->
                    val raw = codes.firstOrNull()?.rawValue
                    if (raw != null && gate.accept(id)) onCode(raw.toByteArray(Charsets.UTF_8))
                }
                .addOnFailureListener {
                    if (gate.accept(id)) onError("Ошибка распознавания. Попробуйте ещё")
                }
                .addOnCompleteListener { frame.close() }
        } catch (e: Exception) {
            frame.close()
        }
    }

    fun stop() {
        generation++
        gate.stop()
        analysis?.clearAnalyzer()
        val useCases = listOfNotNull(analysis, preview).toTypedArray()
        if (useCases.isNotEmpty()) provider?.unbind(*useCases)
        analysis = null
        preview = null
    }

    fun close() {
        if (closed) return
        closed = true
        stop()
        scanner.close()
        executor.shutdown()
    }
}
