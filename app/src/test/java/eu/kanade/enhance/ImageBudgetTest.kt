package eu.kanade.enhance

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ImageBudgetTest {
    @Test
    fun automaticCunetUsesCpuAndExplicitChoicesRemainAvailable() {
        assertFalse(startsWithGpu(1, 0))
        assertTrue(startsWithGpu(1, 1))
        assertTrue(startsWithGpu(2, 0))
        assertFalse(startsWithGpu(2, 2))
    }

    @Test
    fun rejectsBlackOutputWithColouredSpecklesOnLightAndDimPages() {
        val broken = IntArray(4096) { if (it % 89 == 0) 0xff87b8 else 0 }
        for (colour in listOf(0xffffff, 0x202020, 0x696969)) {
            assertFalse(plausibleRestoration(IntArray(4096) { colour }, 64, 0, 0, broken, 64, 64))
        }
    }

    @Test
    fun acceptsDarkArtAndIgnoresTileMargins() {
        val padded = IntArray(12) { 0xffffff }
        padded[5] = 0x000000
        padded[6] = 0x101010
        assertTrue(plausibleRestoration(padded, 4, 1, 1, intArrayOf(1,0x121212), 2, 1))
        assertTrue(plausibleRestoration(IntArray(64), 8, 0, 0, IntArray(64), 8, 8))
    }

    @Test
    fun rejectsInvertedDetailsEvenWhenBrightnessMatches() {
        val input = IntArray(64) { if (it % 2 == 0) 0xffffff else 0 }
        val inverted = input.reversedArray()
        assertFalse(plausibleRestoration(input, 8, 0, 0, inverted, 8, 8))
    }

    @Test
    fun accountsForBothBitmaps() {
        assertTrue(fitsImageBudget(100, 100, 1, 80000))
        assertFalse(fitsImageBudget(100, 100, 1, 79999))
        assertTrue(fitsImageBudget(100, 100, 2, 200000))
        assertFalse(fitsImageBudget(100, 100, 2, 199999))
    }

    @Test
    fun rejectsOversizedAndInvalidPagesBeforeAllocation() {
        assertFalse(fitsImageBudget(720, 40000, 2, Long.MAX_VALUE))
        assertFalse(fitsImageBudget(Int.MAX_VALUE, Int.MAX_VALUE, 1, Long.MAX_VALUE))
        assertFalse(fitsImageBudget(-1, 540, 1, Long.MAX_VALUE))
        assertFalse(fitsImageBudget(720, 1280, 3, Long.MAX_VALUE))
        assertTrue(fitsImageBudget(720, 12800, 2, 192L shl 20))
    }
}
