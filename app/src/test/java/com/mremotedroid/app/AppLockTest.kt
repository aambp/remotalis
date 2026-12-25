package com.mremotedroid.app

import com.mremotedroid.app.security.AppLock
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockTest {
    @Test
    fun relocksOnlyAfterTheGracePeriod() {
        val stopped = 1_000L
        assertFalse(AppLock.shouldRelock(stopped, stopped + AppLock.GRACE_MS - 1))
        assertTrue(AppLock.shouldRelock(stopped, stopped + AppLock.GRACE_MS))
        assertTrue(AppLock.shouldRelock(stopped, stopped + 10 * AppLock.GRACE_MS))
    }

    @Test
    fun recentAppUnlockCoversPasswordsForAWhile() {
        AppLock.unlock(nowMs = 10_000L)
        assertTrue(AppLock.unlockedRecently(10_000L + AppLock.UNLOCK_WINDOW_MS - 1))
        assertFalse(AppLock.unlockedRecently(10_000L + AppLock.UNLOCK_WINDOW_MS))
    }
}
