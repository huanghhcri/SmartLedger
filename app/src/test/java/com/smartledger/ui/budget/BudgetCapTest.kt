package com.smartledger.ui.budget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BudgetCapTest {

    @Test
    fun sumMayEqualTotalButNotExceedIt() {
        val existing = listOf(1L to 800.0, 2L to 700.0)
        assertFalse(BudgetCap.exceedsAfterReplacing(2000.0, existing, 3L, 500.0))
        assertTrue(BudgetCap.exceedsAfterReplacing(2000.0, existing, 3L, 500.01))
    }

    @Test
    fun replacingOneCategoryUsesTheNewAmount() {
        val existing = listOf(1L to 1500.0, 2L to 400.0)
        assertFalse(BudgetCap.exceedsAfterReplacing(2000.0, existing, 1L, 1600.0))
        assertTrue(BudgetCap.exceedsAfterReplacing(2000.0, existing, 2L, 600.0))
    }

    @Test
    fun overspendIsLabeledWithoutChangingTheBudget() {
        assertEquals("剩余 ¥500", BudgetCap.balanceText(2000.0, 1500.0))
        assertEquals("剩余 ¥0", BudgetCap.balanceText(2000.0, 2000.0))
        assertEquals("超出 ¥326.50", BudgetCap.balanceText(2000.0, 2326.50))
        assertEquals("超出 ¥40", BudgetCap.balanceText(0.0, 40.0))
    }

    @Test
    fun loweringTotalBelowExistingSumIsRejected() {
        assertTrue(BudgetCap.exceeds(1500.0, listOf(800.0, 900.0)))
        assertFalse(BudgetCap.exceeds(1700.0, listOf(800.0, 900.0)))
    }
}
