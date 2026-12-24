package com.mremotedroid.app

import com.mremotedroid.app.launch.NetworkScanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class NetworkScannerTest {
    @Test
    fun neighboursAreTheRestOfTheNetwork() {
        val all = NetworkScanner.neighbours("192.168.1.35")
        assertEquals(253, all.size)
        assertEquals("192.168.1.1", all.first())
        assertEquals("192.168.1.254", all.last())
        assertFalse("192.168.1.35" in all)
    }
}
