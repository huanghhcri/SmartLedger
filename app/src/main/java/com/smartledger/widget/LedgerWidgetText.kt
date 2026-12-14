package com.smartledger.widget

import java.util.Locale

/**
 * 桌面小组件上的两行字。开关关掉时不显示金额。
 */
object LedgerWidgetText {
    const val OFF = "未开启"

    fun todayLine(expense: Double): String = "今日支出 ¥${"%.2f".format(Locale.US, expense)}"

    fun budgetLine(limit: Double?, monthExpense: Double): String {
        if (limit == null) return "未设预算"
        return "本月剩余 ¥${"%.0f".format(Locale.US, limit - monthExpense)}"
    }
}
