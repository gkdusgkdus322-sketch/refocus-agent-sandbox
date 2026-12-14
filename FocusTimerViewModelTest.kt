package com.refocus.timer

import androidx.lifecycle.SavedStateHandle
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
        assertFalse(state.isRunning)
        assertFalse(state.isPaused)
        assertEquals(0, state.completedSessionsToday)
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

    private fun snapshotHandle(source: SavedStateHandle): SavedStateHandle {
        return SavedStateHandle(source.keys().associateWith { key -> source.get<Any?>(key) })
    }
}
