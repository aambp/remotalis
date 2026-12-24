package com.mremotedroid.app.remote.ssh

/** What a Linux server says about itself; null where it says nothing. */
data class ServerHealth(
    val uptimeSeconds: Long?,
    val cpuPercent: Int?,
    val memoryUsedKb: Long?,
    val memoryTotalKb: Long?,
    /** Real file systems, the fullest first. */
    val disks: List<Disk>,
    /** Docker containers, and system services that failed. */
    val services: List<Service>
) {
    data class Disk(val mount: String, val totalKb: Long, val freeKb: Long, val percent: Int)

    data class Service(val name: String, val running: Boolean, val kind: Kind)

    enum class Kind { DOCKER, DOCKER_SUDO, SYSTEMD }

    val isEmpty: Boolean get() = uptimeSeconds == null && cpuPercent == null && memoryTotalKb == null && disks.isEmpty()

    companion object {
        /** Only reads; needs nothing but a POSIX shell. */
        val SCRIPT = """
            PATH="${'$'}PATH:/usr/local/bin:/usr/sbin:/sbin"; LC_ALL=C; export PATH LC_ALL
            echo @@uptime; cat /proc/uptime 2>/dev/null
            echo @@stat; head -n 1 /proc/stat 2>/dev/null; sleep 1; head -n 1 /proc/stat 2>/dev/null
            echo @@mem; cat /proc/meminfo 2>/dev/null
            echo @@df; df -kP 2>/dev/null
            if docker ps >/dev/null 2>&1; then echo @@docker; docker ps -a --format '{{.Names}}|{{.State}}'
            elif sudo -n docker ps >/dev/null 2>&1; then echo @@docker-sudo; sudo -n docker ps -a --format '{{.Names}}|{{.State}}'
            fi
            echo @@systemd; systemctl list-units --type=service --state=failed --plain --no-legend --no-pager 2>/dev/null
            exit 0
        """.trimIndent()

        private val VIRTUAL = setOf("tmpfs", "devtmpfs", "overlay", "shm", "udev", "none", "efivarfs", "rootfs", "cgroup")
        private val HIDDEN = listOf("/snap", "/boot", "/run", "/dev", "/sys", "/proc", "/var/lib/docker")
        private val SAFE_NAME = Regex("[A-Za-z0-9][A-Za-z0-9_.@:-]*")
        private val SPACES = Regex("\\s+")

        fun parse(output: String): ServerHealth {
            val sections = HashMap<String, MutableList<String>>()
            var current: MutableList<String>? = null
            output.lineSequence().map { it.trimEnd('\r') }.forEach { line ->
                if (line.startsWith("@@")) current = sections.getOrPut(line.substring(2)) { ArrayList() }
                else if (line.isNotBlank()) current?.add(line)
            }
            val memory = sections["mem"].orEmpty().associate { line ->
                line.substringBefore(':') to line.substringAfter(':').trim().substringBefore(' ').toLongOrNull()
            }
            val total = memory["MemTotal"]
            // kernels before 3.14 have no MemAvailable
            val available = memory["MemAvailable"]
                ?: memory["MemFree"]?.plus(memory["Buffers"] ?: 0)?.plus(memory["Cached"] ?: 0)
            return ServerHealth(
                uptimeSeconds = sections["uptime"]?.firstOrNull()?.substringBefore('.')?.trim()?.toLongOrNull(),
                cpuPercent = cpu(sections["stat"].orEmpty()),
                memoryUsedKb = if (total != null && available != null) (total - available).coerceAtLeast(0) else null,
                memoryTotalKb = total,
                disks = disks(sections["df"].orEmpty()),
                services = containers(sections["docker"].orEmpty(), Kind.DOCKER) +
                    containers(sections["docker-sudo"].orEmpty(), Kind.DOCKER_SUDO) +
                    sections["systemd"].orEmpty().mapNotNull { line ->
                        line.trim().trimStart('●', '*').trim().split(SPACES).firstOrNull()
                            ?.takeIf { it.endsWith(".service") }
                            ?.let { Service(it, running = false, kind = Kind.SYSTEMD) }
                    }
            )
        }

        /** Busy share between two "cpu …" lines of /proc/stat. */
        private fun cpu(lines: List<String>): Int? {
            if (lines.size < 2) return null
            val (a, b) = lines.take(2).map { l -> l.trim().split(SPACES).drop(1).mapNotNull { it.toLongOrNull() } }
            if (a.size < 5 || b.size < 5) return null
            // user nice system idle iowait irq softirq steal; guest time is already in user
            val total = b.take(8).sum() - a.take(8).sum()
            val idle = (b[3] + b[4]) - (a[3] + a[4])
            return if (total <= 0) null else (100 * (total - idle) / total).toInt().coerceIn(0, 100)
        }

        private fun disks(lines: List<String>): List<Disk> = lines.mapNotNull { line ->
            val p = line.trim().split(SPACES, limit = 6)
            if (p.size < 6 || p[0] in VIRTUAL || p[0].startsWith("/dev/loop")) return@mapNotNull null
            if (HIDDEN.any { p[5] == it || p[5].startsWith("$it/") }) return@mapNotNull null
            val total = p[1].toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
            val free = p[3].toLongOrNull() ?: return@mapNotNull null
            val percent = p[4].removeSuffix("%").toIntOrNull() ?: return@mapNotNull null
            p[0] to Disk(p[5], total, free, percent)
        }.distinctBy { it.first }.map { it.second }.sortedByDescending { it.percent }

        private fun containers(lines: List<String>, kind: Kind) = lines.mapNotNull { line ->
            val name = line.substringBefore('|').trim()
            if (name.isEmpty() || '|' !in line) null
            else Service(name, line.substringAfter('|').trim() == "running", kind)
        }.sortedWith(compareBy({ it.running }, { it.name.lowercase() }))

        /** Quotes [text] as one word for a POSIX shell. */
        fun quote(text: String): String = "'" + text.replace("'", "'\\''") + "'"

        /** The command that starts [service] again; null for a name no real service has. */
        fun restartCommand(service: Service): String? {
            if (!SAFE_NAME.matches(service.name)) return null
            val name = quote(service.name)
            return when (service.kind) {
                Kind.DOCKER -> "docker restart $name"
                Kind.DOCKER_SUDO -> "sudo -n docker restart $name"
                Kind.SYSTEMD -> "systemctl --no-ask-password restart $name || sudo -n systemctl restart $name"
            }.let { "PATH=\"\$PATH:/usr/local/bin:/usr/sbin:/sbin\"; $it" }
        }

        /** The largest folders right under [mount], on the same file system. */
        fun largestCommand(mount: String): String =
            "du -xk -d 1 ${quote(mount)} 2>/dev/null | sort -rn | head -n 9"

        fun parseLargest(output: String, mount: String): List<Pair<String, Long>> = output.lineSequence().mapNotNull { line ->
            val p = line.trim().split(SPACES, limit = 2)
            val size = p.firstOrNull()?.toLongOrNull()
            if (p.size < 2 || size == null || p[1].trimEnd('/') == mount.trimEnd('/')) null else p[1] to size
        }.toList()
    }
}
