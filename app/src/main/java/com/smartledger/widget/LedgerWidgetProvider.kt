package com.smartledger.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews
import android.widget.Toast
import com.smartledger.MainActivity
import com.smartledger.R
import com.smartledger.data.db.AppDatabase
import com.smartledger.util.DateUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class LedgerWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                update(context, manager, ids)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val PREFS = "smart_ledger"
        private const val KEY = "home_widget_enabled"

        fun isEnabled(context: Context): Boolean {
            return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)
        }

        fun setEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY, enabled)
                .apply()
            refresh(context)
        }

        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, LedgerWidgetProvider::class.java))
            if (ids.isEmpty()) return
            CoroutineScope(Dispatchers.IO).launch {
                update(context.applicationContext, manager, ids)
            }
        }

        fun requestPin(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                tellManual(context)
                return
            }
            val manager = AppWidgetManager.getInstance(context)
            val provider = ComponentName(context, LedgerWidgetProvider::class.java)
            if (!manager.isRequestPinAppWidgetSupported) {
                tellManual(context)
                return
            }
            manager.requestPinAppWidget(provider, null, null)
        }

        private fun tellManual(context: Context) {
            Toast.makeText(context, "请在桌面长按，添加「智能记账」", Toast.LENGTH_LONG).show()
        }

        private suspend fun update(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val enabled = isEnabled(context)
            val today: String
            val budget: String
            if (!enabled) {
                today = LedgerWidgetText.OFF
                budget = "到设置里打开"
            } else {
                val db = AppDatabase.getInstance(context)
                val dao = db.transactionDao()
                val month = DateUtil.getCurrentYearMonth()
                val todayExpense = dao.getByTimeRangeOnce(
                    DateUtil.getTodayStartTime(),
                    DateUtil.getTodayEndTime()
                ).filter { it.type == "expense" }.sumOf { it.amount }
                val monthExpense = dao.getByTimeRangeOnce(
                    DateUtil.getMonthStartTime(month),
                    DateUtil.getMonthEndTime(month)
                ).filter { it.type == "expense" }.sumOf { it.amount }
                val limit = db.budgetDao().getBudgetByMonth(month)?.totalExpenseLimit
                today = LedgerWidgetText.todayLine(todayExpense)
                budget = LedgerWidgetText.budgetLine(limit, monthExpense)
            }
            val open = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            ids.forEach { id ->
                val views = RemoteViews(context.packageName, R.layout.ledger_widget)
                views.setTextViewText(R.id.widget_today, today)
                views.setTextViewText(R.id.widget_budget, budget)
                views.setOnClickPendingIntent(R.id.widget_root, open)
                manager.updateAppWidget(id, views)
            }
        }
    }
}
