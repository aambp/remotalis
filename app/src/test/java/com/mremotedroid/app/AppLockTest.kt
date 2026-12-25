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
}
