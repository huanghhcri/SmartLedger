package com.smartledger.ui.budget

import com.smartledger.data.db.entity.Category

/**
 * 预算页里支出分类的显示顺序。只影响预算列表，不改分类管理里的 sortOrder。
 */
object BudgetOrder {

    fun sort(categories: List<Category>, order: List<Long>): List<Category> {
        val expense = categories.filter { it.type == "expense" }
        if (order.isEmpty()) {
            return expense.sortedWith(compareBy({ it.sortOrder }, { it.id }))
        }
        val rank = order.withIndex().associate { it.value to it.index }
        return expense.sortedWith(
            compareBy({ rank[it.id] ?: Int.MAX_VALUE }, { it.sortOrder }, { it.id })
        )
    }

    /** 上移或下移。到顶或到底时返回 null，表示顺序不变。 */
    fun move(ids: List<Long>, id: Long, up: Boolean): List<Long>? {
        val index = ids.indexOf(id)
        if (index < 0) return null
        val target = if (up) index - 1 else index + 1
        if (target !in ids.indices) return null
        val next = ids.toMutableList()
        val item = next.removeAt(index)
        next.add(target, item)
        return next
    }
}
