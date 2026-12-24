package com.mremotedroid.app.remote.ssh

import android.content.Context
import android.util.Log
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.Session
import com.mremotedroid.app.R
import com.mremotedroid.app.data.settings.HealthStore
import com.mremotedroid.app.remote.RemoteSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Watches one SSH server while its screen is shown: runs [ServerHealth.SCRIPT] every few
 * seconds over an SSH connection of its own. Everything runs on one worker thread, in order.
 */
class HealthSession(
    context: Context,
    nodeId: String,
    title: String,
    private val target: SshTarget,
    private val jump: SshTarget?
) : RemoteSession(nodeId, title, "health:$nodeId") {

    sealed interface State {
        data object Connecting : State
        data class Ready(val health: ServerHealth, val cpu: List<Int>, val memory: List<Int>) : State
        data class Failed(val message: String) : State
    }

    private val appContext = context.applicationContext
    private val worker = Executors.newSingleThreadScheduledExecutor()
    @Volatile private var session: Session? = null
    @Volatile private var tunnel: SshTunnel? = null
    @Volatile private var closed = false
    /** Off while the screen is not visible: no polling then. */
    @Volatile var visible = false

    private val _state = MutableStateFlow<State>(State.Connecting)
    val state: StateFlow<State> = _state
    /** Name of the service being restarted, or [BUSY_DISK]. */
    private val _busy = MutableStateFlow<String?>(null)
    val busy: StateFlow<String?> = _busy
    /** One-shot result of an action. */
    val message = MutableStateFlow<String?>(null)
    /** Largest folders (path, KB) once asked for. */
    val largest = MutableStateFlow<List<Pair<String, Long>>?>(null)

    fun start() {
        worker.execute(::connect)
        worker.scheduleWithFixedDelay({ if (visible && _state.value is State.Ready) refresh() }, POLL_S, POLL_S, TimeUnit.SECONDS)
    }

    fun retry() {
        _state.value = State.Connecting
        worker.execute(::connect)
    }

    private fun connect() {
        closeConnections()
        try {
            val s = if (jump != null) {
                val t = SshTunnel(appContext, jump).also { tunnel = it }
                t.open(ask = { ask(it) })
                SshConnect.open(appContext, target, { ask(it) }, connectHost = "127.0.0.1", connectPort = t.forward(target.host, target.port))
            } else {
                SshConnect.open(appContext, target, { ask(it) })
            }
            session = s
            if (closed) return closeConnections()
            refresh()
        } catch (e: Exception) {
            Log.w(TAG, "health connection failed", e)
            _state.value = State.Failed(SshConnect.describe(appContext, e))
        }
    }

    private fun refresh() {
        try {
            val health = ServerHealth.parse(exec(ServerHealth.SCRIPT, SCRIPT_TIMEOUT_MS).second)
            if (health.isEmpty) {
                _state.value = State.Failed(appContext.getString(R.string.health_unsupported))
                return
            }
            val old = _state.value as? State.Ready
            val used = health.memoryUsedKb
            val total = health.memoryTotalKb
            val memory = if (used != null && total != null && total > 0) (100 * used / total).toInt() else null
            _state.value = State.Ready(
                health,
                (old?.cpu.orEmpty() + listOfNotNull(health.cpuPercent)).takeLast(HISTORY),
                (old?.memory.orEmpty() + listOfNotNull(memory)).takeLast(HISTORY)
            )
            health.disks.firstOrNull()?.let { HealthStore.get(appContext).put(nodeId, it.percent) }
        } catch (e: Exception) {
            if (closed) return
            Log.w(TAG, "health check failed", e)
            _state.value = State.Failed(SshConnect.describe(appContext, e))
        }
    }

    fun restart(service: ServerHealth.Service) {
        val command = ServerHealth.restartCommand(service) ?: return
        action(service.name) {
            val (status, output) = exec(command, ACTION_TIMEOUT_MS)
            message.value = if (status == 0) appContext.getString(R.string.health_restarted, service.name)
            else appContext.getString(R.string.health_restart_failed, service.name, output.trim().take(300))
            refresh()
        }
    }

    fun findLargest(mount: String) = action(BUSY_DISK) {
        largest.value = ServerHealth.parseLargest(exec(ServerHealth.largestCommand(mount), ACTION_TIMEOUT_MS).second, mount)
    }

    private fun action(name: String, block: () -> Unit) {
        if (!_busy.compareAndSet(null, name)) return
        worker.execute {
            try {
                block()
            } catch (e: Exception) {
                message.value = SshConnect.describe(appContext, e)
            } finally {
                _busy.value = null
            }
        }
    }

    /** Runs [command] in a POSIX shell; returns its exit status and output (errors if there is none). */
    private fun exec(command: String, timeoutMs: Long): Pair<Int, String> {
        val channel = (session ?: throw IOException("not connected")).openChannel("exec") as ChannelExec
        val errors = ByteArrayOutputStream()
        channel.setCommand("sh -c " + ServerHealth.quote(command))
        channel.setErrStream(errors)
        val input = channel.inputStream
        try {
            channel.connect(SshConnect.CONNECT_TIMEOUT_MS)
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            val deadline = System.nanoTime() + timeoutMs * 1_000_000
            while (true) {
                while (input.available() > 0) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    output.write(buffer, 0, n)
                    if (output.size() > MAX_OUTPUT) throw IOException("too much output")
                }
                if (channel.isClosed && input.available() <= 0) break
                if (closed) throw IOException("closed")
                if (System.nanoTime() > deadline) throw IOException(appContext.getString(R.string.health_timeout))
                Thread.sleep(40)
            }
            val text = output.toString("UTF-8").ifBlank { errors.toString("UTF-8") }
            return channel.exitStatus to text
        } finally {
            channel.disconnect()
        }
    }

    private fun closeConnections() {
        runCatching { session?.disconnect() }
        runCatching { tunnel?.close() }
        session = null
        tunnel = null
    }

    override fun disconnect() {
        closed = true
        answer(null)
        Thread { closeConnections() }.start()
        worker.shutdownNow()
    }

    companion object {
        const val BUSY_DISK = "\u0000disk"
        private const val TAG = "HealthSession"
        private const val POLL_S = 5L
        private const val HISTORY = 24
        private const val SCRIPT_TIMEOUT_MS = 20_000L
        private const val ACTION_TIMEOUT_MS = 90_000L
        private const val MAX_OUTPUT = 1 shl 20
    }
}
