package com.starmap.app

import com.starmap.app.sky.TimeMachine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeMachineTest {
    @Test
    fun timeLapsePausesOffScreenAndResumesWithoutAJump() = runBlocking {
        val onScreen = MutableStateFlow(false)
        val scope = CoroutineScope(Dispatchers.Default)
        val machine = TimeMachine(scope, onScreen)
        val hour = 3_600_000L
        machine.setFlowRate(hour) // an hour a second
        val start = machine.currentSkyTimeMillis()
        delay(500)
        assertEquals(start, machine.currentSkyTimeMillis())

        onScreen.value = true
        delay(150)
        // Only the time since coming back counts, not the half second away.
        assertTrue(machine.currentSkyTimeMillis() - start < hour * 0.45)
        delay(300)
        assertTrue(machine.currentSkyTimeMillis() > start)
        scope.cancel()
    }
}
