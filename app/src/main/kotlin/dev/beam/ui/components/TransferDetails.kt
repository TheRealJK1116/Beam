package dev.beam.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import dev.beam.R
import dev.beam.core.session.HandshakeState
import dev.beam.ui.formatBytes

/**
 * Speed and time left for a transfer in progress, behind a drop-down so the main screen stays
 * as it was.
 */
@Composable
fun TransferDetails(
    state: HandshakeState.Transferring,
    modifier: Modifier = Modifier,
    /** From Settings: open the details straight away. The user can still close them. */
    expandedByDefault: Boolean = false,
) {
    var expanded by rememberSaveable { mutableStateOf(expandedByDefault) }
    val meter = remember { SpeedMeter() }
    var bytesPerSecond by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(state.transferredBytes) {
        bytesPerSecond = meter.sample(state.transferredBytes, System.currentTimeMillis())
    }

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        TextButton(onClick = { expanded = !expanded }) {
            Text(stringResource(if (expanded) R.string.details_hide else R.string.details_show))
        }

        AnimatedVisibility(visible = expanded) {
            val speed = bytesPerSecond
            val remaining = state.totalBytes - state.transferredBytes
            val secondsLeft = if (speed == null || speed <= 0 || remaining <= 0) null else remaining / speed

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (speed == null) {
                        stringResource(R.string.details_speed_unknown)
                    } else {
                        stringResource(R.string.details_speed, speed.formatBytes())
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Text(
                    when {
                        secondsLeft == null -> stringResource(R.string.details_left_unknown)
                        secondsLeft < 60 -> stringResource(R.string.details_left, stringResource(R.string.details_seconds, secondsLeft))
                        else -> stringResource(
                            R.string.details_left,
                            stringResource(R.string.details_minutes, secondsLeft / 60, secondsLeft % 60),
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
