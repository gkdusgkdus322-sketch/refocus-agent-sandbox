package com.refocus.timer

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.refocus.service.ForegroundServiceStartResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class FocusPreset(val durationSeconds: Int, val label: String) {
    SHORT(FocusTimerViewModel.PRESET_15_MINUTES_SECONDS, "15m"),
    STANDARD(FocusTimerViewModel.PRESET_25_MINUTES_SECONDS, "25m"),
    LONG(FocusTimerViewModel.PRESET_45_MINUTES_SECONDS, "45m");

    companion object {
        val DEFAULT: FocusPreset = STANDARD

        fun fromDurationSeconds(durationSeconds: Int): FocusPreset? =
            entries.firstOrNull { it.durationSeconds == durationSeconds }
    }
}

data class FocusTimerUiState(
    val remainingSeconds: Int = FocusTimerViewModel.DEFAULT_DURATION_SECONDS,
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val completedSessionsToday: Int = 0,
    val selectedPresetSeconds: Int = FocusTimerViewModel.DEFAULT_DURATION_SECONDS,
    val isForegroundServiceRunning: Boolean = false,
    val serviceStatusMessage: String? = null,
    val canRetryForegroundService: Boolean = false
)

/**
 * Shared labels and accessibility descriptions so both FocusScreen entrypoints stay in parity.
 */
object FocusTimerAccessibility {
    const val RESET_BUTTON_LABEL = "Reset"
    const val RESET_CONTENT_DESCRIPTION = "Reset focus timer"
    const val RETRY_SERVICE_LABEL = "Retry Service"
    const val RETRY_SERVICE_CONTENT_DESCRIPTION = "Retry starting foreground service"

    fun timerDisplayContentDescription(formattedTime: String): String =
        "Remaining focus time $formattedTime"

    fun toggleButtonLabel(isRunning: Boolean, isPaused: Boolean): String = when {
        isRunning -> "Pause"
        isPaused -> "Resume"
        else -> "Start"
    }

    fun toggleContentDescription(isRunning: Boolean, isPaused: Boolean): String = when {
        isRunning -> "Pause focus timer"
        isPaused -> "Resume focus timer"
        else -> "Start focus timer"
    }
}

/**
 * Manages Pomodoro countdown state.
 *
 * Clock separation:
 * - [timeProvider] supplies wall-clock epoch milliseconds solely for persisting and
 *   recovering `targetEndEpochMs` across process death.
 * - [monotonicTimeProvider] supplies monotonic milliseconds solely for UI toggle debouncing
 *   so wall-clock changes (NTP sync, DST, manual adjustments) cannot break cooldown gating.
 *   Defaults to `System.nanoTime() / 1_000_000L` (monotonic on Android and plain JVM tests);
 *   Android callers may also inject `{ SystemClock.elapsedRealtime() }`.
 */
class FocusTimerViewModel @JvmOverloads constructor(
    private val savedStateHandle: SavedStateHandle = SavedStateHandle(),
    private val monotonicTimeProvider: () -> Long = { System.nanoTime() / 1_000_000L },
    private val timeProvider: () -> Long = { System.currentTimeMillis() }
) : ViewModel() {

    private val _uiState = MutableStateFlow(FocusTimerUiState())
    val uiState: StateFlow<FocusTimerUiState> = _uiState.asStateFlow()

    private var tickerJob: Job? = null
    private var lastToggleMonotonicMs: Long? = null

    init {
        restoreState()
    }

    private fun restoreState() {
        val savedSelectedPreset = savedStateHandle.get<Int>(KEY_SELECTED_PRESET_SECONDS)
            ?.takeIf { FocusPreset.fromDurationSeconds(it) != null }
            ?: DEFAULT_DURATION_SECONDS
        val savedRemaining = savedStateHandle.get<Int>(KEY_REMAINING_SECONDS) ?: savedSelectedPreset
        val savedIsPaused = savedStateHandle.get<Boolean>(KEY_IS_PAUSED) ?: false
        val savedTargetEndEpochMs = savedStateHandle.get<Long>(KEY_TARGET_END_EPOCH_MS) ?: 0L
        val savedCompletedSessions = savedStateHandle.get<Int>(KEY_COMPLETED_SESSIONS_TODAY) ?: 0

        if (!savedIsPaused && savedTargetEndEpochMs > 0L) {
            val remainingMs = savedTargetEndEpochMs - timeProvider()
            if (remainingMs > 0L) {
                val recalculatedSeconds = ((remainingMs + 999L) / 1_000L).toInt().coerceAtLeast(1)
                savedStateHandle[KEY_REMAINING_SECONDS] = recalculatedSeconds
                savedStateHandle[KEY_IS_PAUSED] = false
                _uiState.value = FocusTimerUiState(
                    remainingSeconds = recalculatedSeconds,
                    isRunning = true,
                    isPaused = false,
                    completedSessionsToday = savedCompletedSessions,
                    selectedPresetSeconds = savedSelectedPreset
                )
                startTicker()
            } else {
                val updatedCompleted = savedCompletedSessions + 1
                savedStateHandle[KEY_REMAINING_SECONDS] = 0
                savedStateHandle[KEY_IS_PAUSED] = false
                savedStateHandle[KEY_TARGET_END_EPOCH_MS] = 0L
                savedStateHandle[KEY_COMPLETED_SESSIONS_TODAY] = updatedCompleted
                _uiState.value = FocusTimerUiState(
                    remainingSeconds = 0,
                    isRunning = false,
                    isPaused = false,
                    completedSessionsToday = updatedCompleted,
                    selectedPresetSeconds = savedSelectedPreset
                )
            }
        } else {
            _uiState.value = FocusTimerUiState(
                remainingSeconds = savedRemaining.coerceAtLeast(0),
                isRunning = false,
                isPaused = savedIsPaused,
                completedSessionsToday = savedCompletedSessions,
                selectedPresetSeconds = savedSelectedPreset
            )
        }
    }

    fun selectPreset(preset: FocusPreset) {
        selectPreset(preset.durationSeconds)
    }

    fun selectPreset(durationSeconds: Int) {
        if (_uiState.value.isRunning) return
        val preset = FocusPreset.fromDurationSeconds(durationSeconds) ?: return

        savedStateHandle[KEY_SELECTED_PRESET_SECONDS] = preset.durationSeconds
        _uiState.update { it.copy(selectedPresetSeconds = preset.durationSeconds) }
        reset(preset.durationSeconds)
    }

    /**
     * Debounced Start/Pause toggle entrypoint for UI controls so rapid double-taps
     * cannot race timer state updates or spawn duplicate coroutine jobs.
     */
    fun onToggleClick(debounceWindowMs: Long = TOGGLE_DEBOUNCE_MS) {
        val nowMonoMs = monotonicTimeProvider()
        val lastMonoMs = lastToggleMonotonicMs
        if (lastMonoMs != null && (nowMonoMs - lastMonoMs) < debounceWindowMs) {
            return
        }
        lastToggleMonotonicMs = nowMonoMs
        if (_uiState.value.isRunning) {
            pause()
        } else {
            startOrResume()
        }
    }

    fun startOrResume() {
        val current = _uiState.value
        if (current.isRunning || current.remainingSeconds <= 0) return
        tickerJob?.cancel()
        tickerJob = null

        val targetEndEpochMs = timeProvider() + current.remainingSeconds * 1_000L
        savedStateHandle[KEY_REMAINING_SECONDS] = current.remainingSeconds
        savedStateHandle[KEY_IS_PAUSED] = false
        savedStateHandle[KEY_TARGET_END_EPOCH_MS] = targetEndEpochMs

        _uiState.update { it.copy(isRunning = true, isPaused = false) }
        startTicker()
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch {
            while (_uiState.value.remainingSeconds > 0 && _uiState.value.isRunning) {
                delay(1_000L)
                var completed = false
                _uiState.update { state ->
                    if (!state.isRunning) return@update state
                    val next = (state.remainingSeconds - 1).coerceAtLeast(0)
                    completed = next == 0
                    state.copy(
                        remainingSeconds = next,
                        isRunning = next > 0,
                        isPaused = false,
                        completedSessionsToday = if (completed) {
                            state.completedSessionsToday + 1
                        } else {
                            state.completedSessionsToday
                        },
                        isForegroundServiceRunning = if (completed) false else state.isForegroundServiceRunning,
                        serviceStatusMessage = if (completed) null else state.serviceStatusMessage,
                        canRetryForegroundService = if (completed) false else state.canRetryForegroundService
                    )
                }
                val updated = _uiState.value
                savedStateHandle[KEY_REMAINING_SECONDS] = updated.remainingSeconds
                savedStateHandle[KEY_IS_PAUSED] = updated.isPaused
                if (completed || !updated.isRunning) {
                    savedStateHandle[KEY_TARGET_END_EPOCH_MS] = 0L
                    savedStateHandle[KEY_COMPLETED_SESSIONS_TODAY] = updated.completedSessionsToday
                }
            }
        }
    }

    /**
     * Applies the observed [ForegroundServiceStartResult] to UI state without altering the
     * active countdown ticker. Android 13+ notification suppression keeps the service marked
     * as running; API 31+ background restrictions and SecurityExceptions expose retry state.
     */
    fun onForegroundServiceStartResult(result: ForegroundServiceStartResult) {
        _uiState.update { state ->
            when (result) {
                ForegroundServiceStartResult.STARTED_VISIBLE -> state.copy(
                    isForegroundServiceRunning = true,
                    serviceStatusMessage = null,
                    canRetryForegroundService = false
                )
                ForegroundServiceStartResult.STARTED_NOTIFICATION_SUPPRESSED -> state.copy(
                    isForegroundServiceRunning = true,
                    serviceStatusMessage = "Notifications are disabled; timer service is running silently.",
                    canRetryForegroundService = false
                )
                ForegroundServiceStartResult.STOPPED_BACKGROUND_RESTRICTION -> state.copy(
                    isForegroundServiceRunning = false,
                    serviceStatusMessage = "Background start restricted. Return to the app to retry.",
                    canRetryForegroundService = true
                )
                ForegroundServiceStartResult.STOPPED_SECURITY_EXCEPTION -> state.copy(
                    isForegroundServiceRunning = false,
                    serviceStatusMessage = "Foreground service permission error. Check permissions and retry.",
                    canRetryForegroundService = true
                )
                ForegroundServiceStartResult.STOPPED_MISSING_FGS_PERMISSION -> state.copy(
                    isForegroundServiceRunning = false,
                    serviceStatusMessage = "Required foreground service permission is missing.",
                    canRetryForegroundService = false
                )
                ForegroundServiceStartResult.STOPPED_BY_ACTION -> state.copy(
                    isForegroundServiceRunning = false,
                    serviceStatusMessage = null,
                    canRetryForegroundService = false
                )
            }
        }
    }

    /**
     * Retries starting the foreground service when the countdown is active and the service
     * is not already running. Never stops or duplicates the active coroutine ticker.
     */
    fun retryForegroundService(startService: () -> ForegroundServiceStartResult): Boolean {
        val current = _uiState.value
        if (!current.isRunning || current.isForegroundServiceRunning) {
            return false
        }
        val result = startService()
        onForegroundServiceStartResult(result)
        return result.isRunning
    }

    fun pause() {
        tickerJob?.cancel()
        tickerJob = null
        val remaining = _uiState.value.remainingSeconds
        savedStateHandle[KEY_REMAINING_SECONDS] = remaining
        savedStateHandle[KEY_IS_PAUSED] = true
        savedStateHandle[KEY_TARGET_END_EPOCH_MS] = 0L
        _uiState.update {
            it.copy(
                isRunning = false,
                isPaused = true,
                isForegroundServiceRunning = false,
                serviceStatusMessage = null,
                canRetryForegroundService = false
            )
        }
    }

    fun reset(durationSeconds: Int = _uiState.value.selectedPresetSeconds) {
        tickerJob?.cancel()
        tickerJob = null
        lastToggleMonotonicMs = null
        val safeDuration = durationSeconds.coerceAtLeast(0)
        savedStateHandle[KEY_REMAINING_SECONDS] = safeDuration
        savedStateHandle[KEY_IS_PAUSED] = false
        savedStateHandle[KEY_TARGET_END_EPOCH_MS] = 0L
        _uiState.update {
            it.copy(
                remainingSeconds = safeDuration,
                isRunning = false,
                isPaused = false,
                isForegroundServiceRunning = false,
                serviceStatusMessage = null,
                canRetryForegroundService = false
            )
        }
    }

    companion object {
        const val PRESET_15_MINUTES_SECONDS = 15 * 60
        const val PRESET_25_MINUTES_SECONDS = 25 * 60
        const val PRESET_45_MINUTES_SECONDS = 45 * 60
        const val DEFAULT_DURATION_SECONDS = PRESET_25_MINUTES_SECONDS
        const val TOGGLE_DEBOUNCE_MS = 300L
        const val KEY_REMAINING_SECONDS = "remainingSeconds"
        const val KEY_IS_PAUSED = "isPaused"
        const val KEY_TARGET_END_EPOCH_MS = "targetEndEpochMs"
        const val KEY_COMPLETED_SESSIONS_TODAY = "completedSessionsToday"
        const val KEY_SELECTED_PRESET_SECONDS = "selectedPresetSeconds"
    }
}
