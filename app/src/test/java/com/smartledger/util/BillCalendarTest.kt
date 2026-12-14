package com.smartledger.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class BillCalendarTest {

    @Test
    fun december2026StartsOnTuesdayAndHasThirtyOneDays() {
        assertEquals(31, BillCalendar.daysInMonth("2026-12"))
        assertEquals(1, BillCalendar.leadingBlanks("2026-12"))
    }

    @Test
    fun moneyStaysOnTheTransactionDayAndIncomeIsSeparate() {
        val morning = at(2026, 12, 9, 12, 0)
        val evening = at(2026, 12, 9, 18, 30)
        val nextDay = at(2026, 12, 10, 0, 5)
        val totals = BillCalendar.moneyByDay(
            listOf(
                Triple(morning, "expense", 16.0),
                Triple(evening, "income", 56.74),
                Triple(nextDay, "expense", 20.0),
                Triple(morning, "expense", 0.0),
            )
        )
        assertEquals(16.0, totals[9]!!.expense, 0.001)
        assertEquals(56.74, totals[9]!!.income, 0.001)
        assertEquals(20.0, totals[10]!!.expense, 0.001)
        assertEquals(0.0, totals[10]!!.income, 0.001)
        assertEquals(9, BillCalendar.dayOfMonth(morning))
        assertTrue(BillCalendar.canSelect("2026-12", 9, "2026-12", 9))
        assertTrue(!BillCalendar.canSelect("2026-12", 10, "2026-12", 9))
        assertTrue(BillCalendar.canSelect("2026-11", 31, "2026-12", 9))
    }

    @Test
    fun arrivedDayWithoutExpenseShowsZeroAndFutureDayStaysBlank() {
        assertEquals("0", BillCalendar.dayExpenseMark(selectable = true, expense = 0.0, formatted = "16"))
        assertEquals("", BillCalendar.dayExpenseMark(selectable = false, expense = 0.0, formatted = "16"))
        assertEquals("16", BillCalendar.dayExpenseMark(selectable = true, expense = 16.0, formatted = "16"))
    }

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long {
        val calendar = Calendar.getInstance()
        calendar.set(year, month - 1, day, hour, minute, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }
}
