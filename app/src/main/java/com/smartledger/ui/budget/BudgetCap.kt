package com.smartledger.ui.budget

import com.smartledger.util.CurrencyUtil

/**
 * 已填写的分类预算合计不能超过本月总预算。未填写的分类不计入。
 */
object BudgetCap {

    /** 花超时返回「超出 ¥…」，没超返回「剩余 ¥…」。预算为 0 且已有支出也算超出。 */
    fun balanceText(budget: Double, spent: Double): String {
        val delta = CurrencyUtil.toCents(budget) - CurrencyUtil.toCents(spent)
        val amount = CurrencyUtil.format(kotlin.math.abs(delta) / 100.0)
        return if (delta < 0) "超出 ¥$amount" else "剩余 ¥$amount"
    }

    fun exceeds(total: Double, categoryAmounts: List<Double>): Boolean {
        val sumCents = categoryAmounts.sumOf { CurrencyUtil.toCents(it) }
        return sumCents > CurrencyUtil.toCents(total)
    }

    fun exceedsAfterReplacing(
        total: Double,
        existing: List<Pair<Long, Double>>,
        categoryId: Long,
        newAmount: Double
    ): Boolean {
        val others = existing.filter { it.first != categoryId }.map { it.second }
        return exceeds(total, others + newAmount)
    }
}
