package com.example.eightballai.aiming

import android.content.Context

object GroupSelection {
    const val SOLIDS = "solids"
    const val STRIPES = "stripes"
    const val UNKNOWN = "unknown"

    private const val PREFS = "pool_ai_settings"
    private const val KEY = "player_group"
    private const val KEY_CLEARED = "player_group_cleared"

    fun get(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, UNKNOWN) ?: UNKNOWN

    fun isCleared(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_CLEARED, false)

    fun setCleared(context: Context, cleared: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_CLEARED, cleared).apply()
    }

    fun set(context: Context, value: String) {
        val safe = if (value == SOLIDS || value == STRIPES) value else UNKNOWN
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, safe).apply()
    }
}
