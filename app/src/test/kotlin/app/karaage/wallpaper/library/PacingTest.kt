package app.karaage.wallpaper.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PacingTest {
    @Test
    fun batterySaverCapsEveryRateAtThirty() {
        for (rate in listOf(30, 60, 90, 120)) assertEquals(30, Pacing.of(rate, true).rate)
    }

    @Test
    fun theChosenRateReturnsWithoutBatterySaver() {
        for (rate in listOf(30, 60, 90, 120)) assertEquals(rate, Pacing.of(rate, false).rate)
    }

    @Test
    fun usesAMatchingDisplayModeWhenThereIsOne() {
        val pacing = Pacing.of(90, false)
        assertEquals(90f, pacing.panelRate(listOf(60f, 90f, 120f)))
        assertFalse(pacing.isUneven(listOf(60f, 90f, 120f)))
    }

    @Test
    fun spreadsNinetyOverAFasterDisplay() {
        val pacing = Pacing.of(90, false)
        assertEquals(120f, pacing.panelRate(listOf(60f, 120f)))
        assertTrue(pacing.isUneven(listOf(60f, 120f)))
    }

    @Test
    fun leavesTheDisplayAloneWhenItCannotGoFaster() {
        assertEquals(0f, Pacing.of(120, false).panelRate(listOf(60f)))
        assertEquals(0f, Pacing.of(60, false).panelRate(listOf(60f, 120f)))
        assertFalse(Pacing.of(120, false).isUneven(listOf(60f)))
    }
}
