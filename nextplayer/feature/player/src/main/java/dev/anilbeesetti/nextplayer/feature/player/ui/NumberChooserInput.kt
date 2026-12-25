package dev.anilbeesetti.nextplayer.feature.player.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.ui.R
import dev.anilbeesetti.nextplayer.core.ui.components.NextOutlinedTextField
import java.util.Locale
import kotlin.math.roundToLong
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun DelayInput(
    value: Long,
    onValueChange: (Long) -> Unit,
    minDelayMs: Long = Long.MIN_VALUE,
    maxDelayMs: Long = Long.MAX_VALUE,
    showReset: Boolean = false,
) {
    var latestValue by remember { mutableLongStateOf(value = value) }
    latestValue = value
    var valueString by remember {
        mutableStateOf(
            value = formatDelaySeconds(value),
        )
    }

    LaunchedEffect(key1 = value) {
        val currentValue = valueString.toDoubleOrNull() ?: 0.0
        if (valueString.isEmpty() && value == 0L) return@LaunchedEffect
        if (currentValue == (value / 1000.0)) return@LaunchedEffect
        valueString = formatDelaySeconds(value)
    }

    Column {
        NumberChooserInput(
            title = stringResource(R.string.delay),
            value = valueString,
            suffix = { Text(text = "sec") },
            onValueChange = { newValue ->
                if (newValue.isBlank()) {
                    valueString = ""
                    latestValue = 0L
                    onValueChange(0)
                    return@NumberChooserInput
                }

                val cleanedValue = newValue.trimStart()

                if (cleanedValue == "-" || cleanedValue == "." || cleanedValue == "-.") {
                    valueString = cleanedValue
                    return@NumberChooserInput
                }

                val decimalPattern = "^-?\\d*\\.?\\d{0,2}$".toRegex()
                if (!cleanedValue.matches(regex = decimalPattern)) {
                    return@NumberChooserInput
                }

                valueString = cleanedValue

                runCatching {
                    val doubleValue = cleanedValue.toDoubleOrNull() ?: 0.0
                    val milliseconds = (doubleValue * 1000).roundToLong().coerceIn(
                        minDelayMs,
                        maxDelayMs,
                    )
                    latestValue = milliseconds
                    onValueChange(milliseconds)
                }
            },
            onIncrement = {
                val next = (latestValue + 100).coerceIn(
                    minDelayMs,
                    maxDelayMs,
                )
                latestValue = next
                onValueChange(next)
            },
            onDecrement = {
                val next = (latestValue - 100).coerceIn(
                    minDelayMs,
                    maxDelayMs,
                )
                latestValue = next
                onValueChange(next)
            },
        )
        if (showReset) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    enabled = value != 0L,
                    onClick = {
                        valueString = "0"
                        latestValue = 0L
                        onValueChange(0L)
                    },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_reset),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(text = stringResource(R.string.reset))
                }
            }
        }
    }
}

private fun formatDelaySeconds(delayMs: Long): String = if (delayMs == 0L) {
    "0"
} else {
    "%.2f".format(
        Locale.US,
        delayMs / 1000.0,
    )
}

@Composable
internal fun NumberChooserInput(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    onValueChange: (String) -> Unit,
    onIncrement: () -> Unit = {},
    onDecrement: () -> Unit = {},
    suffix: @Composable (() -> Unit)? = null,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        FilledTonalIconButton(
            onClick = {},
            modifier = Modifier.repeatingClickable(onClick = onDecrement),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_remove),
                contentDescription = null,
            )
        }
        NextOutlinedTextField(
            label = { Text(text = title) },
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(weight = 1f),
            suffix = suffix,
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Decimal,
            ),
        )
        FilledTonalIconButton(
            onClick = {},
            modifier = Modifier.repeatingClickable(onClick = onIncrement),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_add),
                contentDescription = null,
            )
        }
    }
}

private fun Modifier.repeatingClickable(
    enabled: Boolean = true,
    maxDelayMillis: Long = 200,
    minDelayMillis: Long = 5,
    delayDecayFactor: Float = .20f,
    onClick: () -> Unit,
): Modifier = composed {
    val updatedOnClick by rememberUpdatedState(newValue = onClick)

    this.pointerInput(key1 = enabled) {
        coroutineScope {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val heldButtonJob = launch {
                    var currentDelayMillis = maxDelayMillis
                    while (enabled && down.pressed) {
                        updatedOnClick()
                        delay(timeMillis = currentDelayMillis)
                        val nextMillis =
                            currentDelayMillis - (currentDelayMillis * delayDecayFactor)
                        currentDelayMillis =
                            nextMillis.toLong().coerceAtLeast(minimumValue = minDelayMillis)
                    }
                }
                waitForUpOrCancellation()
                heldButtonJob.cancel()
            }
        }
    }
}
