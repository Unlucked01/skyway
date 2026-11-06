package ru.skyway.app.scanner

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureGateTest {
    @Test
    fun duplicateAndLateCallbacksAreRejected() {
        val gate = CaptureGate()
        val first = gate.begin()
        assertTrue(gate.accept(first))
        assertFalse(gate.accept(first))

        val second = gate.begin()
        assertFalse(gate.accept(first))
        gate.stop()
        assertFalse(gate.accept(second))
    }
}
