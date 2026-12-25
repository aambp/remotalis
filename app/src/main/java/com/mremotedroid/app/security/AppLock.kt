package com.mremotedroid.app.security

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Locks the whole app when it opens, and again after a pause in the background.
 * The state lives in memory only: a process restarted by Android starts locked again
 * when the lock is on, and a screen rotation keeps the current state.
 */
object AppLock {

    /** How long the app may stay in the background before it locks again. */
    const val GRACE_MS = 30_000L

    /** After an app unlock, stored passwords need no second prompt for this long. */
    const val UNLOCK_WINDOW_MS = 5 * 60_000L

    private var started = false
    private var stoppedAt: Long? = null
    private var unlockedAt: Long? = null

    /** True while the lock screen must be shown instead of the app. */
    var locked by mutableStateOf(false)
        private set

    /** Called when the main screen is created: a cold start locks when the lock is on. */
    fun start(enabled: Boolean) {
        if (started) return
        started = true
        locked = enabled
    }

    /** Called when the main screen stops, with a clock that keeps running in deep sleep. */
    fun onStopped(nowMs: Long) {
        stoppedAt = nowMs
    }

    /** Called when the main screen starts again: locks when it was away long enough. */
    fun onStarted(enabled: Boolean, nowMs: Long) {
        val since = stoppedAt
        stoppedAt = null
        if (enabled && since != null && shouldRelock(since, nowMs)) locked = true
    }

    fun unlock(nowMs: Long) {
        locked = false
        unlockedAt = nowMs
    }

    /** True when the app was unlocked recently, so a stored password can be used without a new prompt. */
    fun unlockedRecently(nowMs: Long): Boolean {
        val at = unlockedAt ?: return false
        return nowMs - at in 0 until UNLOCK_WINDOW_MS
    }

    internal fun shouldRelock(stoppedAtMs: Long, nowMs: Long): Boolean =
        nowMs - stoppedAtMs >= GRACE_MS
}
