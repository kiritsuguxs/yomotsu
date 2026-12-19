package eu.kanade.enhance

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ImageBudgetTest {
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
