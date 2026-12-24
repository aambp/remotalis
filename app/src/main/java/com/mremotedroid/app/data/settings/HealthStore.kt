package com.mremotedroid.app.data.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** The fullest disk of each server at its last health check, for the warning in the list. */
class HealthStore private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("health", Context.MODE_PRIVATE)
    private val _disks = MutableStateFlow(prefs.all.mapNotNull { (k, v) -> (v as? Int)?.let { k to it } }.toMap())
    val disks: StateFlow<Map<String, Int>> = _disks

    fun put(nodeId: String, percent: Int) {
        if (_disks.value[nodeId] == percent) return
        prefs.edit().putInt(nodeId, percent).apply()
        synchronized(this) { _disks.value = _disks.value + (nodeId to percent) }
    }

    companion object {
        const val WARN_PERCENT = 90
        @Volatile private var instance: HealthStore? = null

        fun get(context: Context): HealthStore =
            instance ?: synchronized(this) { instance ?: HealthStore(context).also { instance = it } }
    }
}
