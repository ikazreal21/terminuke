package com.terminuke.app.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalModifierStateTest {
    @Test
    fun controlAndAltModifiersToggleAndClearAfterAKey() {
        val state = TerminalModifierState()

        state.toggleControl()
        assertTrue(state.control)
        assertEquals(0x40000000, state.keyHandlerFlags())

        state.toggleAlt()
        assertTrue(state.alt)
        assertEquals(0xC0000000.toInt(), state.keyHandlerFlags())

        state.clear()
        assertFalse(state.control)
        assertFalse(state.alt)
        assertEquals(0, state.keyHandlerFlags())
    }
}
