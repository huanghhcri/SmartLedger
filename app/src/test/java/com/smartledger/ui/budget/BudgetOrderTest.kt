package com.smartledger.ui.budget

import com.smartledger.data.db.entity.Category
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BudgetOrderTest {

    @Test
    fun sortUsesSavedOrderAndAppendsNewCategories() {
        val categories = listOf(
            category(1, "餐饮", 0),
            category(2, "交通", 1),
            category(3, "购物", 2),
            category(9, "工资", 0, "income")
        )
        val sorted = BudgetOrder.sort(categories, listOf(3, 1))
        assertEquals(listOf(3L, 1L, 2L), sorted.map { it.id })
    }

    @Test
    fun moveSwapsNeighborAndStopsAtEnds() {
        assertEquals(listOf(2L, 1L, 3L), BudgetOrder.move(listOf(1, 2, 3), 1, up = false))
        assertNull(BudgetOrder.move(listOf(1, 2, 3), 1, up = true))
        assertNull(BudgetOrder.move(listOf(1, 2, 3), 3, up = false))
    }

    private fun category(id: Long, name: String, order: Int, type: String = "expense") = Category(
        id = id,
        name = name,
        icon = "MoreHoriz",
        color = 0xFF607D8B,
        type = type,
        sortOrder = order
    )
}
