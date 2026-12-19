package com.refocus.timer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Locale

@Composable
fun FocusScreen(
    viewModel: FocusTimerViewModel,
    modifier: Modifier = Modifier,
    onRetryForegroundService: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    FocusScreenContent(
        uiState = uiState,
        onSelectPreset = viewModel::selectPreset,
        onStartOrResume = { viewModel.onToggleClick() },
        onPause = { viewModel.onToggleClick() },
        onReset = { viewModel.reset() },
        onRetryForegroundService = onRetryForegroundService,
        modifier = modifier
    )
}

@Composable
fun FocusScreenContent(
    uiState: FocusTimerUiState,
    onSelectPreset: (Int) -> Unit,
    onStartOrResume: () -> Unit,
    onPause: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
    onRetryForegroundService: () -> Unit = {}
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            FocusPresetSelector(
                selectedPresetSeconds = uiState.selectedPresetSeconds,
                isRunning = uiState.isRunning,
                onSelectPreset = onSelectPreset
            )

            Spacer(modifier = Modifier.height(32.dp))

            val formattedTime = formatDuration(uiState.remainingSeconds)
            Text(
                text = formattedTime,
                style = MaterialTheme.typography.displayLarge,
                modifier = Modifier
                    .testTag("timer_display")
                    .semantics {
                        contentDescription = FocusTimerAccessibility.timerDisplayContentDescription(formattedTime)
                    }
            )

            Spacer(modifier = Modifier.height(24.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (uiState.isRunning) {
                    Button(
                        onClick = onPause,
                        modifier = Modifier
                            .testTag("pause_button")
                            .semantics {
                                contentDescription = FocusTimerAccessibility.toggleContentDescription(
                                    isRunning = true,
                                    isPaused = false
                                )
                            }
                    ) {
                        Text(
                            text = FocusTimerAccessibility.toggleButtonLabel(
                                isRunning = true,
                                isPaused = false
                            )
                        )
                    }
                } else {
                    Button(
                        onClick = onStartOrResume,
                        enabled = uiState.remainingSeconds > 0,
                        modifier = Modifier
                            .testTag("start_button")
                            .semantics {
                                contentDescription = FocusTimerAccessibility.toggleContentDescription(
                                    isRunning = false,
                                    isPaused = uiState.isPaused
                                )
                            }
                    ) {
                        Text(
                            text = FocusTimerAccessibility.toggleButtonLabel(
                                isRunning = false,
                                isPaused = uiState.isPaused
                            )
                        )
                    }
                }

                OutlinedButton(
                    onClick = onReset,
                    modifier = Modifier
                        .testTag("reset_button")
                        .semantics {
                            contentDescription = FocusTimerAccessibility.RESET_CONTENT_DESCRIPTION
                        }
                ) {
                    Text(text = FocusTimerAccessibility.RESET_BUTTON_LABEL)
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "Completed sessions today: ${uiState.completedSessionsToday}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("completed_sessions")
            )
            val statusMessage = uiState.serviceStatusMessage
            if (statusMessage != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (uiState.canRetryForegroundService) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .testTag("service_status_message")
                        .semantics {
                            contentDescription = statusMessage
                        }
                )
            }
            if (uiState.canRetryForegroundService && uiState.isRunning) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onRetryForegroundService,
                    modifier = Modifier
                        .testTag("retry_service_button")
                        .semantics {
                            contentDescription = FocusTimerAccessibility.RETRY_SERVICE_CONTENT_DESCRIPTION
                        }
                ) {
                    Text(text = FocusTimerAccessibility.RETRY_SERVICE_LABEL)
                }
            }
        }
    }
}

@Composable
fun FocusPresetSelector(
    selectedPresetSeconds: Int,
    isRunning: Boolean,
    onSelectPreset: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FocusPreset.entries.forEach { preset ->
            FilterChip(
                selected = selectedPresetSeconds == preset.durationSeconds,
                onClick = { onSelectPreset(preset.durationSeconds) },
                enabled = !isRunning,
                label = { Text(text = preset.label) },
                modifier = Modifier
                    .testTag("preset_${preset.durationSeconds}")
                    .semantics {
                        contentDescription = "Focus preset ${preset.label}"
                    }
            )
        }
    }
}

internal fun formatDuration(totalSeconds: Int): String {
    val safeSeconds = totalSeconds.coerceAtLeast(0)
    val minutes = safeSeconds / 60
    val seconds = safeSeconds % 60
    return String.format(Locale.US, "%02d:%02d", minutes, seconds)
}
