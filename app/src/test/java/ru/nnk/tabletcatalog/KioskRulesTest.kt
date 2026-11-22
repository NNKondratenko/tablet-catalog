package ru.nnk.tabletcatalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.nnk.tabletcatalog.content.plural
import ru.nnk.tabletcatalog.kiosk.KioskRules
import ru.nnk.tabletcatalog.kiosk.PinGate

class KioskRulesTest {

    @Test fun `pin is 4 to 8 digits`() {
        assertTrue(KioskRules.isValidPin("1234"))
        assertTrue(KioskRules.isValidPin("12345678"))
        assertFalse(KioskRules.isValidPin("123"))
        assertFalse(KioskRules.isValidPin("123456789"))
        assertFalse(KioskRules.isValidPin("12a4"))
    }

    @Test fun `idle timer returns home only when there is something to reset`() {
        assertTrue(KioskRules.idleExpired(nowMs = 130_000, lastTouchMs = 10_000, idleSeconds = 120, nothingToReset = false))
        assertFalse(KioskRules.idleExpired(nowMs = 129_999, lastTouchMs = 10_000, idleSeconds = 120, nothingToReset = false))
        assertFalse(KioskRules.idleExpired(nowMs = 999_000, lastTouchMs = 10_000, idleSeconds = 120, nothingToReset = true))
    }

    @Test fun `idle labels`() {
        assertEquals("30 с", KioskRules.idleLabel(30))
        assertEquals("2 мин", KioskRules.idleLabel(120))
        assertEquals("1 мин 30 с", KioskRules.idleLabel(90))
    }

    @Test fun `pin gate locks after five wrong attempts and opens again later`() {
        var now = 0L
        val gate = PinGate({ now })
        assertEquals(PinGate.Outcome.Wrong(4), gate.check("0000", "1234"))
        repeat(3) { gate.check("0000", "1234") }
        assertEquals(PinGate.Outcome.Locked(60), gate.check("0000", "1234"))
        // Even the right PIN waits out the lock.
        now = 30_000
        assertEquals(PinGate.Outcome.Locked(30), gate.check("1234", "1234"))
        now = 60_000
        assertEquals(PinGate.Outcome.Accepted, gate.check("1234", "1234"))
    }

    @Test fun `a right pin resets the count of wrong ones`() {
        val gate = PinGate({ 0L })
        repeat(4) { gate.check("0000", "1234") }
        assertEquals(PinGate.Outcome.Accepted, gate.check("1234", "1234"))
        assertEquals(PinGate.Outcome.Wrong(4), gate.check("0000", "1234"))
    }

    @Test fun `russian plurals`() {
        assertEquals("1 модель", plural(1, "модель", "модели", "моделей"))
        assertEquals("3 модели", plural(3, "модель", "модели", "моделей"))
        assertEquals("5 моделей", plural(5, "модель", "модели", "моделей"))
        assertEquals("11 моделей", plural(11, "модель", "модели", "моделей"))
        assertEquals("21 модель", plural(21, "модель", "модели", "моделей"))
    }
}
