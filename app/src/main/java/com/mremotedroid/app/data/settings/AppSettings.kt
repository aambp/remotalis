package com.mremotedroid.app.data.settings

import android.content.Context

/**
 * Lightweight synchronous settings backed by SharedPreferences. Only a couple of
 * flags live here, and the launch flow needs them synchronously, so a full DataStore
 * would be overkill.
 */
class AppSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** When true, stored passwords require a biometric/device-credential unlock before use. */
    var biometricLock: Boolean
        get() = prefs.getBoolean(KEY_BIOMETRIC_LOCK, true)
        set(value) = prefs.edit().putBoolean(KEY_BIOMETRIC_LOCK, value).apply()

    /** When true, the whole app asks for a biometric/device-credential unlock when it opens. */
    var appLock: Boolean
        get() = prefs.getBoolean(KEY_APP_LOCK, false)
        set(value) = prefs.edit().putBoolean(KEY_APP_LOCK, value).apply()

    /** Whether the list checks which servers answer. */
    var showReachability: Boolean
        get() = prefs.getBoolean(KEY_REACHABILITY, true)
        set(value) = prefs.edit().putBoolean(KEY_REACHABILITY, value).apply()

    /** Name of the list's sort mode; empty = the default. */
    var sort: String
        get() = prefs.getString(KEY_SORT, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_SORT, value).apply()

    /** Whether pasted texts, saved commands and connections are recorded in the history. */
    var historyEnabled: Boolean
        get() = prefs.getBoolean(KEY_HISTORY, true)
        set(value) = prefs.edit().putBoolean(KEY_HISTORY, value).apply()

    private companion object {
        const val KEY_HISTORY = "history_enabled"
        const val KEY_BIOMETRIC_LOCK = "biometric_lock"
        const val KEY_APP_LOCK = "app_lock"
        const val KEY_REACHABILITY = "reachability"
        const val KEY_SORT = "sort"
    }
}
