package com.mremotedroid.app.ui.health

import android.content.Context
import android.text.format.Formatter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mremotedroid.app.R
import com.mremotedroid.app.data.settings.HealthStore
import com.mremotedroid.app.remote.RemoteSessions
import com.mremotedroid.app.remote.SessionUi
import com.mremotedroid.app.remote.ssh.HealthSession
import com.mremotedroid.app.remote.ssh.ServerHealth
import com.mremotedroid.app.remote.ssh.SshTarget
import com.mremotedroid.app.ui.theme.ScreenHeader

/** Keeps the connection across rotation; the login is handed over in memory by [token]. */
class HealthViewModel(context: Context, token: String?) : ViewModel() {
    /** Null after Android restored the app: the login is gone, so the screen closes. */
    val session: HealthSession? = RemoteSessions.takePending(token)?.let { (node, login) ->
        val title = node.name.ifBlank { node.hostname }
        HealthSession(
            context, node.id, title,
            SshTarget(
                title, node.hostname, if (node.port in 1..65535) node.port else 22,
                login.username, login.password?.ifEmpty { null }, login.privateKey
            ),
            login.tunnel
        ).also { it.start() }
    }

    override fun onCleared() {
        session?.disconnect()
    }

    class Factory(private val context: Context, private val token: String?) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            HealthViewModel(context.applicationContext, token) as T
    }
}

@Composable
fun HealthScreen(vm: HealthViewModel, onBack: () -> Unit) {
    val session = vm.session
    if (session == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val activity = LocalContext.current as? FragmentActivity
    val state by session.state.collectAsStateWithLifecycle()
    val busy by session.busy.collectAsStateWithLifecycle()
    val message by session.message.collectAsStateWithLifecycle()
    val largest by session.largest.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf<ServerHealth.Service?>(null) }

    LifecycleResumeEffect(session) {
        session.visible = true
        onPauseOrDispose { session.visible = false }
    }
    LaunchedEffect(session) {
        var dialog: android.app.AlertDialog? = null
        try {
            session.prompt.collect { dialog = if (activity != null) SessionUi.showPrompt(activity, session, it, dialog) else null }
        } finally {
            dialog?.dismiss()
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val uptime = (state as? HealthSession.State.Ready)?.health?.uptimeSeconds
        ScreenHeader(session.title, uptime?.let { uptimeText(it) }.orEmpty(), onBack)
        when (val s = state) {
            HealthSession.State.Connecting -> Centered {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.health_connecting))
            }
            is HealthSession.State.Failed -> Centered {
                Text(s.message, textAlign = TextAlign.Center)
                Spacer(Modifier.height(20.dp))
                Button(onClick = session::retry) { Text(stringResource(R.string.health_retry)) }
            }
            is HealthSession.State.Ready -> Details(s, busy, onLargest = session::findLargest, onRestart = { confirm = it })
        }
    }

    confirm?.let { service ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(if (service.running) R.string.health_restart_title else R.string.health_start_title, service.name)) },
            text = { Text(stringResource(R.string.health_restart_text, session.title)) },
            confirmButton = {
                TextButton(onClick = { session.restart(service); confirm = null }) {
                    Text(stringResource(if (service.running) R.string.health_restart else R.string.health_start))
                }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.action_cancel)) } }
        )
    }
    message?.let { text ->
        AlertDialog(
            onDismissRequest = { session.message.value = null },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { session.message.value = null }) { Text(stringResource(R.string.action_ok)) } }
        )
    }
    largest?.let { list ->
        AlertDialog(
            onDismissRequest = { session.largest.value = null },
            title = { Text(stringResource(R.string.health_largest)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (list.isEmpty()) Text(stringResource(R.string.health_largest_none))
                    list.forEach { (path, kb) ->
                        Row {
                            Text(path, Modifier.weight(1f))
                            Spacer(Modifier.width(12.dp))
                            Text(sizeText(kb), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { session.largest.value = null }) { Text(stringResource(R.string.action_ok)) } }
        )
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) { content() }
}

@Composable
private fun Details(
    state: HealthSession.State.Ready,
    busy: String?,
    onLargest: (String) -> Unit,
    onRestart: (ServerHealth.Service) -> Unit
) {
    val health = state.health
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp + bottom),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        health.disks.firstOrNull()?.let { disk ->
            item(key = "disk") { MainDisk(disk, busy == HealthSession.BUSY_DISK, busy == null) { onLargest(disk.mount) } }
        }
        if (health.cpuPercent != null || health.memoryUsedKb != null) item(key = "load") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                health.cpuPercent?.let {
                    Metric(stringResource(R.string.health_cpu), "$it %", state.cpu, MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                }
                health.memoryUsedKb?.let {
                    Metric(stringResource(R.string.health_memory), sizeText(it), state.memory, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                }
            }
        }
        if (health.disks.size > 1) item(key = "disks") {
            Card {
                Text(stringResource(R.string.health_other_disks), style = MaterialTheme.typography.titleMedium)
                health.disks.drop(1).forEach { d ->
                    Row(Modifier.padding(top = 12.dp)) {
                        Text(d.mount, Modifier.weight(1f))
                        Text("${d.percent} %", style = MaterialTheme.typography.labelLarge)
                    }
                    Spacer(Modifier.height(6.dp))
                    Bar(d.percent, MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.surfaceVariant, 6)
                }
            }
        }
        if (health.services.isNotEmpty()) {
            item(key = "services") { Text(stringResource(R.string.health_services), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 4.dp, top = 8.dp)) }
            itemsIndexed(health.services, key = { _, s -> "${s.kind}/${s.name}" }) { _, service ->
                ServiceRow(service, busy == service.name, busy == null) { onRestart(service) }
            }
        }
    }
}

@Composable
private fun Card(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surfaceContainerLowest, content: @Composable () -> Unit) =
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = color) {
        Column(Modifier.padding(18.dp)) { content() }
    }

@Composable
private fun MainDisk(disk: ServerHealth.Disk, searching: Boolean, enabled: Boolean, onLargest: () -> Unit) {
    val warn = disk.percent >= HealthStore.WARN_PERCENT
    val colors = MaterialTheme.colorScheme
    val ink = if (warn) colors.onTertiaryContainer else colors.onSurface
    Card(color = if (warn) colors.tertiaryContainer else colors.surfaceContainerLowest) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.health_disk, disk.mount), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = ink)
            Text(stringResource(R.string.health_disk_free, sizeText(disk.freeKb), sizeText(disk.totalKb)), style = MaterialTheme.typography.bodySmall, color = ink)
        }
        Text("${disk.percent} %", style = MaterialTheme.typography.displayMedium, color = ink)
        Spacer(Modifier.height(8.dp))
        Bar(disk.percent, if (warn) colors.tertiary else colors.secondary, ink.copy(alpha = 0.14f), 14)
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onLargest,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
            shape = RoundedCornerShape(17.dp),
            colors = if (warn) ButtonDefaults.buttonColors(containerColor = colors.tertiary, contentColor = colors.onTertiary) else ButtonDefaults.buttonColors()
        ) { Text(stringResource(if (searching) R.string.health_searching else R.string.health_find_largest)) }
    }
}

@Composable
private fun Bar(percent: Int, color: Color, track: Color, height: Int) {
    val filled by animateFloatAsState(percent.coerceIn(0, 100) / 100f, label = "bar")
    Box(Modifier.fillMaxWidth().height(height.dp).clip(CircleShape).background(track)) {
        Box(Modifier.fillMaxWidth(filled).fillMaxHeight().clip(CircleShape).background(color))
    }
}

@Composable
private fun Metric(label: String, value: String, history: List<Int>, color: Color, modifier: Modifier) =
    Surface(modifier, shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(8.dp))
            Canvas(Modifier.fillMaxWidth().height(34.dp)) {
                if (history.size < 2) return@Canvas
                val path = Path()
                history.forEachIndexed { i, v ->
                    val p = Offset(size.width * i / (history.size - 1), size.height * (1 - v / 100f))
                    if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                }
                drawPath(path, color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }

@Composable
private fun ServiceRow(service: ServerHealth.Service, working: Boolean, enabled: Boolean, onRestart: () -> Unit) =
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(service.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(if (service.running) R.string.health_running else R.string.health_stopped),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (service.running) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                )
            }
            if (working) CircularProgressIndicator(Modifier.padding(end = 12.dp).size(24.dp))
            else if (ServerHealth.restartCommand(service) != null) FilledTonalButton(
                onClick = onRestart,
                enabled = enabled,
                shape = RoundedCornerShape(15.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = if (service.running) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primary,
                    contentColor = if (service.running) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary
                )
            ) { Text(stringResource(if (service.running) R.string.health_restart else R.string.health_start)) }
        }
    }

@Composable
private fun sizeText(kb: Long): String = Formatter.formatShortFileSize(LocalContext.current, kb * 1024)

@Composable
private fun uptimeText(seconds: Long): String {
    val days = (seconds / 86_400).toInt()
    val hours = (seconds / 3600).toInt()
    return if (hours == 0) stringResource(R.string.health_up_now) else if (days > 0) stringResource(R.string.health_up_days, days) else stringResource(R.string.health_up_hours, hours)
}
