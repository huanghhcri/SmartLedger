package com.smartledger.service

import android.content.Context
import android.provider.Settings

object FloatBallPrefs {
    private const val PREFS = "smart_ledger"
    const val KEY_ENABLED = "float_ball_enabled"
    const val KEY_SIZE_DP = "float_ball_size_dp"
    const val KEY_EDGE = "float_ball_edge"
    const val KEY_Y = "float_ball_y"

    fun isEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
    }

    fun sizeDp(context: Context): Int {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_SIZE_DP, FloatBallLayout.DEFAULT_SIZE_DP)
        return FloatBallLayout.clampSizeDp(raw)
    }

    fun setSizeDp(context: Context, size: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_SIZE_DP, FloatBallLayout.clampSizeDp(size))
            .apply()
    }

    fun edge(context: Context): String {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_EDGE, "right") ?: "right"
    }

    fun setEdge(context: Context, edge: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_EDGE, edge)
            .apply()
    }

    fun yFraction(context: Context): Float {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getFloat(KEY_Y, 0.45f)
            .coerceIn(0.12f, 0.82f)
    }

    fun setYFraction(context: Context, fraction: Float) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_Y, fraction.coerceIn(0.12f, 0.82f))
            .apply()
    }

    fun canDraw(context: Context): Boolean = Settings.canDrawOverlays(context)
}
