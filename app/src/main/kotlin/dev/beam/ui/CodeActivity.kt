package dev.beam.ui

import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import dev.beam.BeamApplication
import dev.beam.BeamContainer
import dev.beam.BeamTransferService
import dev.beam.R
import dev.beam.core.session.SessionTokenText
import dev.beam.ui.theme.BeamTheme

/**
 * Shows this phone's receive code as a QR code, for a phone that cannot tap (no NFC, or NFC
 * off). It mints a token through the same guards a tap uses, and starts the same receive
 * service, so what the other phone scans is exactly what an NFC tap would have given it.
 */
class CodeActivity : ComponentActivity() {

    private val container get() = (application as BeamApplication).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            BeamTheme {
                CodeScreen(container = container, onClose = { finish() })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CodeScreen(container: BeamContainer, onClose: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var generation by remember { mutableIntStateOf(0) }
    var code by remember { mutableStateOf<String?>(null) }
    val settings by container.settingsSnapshot.collectAsState()
    var mintedAt by remember { mutableLongStateOf(0L) }
    // Ticks once a second so the countdown on screen stays current.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    var unavailable by remember { mutableStateOf(false) }

    // A new code is minted each time: the receive window is short, so an old code goes stale.
    LaunchedEffect(generation) {
        val token = container.mintSessionForCode()
        if (token == null) {
            code = null
            unavailable = true
        } else {
            unavailable = false
            // Not announced: the incoming screen opens when a phone actually asks to send.
            BeamTransferService.startReceiving(context, token, announce = false)
            mintedAt = System.currentTimeMillis()
            code = SessionTokenText.encode(token)
        }
    }

    // Refresh before the code goes stale. Only while the screen is visible: starting the receive
    // service from the background is refused, and nobody is there to scan it anyway. The timer
    // is measured from when the code was minted, so returning after a while refreshes at once.
    // A refresh restarts the receive, so it waits for any transfer in progress to finish.
    LaunchedEffect(code) {
        if (code == null) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val wait = mintedAt + CODE_REFRESH_MS - System.currentTimeMillis()
            if (wait > 0) delay(wait)
            while (container.coordinator.hasActiveTransfer) delay(ACTIVE_CHECK_MS)
            generation++
        }
    }

    val bitmap = remember(code) { code?.let { qrBitmap(it, QR_PX) } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.code_title)) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.ArrowBack, stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { insets ->
        Column(
            modifier = Modifier.padding(insets).fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (unavailable || bitmap == null) {
                Text(
                    stringResource(R.string.code_unavailable),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
            } else {
                Box(
                    Modifier.background(androidx.compose.ui.graphics.Color.White).padding(16.dp),
                ) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.code_qr_description),
                        modifier = Modifier.size(260.dp),
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(R.string.code_sub),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                if (settings.codeCountdown) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(
                            R.string.code_refresh_in,
                            codeSecondsLeft(mintedAt, now),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }

        }
    }
}

private const val QR_PX = 720

/** A code is good for the 30-second receive window, so refresh a little before that. */
private const val CODE_REFRESH_MS = 25_000L
private const val ACTIVE_CHECK_MS = 1_000L

/** Whole seconds until the code refreshes, never negative. */
internal fun codeSecondsLeft(mintedAt: Long, now: Long): Long =
    ((mintedAt + CODE_REFRESH_MS - now) / 1_000).coerceAtLeast(0L)

/** Renders the text as a black-on-white QR code. Pure computation: no Android state involved. */
private fun qrBitmap(text: String, sizePx: Int): Bitmap {
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, sizePx, sizePx)
    val pixels = IntArray(sizePx * sizePx) { i ->
        if (matrix.get(i % sizePx, i / sizePx)) AndroidColor.BLACK else AndroidColor.WHITE
    }
    return Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.ARGB_8888)
}
