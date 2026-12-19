package com.refocus.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.refocus.timer.FocusTimerViewModel
import java.util.Locale

@Composable
fun FocusScreen(
    viewModel: FocusTimerViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val minutes = state.remainingSeconds / 60
    val seconds = state.remainingSeconds % 60
    val formattedTime = String.format(Locale.US, "%02d:%02d", minutes, seconds)

    val statusLabel = when {
        state.isRunning -> "Running"
        state.isPaused -> "Paused"
        state.remainingSeconds == 0 -> "Completed"
        else -> "Ready"
    }

    val toggleContentDescription = when {
        state.isRunning -> "Pause focus timer"
        state.isPaused -> "Resume focus timer"
        else -> "Start focus timer"
    }

    Column(
        modifier = modifier.padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = statusLabel,
            style = MaterialTheme.typography.labelLarge
        )
        Text(
            text = formattedTime,
            style = MaterialTheme.typography.displayMedium,
            modifier = Modifier
                .testTag("timer_display")
                .semantics {
                    contentDescription = "Remaining focus time $formattedTime"
                }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = { viewModel.onToggleClick() },
                enabled = state.isRunning || state.remainingSeconds > 0,
                modifier = Modifier
                    .testTag("toggle_timer_button")
                    .semantics {
                        contentDescription = toggleContentDescription
                    }
            ) {
                Text(
                    text = when {
                        state.isRunning -> "Pause"
                        state.isPaused -> "Resume"
                        else -> "Start Focus"
                    }
                )
            }
            OutlinedButton(
                onClick = { viewModel.reset() },
                modifier = Modifier
                    .testTag("reset_timer_button")
                    .semantics {
                        contentDescription = "Reset focus timer"
                    }
            ) {
                Text(text = "Reset")
            }
        }
        Text(
            text = "Completed sessions today: ${state.completedSessionsToday}",
            style = MaterialTheme.typography.bodyMedium
        )
    }
}
