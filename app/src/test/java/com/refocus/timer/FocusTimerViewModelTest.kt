package com.refocus.timer

import androidx.lifecycle.SavedStateHandle
import com.refocus.service.ForegroundServiceStartResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FocusTimerViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialStateDefaultsToStandardPomodoroDuration() {
        val vm = FocusTimerViewModel()
        val state = vm.uiState.value
        assertEquals(FocusTimerViewModel.DEFAULT_DURATION_SECONDS, state.remainingSeconds)
        assertEquals(FocusTimerViewModel.PRESET_25_MINUTES_SECONDS, state.selectedPresetSeconds)
        assertFalse(state.isRunning)
        assertFalse(state.isPaused)
        assertEquals(0, state.completedSessionsToday)
    }

    @Test
    fun selectingPresetsUpdatesDurationAndSelectedPresetState() {
        val vm = FocusTimerViewModel()

        vm.selectPreset(FocusTimerViewModel.PRESET_15_MINUTES_SECONDS)
        assertEquals(900, vm.uiState.value.remainingSeconds)
        assertEquals(900, vm.uiState.value.selectedPresetSeconds)
        assertFalse(vm.uiState.value.isRunning)
        assertFalse(vm.uiState.value.isPaused)

        vm.selectPreset(FocusTimerViewModel.PRESET_45_MINUTES_SECONDS)
        assertEquals(2700, vm.uiState.value.remainingSeconds)
        assertEquals(2700, vm.uiState.value.selectedPresetSeconds)
        assertFalse(vm.uiState.value.isRunning)
        assertFalse(vm.uiState.value.isPaused)

        vm.selectPreset(FocusTimerViewModel.PRESET_25_MINUTES_SECONDS)
        assertEquals(1500, vm.uiState.value.remainingSeconds)
        assertEquals(1500, vm.uiState.value.selectedPresetSeconds)
        assertFalse(vm.uiState.value.isRunning)
        assertFalse(vm.uiState.value.isPaused)
    }

    @Test
    fun selectPresetIsIgnoredWhileTimerIsRunning() = runTest(testDispatcher) {
        val vm = FocusTimerViewModel()
        vm.startOrResume()
        advanceTimeBy(5_000L)
        runCurrent()

        assertTrue(vm.uiState.value.isRunning)
        assertEquals(1495, vm.uiState.value.remainingSeconds)
        assertEquals(FocusTimerViewModel.PRESET_25_MINUTES_SECONDS, vm.uiState.value.selectedPresetSeconds)

        vm.selectPreset(FocusTimerViewModel.PRESET_15_MINUTES_SECONDS)
        assertTrue(vm.uiState.value.isRunning)
        assertEquals(1495, vm.uiState.value.remainingSeconds)
        assertEquals(FocusTimerViewModel.PRESET_25_MINUTES_SECONDS, vm.uiState.value.selectedPresetSeconds)

        vm.selectPreset(FocusTimerViewModel.PRESET_45_MINUTES_SECONDS)
        advanceTimeBy(2_000L)
        runCurrent()
        assertTrue(vm.uiState.value.isRunning)
        assertEquals(1493, vm.uiState.value.remainingSeconds)
        assertEquals(FocusTimerViewModel.PRESET_25_MINUTES_SECONDS, vm.uiState.value.selectedPresetSeconds)

        vm.pause()
    }

    @Test
    fun selectPresetWhenPausedClearsPausedStateAndDefaultResetUsesSelectedPreset() = runTest(testDispatcher) {
        val vm = FocusTimerViewModel()
        vm.startOrResume()
        advanceTimeBy(10_000L)
        runCurrent()
        vm.pause()

        assertTrue(vm.uiState.value.isPaused)
        vm.selectPreset(FocusPreset.SHORT)
        assertEquals(900, vm.uiState.value.selectedPresetSeconds)
        assertEquals(900, vm.uiState.value.remainingSeconds)
        assertFalse(vm.uiState.value.isRunning)
        assertFalse(vm.uiState.value.isPaused)

        vm.startOrResume()
        advanceTimeBy(5_000L)
        runCurrent()
        vm.pause()
        assertEquals(895, vm.uiState.value.remainingSeconds)

        vm.reset()
        assertEquals(900, vm.uiState.value.remainingSeconds)
        assertEquals(900, vm.uiState.value.selectedPresetSeconds)
        assertFalse(vm.uiState.value.isRunning)
        assertFalse(vm.uiState.value.isPaused)
    }

    @Test
    fun selectPresetPreservesCompletedSessionsAndPersistsAcrossProcessDeath() = runTest(testDispatcher) {
        val initialHandle = SavedStateHandle()
        val vm1 = FocusTimerViewModel(initialHandle)
        vm1.reset(1)
        vm1.startOrResume()
        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(1, vm1.uiState.value.completedSessionsToday)

        vm1.selectPreset(FocusPreset.LONG)
        assertEquals(1, vm1.uiState.value.completedSessionsToday)
        assertEquals(2700, vm1.uiState.value.selectedPresetSeconds)
        assertEquals(2700, vm1.uiState.value.remainingSeconds)

        val vm2 = FocusTimerViewModel(snapshotHandle(initialHandle))
        assertEquals(1, vm2.uiState.value.completedSessionsToday)
        assertEquals(2700, vm2.uiState.value.selectedPresetSeconds)
        assertEquals(2700, vm2.uiState.value.remainingSeconds)
    }

    @Test
    fun startPauseAndResetUpdateTimerStateCorrectly() = runTest(testDispatcher) {
        var nowMs = 1_000_000L
        val vm = FocusTimerViewModel(SavedStateHandle()) { nowMs }

        vm.reset(120)
        assertEquals(120, vm.uiState.value.remainingSeconds)
        assertFalse(vm.uiState.value.isRunning)
        assertFalse(vm.uiState.value.isPaused)

        vm.startOrResume()
        assertTrue(vm.uiState.value.isRunning)
        assertFalse(vm.uiState.value.isPaused)

        // Repeated startOrResume calls while running should not launch duplicate tickers
        vm.startOrResume()
        advanceTimeBy(3_000L)
        runCurrent()
        assertEquals(117, vm.uiState.value.remainingSeconds)

        vm.pause()
        assertFalse(vm.uiState.value.isRunning)
        assertTrue(vm.uiState.value.isPaused)

        advanceTimeBy(5_000L)
        runCurrent()
        assertEquals(117, vm.uiState.value.remainingSeconds)

        vm.reset()
        assertEquals(FocusTimerViewModel.DEFAULT_DURATION_SECONDS, vm.uiState.value.remainingSeconds)
        assertFalse(vm.uiState.value.isRunning)
        assertFalse(vm.uiState.value.isPaused)
    }

    @Test
    fun countdownCompletionStopsTimerAndIncrementsCompletedSessions() = runTest(testDispatcher) {
        val vm = FocusTimerViewModel()
        vm.reset(2)
        vm.startOrResume()

        advanceTimeBy(2_000L)
        runCurrent()

        val state = vm.uiState.value
        assertEquals(0, state.remainingSeconds)
        assertFalse(state.isRunning)
        assertFalse(state.isPaused)
        assertEquals(1, state.completedSessionsToday)
    }

    @Test
    fun activeCountdownPersistsAndRestoresWithElapsedTimeAfterProcessDeath() = runTest(testDispatcher) {
        var nowMs = 1_000_000L
        val initialHandle = SavedStateHandle()
        val vm1 = FocusTimerViewModel(initialHandle) { nowMs }

        vm1.reset(600)
        vm1.startOrResume()

        advanceTimeBy(5_000L)
        runCurrent()
        nowMs += 5_000L
        assertEquals(595, vm1.uiState.value.remainingSeconds)

        val restoredHandle = snapshotHandle(initialHandle)
        vm1.pause()

        nowMs += 120_000L
        val vm2 = FocusTimerViewModel(restoredHandle) { nowMs }

        assertEquals(475, vm2.uiState.value.remainingSeconds)
        assertTrue(vm2.uiState.value.isRunning)
        assertFalse(vm2.uiState.value.isPaused)

        vm2.pause()
    }

    @Test
    fun pausedCountdownPersistsAndRestoresWithoutAutoStarting() = runTest(testDispatcher) {
        var nowMs = 2_000_000L
        val initialHandle = SavedStateHandle()
        val vm1 = FocusTimerViewModel(initialHandle) { nowMs }

        vm1.reset(300)
        vm1.startOrResume()
        advanceTimeBy(10_000L)
        runCurrent()
        nowMs += 10_000L
        vm1.pause()

        val restoredHandle = snapshotHandle(initialHandle)
        nowMs += 600_000L
        val vm2 = FocusTimerViewModel(restoredHandle) { nowMs }

        assertEquals(290, vm2.uiState.value.remainingSeconds)
        assertFalse(vm2.uiState.value.isRunning)
        assertTrue(vm2.uiState.value.isPaused)
    }

    @Test
    fun repeatedStartOrResumeCallsAdvanceOnlySingleTimerProgression() = runTest(testDispatcher) {
        var nowMs = 3_000_000L
        val vm = FocusTimerViewModel(SavedStateHandle()) { nowMs }
        vm.reset(60)

        repeat(5) {
            vm.startOrResume()
        }
        assertTrue(vm.uiState.value.isRunning)

        advanceTimeBy(4_000L)
        runCurrent()
        assertEquals(56, vm.uiState.value.remainingSeconds)

        vm.startOrResume()
        advanceTimeBy(3_000L)
        runCurrent()
        assertEquals(53, vm.uiState.value.remainingSeconds)
        vm.pause()
    }

    @Test
    fun rapidToggleTapsAreDebouncedUsingMonotonicClock() = runTest(testDispatcher) {
        var wallMs = 4_000_000L
        var monoMs = 10_000L
        val vm = FocusTimerViewModel(
            savedStateHandle = SavedStateHandle(),
            timeProvider = { wallMs },
            monotonicTimeProvider = { monoMs }
        )
        vm.reset(120)

        vm.onToggleClick()
        assertTrue(vm.uiState.value.isRunning)

        monoMs += 50L
        vm.onToggleClick()
        monoMs += 100L
        vm.onToggleClick()
        assertTrue(vm.uiState.value.isRunning)

        advanceTimeBy(3_000L)
        runCurrent()
        assertEquals(117, vm.uiState.value.remainingSeconds)

        monoMs += FocusTimerViewModel.TOGGLE_DEBOUNCE_MS
        vm.onToggleClick()
        assertFalse(vm.uiState.value.isRunning)
        assertTrue(vm.uiState.value.isPaused)

        monoMs += 50L
        vm.onToggleClick()
        assertFalse(vm.uiState.value.isRunning)
        assertTrue(vm.uiState.value.isPaused)

        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(117, vm.uiState.value.remainingSeconds)

        monoMs += FocusTimerViewModel.TOGGLE_DEBOUNCE_MS
        vm.onToggleClick()
        assertTrue(vm.uiState.value.isRunning)
        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(115, vm.uiState.value.remainingSeconds)
        vm.pause()
    }

    @Test
    fun debounceUsesMonotonicClockIndependentOfWallClockJumps() = runTest(testDispatcher) {
        var wallMs = 10_000_000L
        var monoMs = 50_000L
        val vm = FocusTimerViewModel(
            savedStateHandle = SavedStateHandle(),
            timeProvider = { wallMs },
            monotonicTimeProvider = { monoMs }
        )
        vm.reset(120)

        vm.onToggleClick()
        assertTrue(vm.uiState.value.isRunning)

        wallMs += 3_600_000L
        monoMs += 50L
        vm.onToggleClick()
        assertTrue(vm.uiState.value.isRunning)

        wallMs -= 7_200_000L
        monoMs += 50L
        vm.onToggleClick()
        assertTrue(vm.uiState.value.isRunning)

        monoMs += FocusTimerViewModel.TOGGLE_DEBOUNCE_MS
        vm.onToggleClick()
        assertFalse(vm.uiState.value.isRunning)
        assertTrue(vm.uiState.value.isPaused)
    }

    @Test
    fun rapidStartPauseResumeResetSequenceMaintainsConsistentState() = runTest(testDispatcher) {
        var wallMs = 20_000_000L
        var monoMs = 100_000L
        val vm = FocusTimerViewModel(
            savedStateHandle = SavedStateHandle(),
            timeProvider = { wallMs },
            monotonicTimeProvider = { monoMs }
        )
        vm.reset(60)

        vm.onToggleClick()
        monoMs += 20L
        vm.onToggleClick()
        assertTrue(vm.uiState.value.isRunning)
        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(58, vm.uiState.value.remainingSeconds)

        monoMs += FocusTimerViewModel.TOGGLE_DEBOUNCE_MS
        vm.onToggleClick()
        monoMs += 20L
        vm.onToggleClick()
        assertFalse(vm.uiState.value.isRunning)
        assertTrue(vm.uiState.value.isPaused)
        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(58, vm.uiState.value.remainingSeconds)

        monoMs += FocusTimerViewModel.TOGGLE_DEBOUNCE_MS
        vm.onToggleClick()
        assertTrue(vm.uiState.value.isRunning)
        advanceTimeBy(3_000L)
        runCurrent()
        assertEquals(55, vm.uiState.value.remainingSeconds)

        vm.reset(60)
        assertFalse(vm.uiState.value.isRunning)
        assertFalse(vm.uiState.value.isPaused)
        assertEquals(60, vm.uiState.value.remainingSeconds)

        monoMs += 10L
        vm.onToggleClick()
        assertTrue(vm.uiState.value.isRunning)
        advanceTimeBy(4_000L)
        runCurrent()
        assertEquals(56, vm.uiState.value.remainingSeconds)
        vm.pause()
    }

    @Test
    fun startOrResumeIsIgnoredWhenRemainingSecondsIsZero() = runTest(testDispatcher) {
        val vm = FocusTimerViewModel()
        vm.reset(0)

        vm.startOrResume()
        advanceTimeBy(2_000L)
        runCurrent()

        assertEquals(0, vm.uiState.value.remainingSeconds)
        assertFalse(vm.uiState.value.isRunning)
        assertEquals(0, vm.uiState.value.completedSessionsToday)
    }

    @Test
    fun resetClearsToggleDebounceSoUserCanRestartImmediately() = runTest(testDispatcher) {
        var wallMs = 5_000_000L
        var monoMs = 200_000L
        val vm = FocusTimerViewModel(
            savedStateHandle = SavedStateHandle(),
            timeProvider = { wallMs },
            monotonicTimeProvider = { monoMs }
        )
        vm.reset(90)

        vm.onToggleClick()
        assertTrue(vm.uiState.value.isRunning)

        vm.reset(90)
        monoMs += 50L
        vm.onToggleClick()
        assertTrue(vm.uiState.value.isRunning)

        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(88, vm.uiState.value.remainingSeconds)
        vm.pause()
    }

    @Test
    fun accessibilityDescriptionsAndLabelsRemainConsistentAcrossStates() {
        assertEquals("Start", FocusTimerAccessibility.toggleButtonLabel(isRunning = false, isPaused = false))
        assertEquals("Resume", FocusTimerAccessibility.toggleButtonLabel(isRunning = false, isPaused = true))
        assertEquals("Pause", FocusTimerAccessibility.toggleButtonLabel(isRunning = true, isPaused = false))
        assertEquals("Start focus timer", FocusTimerAccessibility.toggleContentDescription(isRunning = false, isPaused = false))
        assertEquals("Resume focus timer", FocusTimerAccessibility.toggleContentDescription(isRunning = false, isPaused = true))
        assertEquals("Pause focus timer", FocusTimerAccessibility.toggleContentDescription(isRunning = true, isPaused = false))
        assertEquals("Reset", FocusTimerAccessibility.RESET_BUTTON_LABEL)
        assertEquals("Reset focus timer", FocusTimerAccessibility.RESET_CONTENT_DESCRIPTION)
        assertEquals("Remaining focus time 25:00", FocusTimerAccessibility.timerDisplayContentDescription("25:00"))
    }

    @Test
    fun backgroundRestrictionMarksServiceNotRunningAndAllowsSafeRetryWithoutStoppingTimer() = runTest(testDispatcher) {
        val vm = FocusTimerViewModel()
        vm.reset(60)
        vm.startOrResume()

        vm.onForegroundServiceStartResult(ForegroundServiceStartResult.STOPPED_BACKGROUND_RESTRICTION)
        val failedState = vm.uiState.value
        assertTrue(failedState.isRunning)
        assertFalse(failedState.isForegroundServiceRunning)
        assertTrue(failedState.canRetryForegroundService)
        assertTrue(failedState.serviceStatusMessage != null)

        // Timer continues progressing cleanly once per second (no duplicate or killed ticker)
        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(58, vm.uiState.value.remainingSeconds)

        // Retry succeeds after user returns to the app
        var retryCalls = 0
        val retried = vm.retryForegroundService {
            retryCalls += 1
            ForegroundServiceStartResult.STARTED_VISIBLE
        }
        assertTrue(retried)
        assertEquals(1, retryCalls)
        assertTrue(vm.uiState.value.isForegroundServiceRunning)
        assertFalse(vm.uiState.value.canRetryForegroundService)
        assertEquals(null, vm.uiState.value.serviceStatusMessage)

        // Retrying again while service is already running is a safe no-op
        val secondRetry = vm.retryForegroundService {
            retryCalls += 1
            ForegroundServiceStartResult.STARTED_VISIBLE
        }
        assertFalse(secondRetry)
        assertEquals(1, retryCalls)

        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(56, vm.uiState.value.remainingSeconds)
        vm.pause()
    }

    @Test
    fun notificationSuppressedStateStaysDistinctFromServiceFailureStates() {
        val vm = FocusTimerViewModel()
        vm.onForegroundServiceStartResult(ForegroundServiceStartResult.STARTED_NOTIFICATION_SUPPRESSED)
        assertTrue(vm.uiState.value.isForegroundServiceRunning)
        assertFalse(vm.uiState.value.canRetryForegroundService)
        assertTrue(vm.uiState.value.serviceStatusMessage != null)

        vm.onForegroundServiceStartResult(ForegroundServiceStartResult.STOPPED_SECURITY_EXCEPTION)
        assertFalse(vm.uiState.value.isForegroundServiceRunning)
        assertTrue(vm.uiState.value.canRetryForegroundService)
        assertTrue(vm.uiState.value.serviceStatusMessage!!.contains("permission", ignoreCase = true))

        // Pausing or resetting clears stale service error messages
        vm.pause()
        assertFalse(vm.uiState.value.isForegroundServiceRunning)
        assertFalse(vm.uiState.value.canRetryForegroundService)
        assertEquals(null, vm.uiState.value.serviceStatusMessage)
    }

    @Test
    fun retryForegroundServiceIsNoOpWhenTimerIsNotRunning() {
        val vm = FocusTimerViewModel()
        var calls = 0
        val retried = vm.retryForegroundService {
            calls += 1
            ForegroundServiceStartResult.STARTED_VISIBLE
        }
        assertFalse(retried)
        assertEquals(0, calls)
    }

    @Test
    fun naturalCompletionClearsRunningForegroundServiceState() = runTest(testDispatcher) {
        val vm = FocusTimerViewModel()
        vm.reset(2)
        vm.startOrResume()
        vm.onForegroundServiceStartResult(ForegroundServiceStartResult.STARTED_VISIBLE)
        assertTrue(vm.uiState.value.isForegroundServiceRunning)

        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(1, vm.uiState.value.remainingSeconds)
        assertTrue(vm.uiState.value.isRunning)
        assertTrue(vm.uiState.value.isForegroundServiceRunning)

        advanceTimeBy(1_000L)
        runCurrent()
        val completed = vm.uiState.value
        assertEquals(0, completed.remainingSeconds)
        assertFalse(completed.isRunning)
        assertEquals(1, completed.completedSessionsToday)
        assertFalse(completed.isForegroundServiceRunning)
        assertEquals(null, completed.serviceStatusMessage)
        assertFalse(completed.canRetryForegroundService)
    }

    @Test
    fun naturalCompletionClearsResidualServiceStatusMessage() = runTest(testDispatcher) {
        val vm = FocusTimerViewModel()
        vm.reset(2)
        vm.startOrResume()
        vm.onForegroundServiceStartResult(ForegroundServiceStartResult.STARTED_NOTIFICATION_SUPPRESSED)
        assertTrue(vm.uiState.value.isForegroundServiceRunning)
        assertTrue(vm.uiState.value.serviceStatusMessage != null)
        assertFalse(vm.uiState.value.canRetryForegroundService)

        advanceTimeBy(2_000L)
        runCurrent()
        val completed = vm.uiState.value
        assertEquals(0, completed.remainingSeconds)
        assertFalse(completed.isRunning)
        assertFalse(completed.isForegroundServiceRunning)
        assertEquals(null, completed.serviceStatusMessage)
        assertFalse(completed.canRetryForegroundService)
    }

    @Test
    fun naturalCompletionClearsRetryableServiceErrorState() = runTest(testDispatcher) {
        val vm = FocusTimerViewModel()
        vm.reset(2)
        vm.startOrResume()
        vm.onForegroundServiceStartResult(ForegroundServiceStartResult.STOPPED_BACKGROUND_RESTRICTION)
        assertFalse(vm.uiState.value.isForegroundServiceRunning)
        assertTrue(vm.uiState.value.serviceStatusMessage != null)
        assertTrue(vm.uiState.value.canRetryForegroundService)

        advanceTimeBy(2_000L)
        runCurrent()
        val completed = vm.uiState.value
        assertEquals(0, completed.remainingSeconds)
        assertFalse(completed.isRunning)
        assertFalse(completed.isForegroundServiceRunning)
        assertEquals(null, completed.serviceStatusMessage)
        assertFalse(completed.canRetryForegroundService)

        var retryCalls = 0
        val retried = vm.retryForegroundService {
            retryCalls += 1
            ForegroundServiceStartResult.STARTED_VISIBLE
        }
        assertFalse(retried)
        assertEquals(0, retryCalls)
    }

    private fun snapshotHandle(source: SavedStateHandle): SavedStateHandle {
        return SavedStateHandle(source.keys().associateWith { key -> source.get<Any?>(key) })
    }
}
