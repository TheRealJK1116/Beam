package dev.beam.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import dev.beam.R
import dev.beam.core.session.SessionTokenText
import dev.beam.ui.theme.BeamTheme
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Scans the code on the other phone's screen (see [CodeActivity]). Returns the raw text in
 * [EXTRA_CODE]; the caller decides what to do with it, so this screen never starts a beam.
 *
 * Camera access is requested only when this screen is opened, and tapping is still available
 * if it is refused.
 */
class ScanActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            BeamTheme {
                ScanScreen(
                    onCode = { text ->
                        setResult(RESULT_OK, Intent().putExtra(EXTRA_CODE, text))
                        finish()
                    },
                    onClose = { finish() },
                )
            }
        }
    }

    companion object {
        const val EXTRA_CODE = "dev.beam.extra.CODE"
    }
}

@Composable
private fun ScanScreen(onCode: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(hasCamera(context)) }
    var cameraFailed by remember { mutableStateOf(false) }

    val askForCamera = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted = it }

    LaunchedEffect(Unit) {
        if (!granted) askForCamera.launch(Manifest.permission.CAMERA)
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (granted) {
            CameraPreview(onCode = onCode, onFailed = { cameraFailed = true })
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(
                    when {
                        !granted -> R.string.scan_no_camera
                        cameraFailed -> R.string.scan_camera_failed
                        else -> R.string.scan_hint
                    }
                ),
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            if (!granted) {
                Button(onClick = { askForCamera.launch(Manifest.permission.CAMERA) }) {
                    Text(stringResource(R.string.action_grant))
                }
                Spacer(Modifier.height(8.dp))
            }
            TextButton(onClick = onClose) {
                Text(stringResource(R.string.action_close), color = Color.White)
            }
        }
    }
}

/**
 * Camera feed with QR decoding. Only the first Beam code seen is delivered: the analyser keeps
 * running until the screen closes, and would otherwise report the same code many times.
 */
@Composable
private fun CameraPreview(onCode: (String) -> Unit, onFailed: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val delivered = remember { AtomicBoolean(false) }
    val currentOnCode by rememberUpdatedState(onCode)
    val currentOnFailed by rememberUpdatedState(onFailed)

    DisposableEffect(Unit) {
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build()
                    .also { it.surfaceProvider = previewView.surfaceProvider }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also {
                        it.setAnalyzer(analysisExecutor) { image ->
                            val text = decodeQr(image)
                            if (text != null && text.startsWith(SessionTokenText.PREFIX) &&
                                delivered.compareAndSet(false, true)
                            ) {
                                mainExecutor.execute { currentOnCode(text) }
                            }
                        }
                    }
                provider.unbindAll()
                // Bound to the lifecycle, so the camera is released when this screen closes.
                provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            } catch (e: Exception) {
                android.util.Log.w("BeamScan", "Camera could not start", e)
                currentOnFailed()
            }
        }, mainExecutor)

        onDispose { analysisExecutor.shutdown() }
    }

    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
}

/**
 * Reads a QR code from one camera frame, or returns null. Always closes the frame, since the
 * camera stops delivering frames to an analyser that holds on to them.
 */
private fun decodeQr(image: ImageProxy): String? {
    try {
        // The Y (luminance) plane is all a QR code needs. Copy it into a buffer the size of the
        // full plane, since the final row may be shorter in the camera's own buffer.
        val plane = image.planes[0]
        val buffer = plane.buffer
        val data = ByteArray(plane.rowStride * image.height)
        buffer.get(data, 0, minOf(buffer.remaining(), data.size))

        val source = PlanarYUVLuminanceSource(
            data, plane.rowStride, image.height, 0, 0, image.width, image.height, false,
        )
        val reader = MultiFormatReader().apply {
            setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE)))
        }
        return reader.decode(BinaryBitmap(HybridBinarizer(source))).text
    } catch (e: NotFoundException) {
        return null
    } finally {
        image.close()
    }
}

internal fun hasCamera(context: android.content.Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
