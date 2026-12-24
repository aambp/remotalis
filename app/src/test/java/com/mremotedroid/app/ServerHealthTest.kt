package com.mremotedroid.app

import com.mremotedroid.app.remote.ssh.ServerHealth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerHealthTest {
    private val sample = """
        @@uptime
        3628800.12 9999.00
        @@stat
        cpu  100 0 100 800 0 0 0 0 0 0
        cpu  130 0 110 860 0 0 0 0 0 0
        @@mem
        MemTotal:        8000000 kB
        MemFree:          500000 kB
        MemAvailable:    3000000 kB
        @@df
        Filesystem     1024-blocks      Used Available Capacity Mounted on
        /dev/sda1        500000000 455000000  45000000      91% /
        tmpfs              4000000         0   4000000       0% /run
        /dev/sdb1       1000000000 100000000 900000000      10% /mnt/mes photos
        /dev/sda1        500000000 455000000  45000000      91% /var/lib/docker/btrfs
        /dev/loop3          100000    100000         0     100% /snap/core/1
        @@docker
        traccar|running
        sauvegarde|exited
        @@systemd
        ● nginx.service loaded failed failed A web server
    """.trimIndent()

    @Test
    fun readsAServer() {
        val h = ServerHealth.parse(sample)
        assertEquals(3628800L, h.uptimeSeconds)
        assertEquals(40, h.cpuPercent)
        assertEquals(5000000L, h.memoryUsedKb)
        assertEquals(listOf("/" to 91, "/mnt/mes photos" to 10), h.disks.map { it.mount to it.percent })
        assertEquals(listOf("sauvegarde" to false, "traccar" to true, "nginx.service" to false), h.services.map { it.name to it.running })
    }

    @Test
    fun otherSystemsGiveNothing() {
        assertTrue(ServerHealth.parse("@@uptime\n@@stat\n@@mem\n@@df\n@@systemd\n").isEmpty)
        assertTrue(ServerHealth.parse("sh: not found").isEmpty)
    }

    @Test
    fun namesFromTheServerCannotInjectCommands() {
        fun command(name: String) = ServerHealth.restartCommand(ServerHealth.Service(name, false, ServerHealth.Kind.DOCKER))
        assertNotNull(command("my-app_1.web"))
        listOf("a; rm -rf /", "\$(id)", "a'b", "--help", "a b", "a\nb", "").forEach { assertNull(it, command(it)) }
        assertEquals("'a'\\''b; id'", ServerHealth.quote("a'b; id"))
    }

    @Test
    fun largestFoldersLeaveOutTheTotal() {
        assertEquals(
            listOf("/var" to 300L, "/home/a b" to 200L),
            ServerHealth.parseLargest("900\t/\n300\t/var\n200\t/home/a b\n", "/")
        )
    }
}
