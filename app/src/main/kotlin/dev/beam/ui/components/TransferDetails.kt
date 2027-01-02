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
            val secondsLeft = estimateSecondsLeft(remaining, speed)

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
                    if (secondsLeft == null) {
                        stringResource(R.string.details_left_unknown)
                    } else {
                        when (val t = timeLeftParts(secondsLeft)) {
                            is TimeLeft.Seconds -> stringResource(
                                R.string.details_left,
                                stringResource(R.string.details_seconds, t.seconds),
                            )
                            is TimeLeft.MinutesSeconds -> stringResource(
                                R.string.details_left,
                                stringResource(R.string.details_minutes, t.minutes, t.seconds),
                            )
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Seconds until the transfer finishes at this speed, or null when there is no honest answer yet. */
internal fun estimateSecondsLeft(remainingBytes: Long, bytesPerSecond: Long?): Long? =
    if (bytesPerSecond == null || bytesPerSecond <= 0 || remainingBytes <= 0) null
    else remainingBytes / bytesPerSecond

/** How a time left is shown: plain seconds under a minute, minutes and seconds from then on. */
internal sealed interface TimeLeft {
    data class Seconds(val seconds: Long) : TimeLeft
    data class MinutesSeconds(val minutes: Long, val seconds: Long) : TimeLeft
}

internal fun timeLeftParts(seconds: Long): TimeLeft =
    if (seconds < 60) TimeLeft.Seconds(seconds)
    else TimeLeft.MinutesSeconds(seconds / 60, seconds % 60)
