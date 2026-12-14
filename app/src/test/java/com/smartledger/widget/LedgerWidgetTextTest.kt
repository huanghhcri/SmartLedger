package com.smartledger.widget

import org.junit.Assert.assertEquals
import org.junit.Test

class LedgerWidgetTextTest {
    @Test
    fun todayLineKeepsTwoDecimals() {
        assertEquals("今日支出 ¥12.50", LedgerWidgetText.todayLine(12.5))
        assertEquals("今日支出 ¥0.00", LedgerWidgetText.todayLine(0.0))
    }

    @Test
    fun budgetLineUsesTheMonthLimit() {
        assertEquals("未设预算", LedgerWidgetText.budgetLine(null, 80.0))
        assertEquals("本月剩余 ¥90", LedgerWidgetText.budgetLine(100.0, 10.0))
    }

    @Test
    fun overBudgetStaysANegativeRemainder() {
        assertEquals("本月剩余 ¥-20", LedgerWidgetText.budgetLine(30.0, 50.0))
    }
}
