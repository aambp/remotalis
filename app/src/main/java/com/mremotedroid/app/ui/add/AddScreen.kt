package com.mremotedroid.app.ui.add

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.mremotedroid.app.R
import com.mremotedroid.app.data.db.NodeEntity
import com.mremotedroid.app.data.model.Protocol
import com.mremotedroid.app.data.repo.ConnectionRepository
import com.mremotedroid.app.launch.NetworkScanner
import com.mremotedroid.app.ui.theme.ScreenHeader
import com.mremotedroid.app.ui.tree.TreeViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

class AddViewModel(private val repo: ConnectionRepository) : ViewModel() {
    data class Scan(val running: Boolean, val noNetwork: Boolean = false, val found: List<NetworkScanner.Found> = emptyList())

    private val _scan = MutableStateFlow(Scan(running = true))
    val scan: StateFlow<Scan> = _scan

    /** "host:port" of the connections already in the list. */
    val known: StateFlow<Set<String>> = repo.observeAll()
        .map { nodes -> nodes.mapTo(HashSet()) { "${it.hostname.lowercase()}:${it.port}" } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    init {
        scan()
    }

    fun scan() = viewModelScope.launch {
        val address = NetworkScanner.localAddress()
        if (address == null) {
            _scan.value = Scan(running = false, noNetwork = true)
            return@launch
        }
        _scan.value = Scan(running = true)
        NetworkScanner.scan(address).collect { f ->
            _scan.value = _scan.value.copy(
                found = (_scan.value.found + f).sortedWith(compareBy({ it.host.substringAfterLast('.').toInt() }, { it.port }))
            )
        }
        _scan.value = _scan.value.copy(running = false)
    }

    fun add(found: NetworkScanner.Found) = viewModelScope.launch {
        repo.addAll(
            listOf(
                NodeEntity(
                    id = UUID.randomUUID().toString(), parentId = null, nodeType = NodeEntity.TYPE_CONNECTION,
                    name = found.name, protocol = found.protocol.name, hostname = found.host, port = found.port
                )
            )
        )
    }

    class Factory(private val repo: ConnectionRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = AddViewModel(repo) as T
    }
}

@Composable
fun AddScreen(vm: AddViewModel, tree: TreeViewModel, onManual: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val scan by vm.scan.collectAsStateWithLifecycle()
    val known by vm.known.collectAsStateWithLifecycle()
    // the list shows the result, and asks for the file password when there is one
    val openDocuments = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            tree.importFiles(context.contentResolver, uris)
            onBack()
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        ScreenHeader(stringResource(R.string.add_title), stringResource(if (scan.running) R.string.add_scanning else R.string.add_on_wifi), onBack)
        val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp + bottom),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(scan.found, key = { "${it.host}:${it.port}" }) { f ->
                FoundRow(f, "${f.host}:${f.port}" in known, Modifier.animateItem()) { vm.add(f) }
            }
            item(key = "status") {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.Center, Alignment.CenterVertically) {
                    if (scan.running) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 3.dp)
                    } else {
                        if (scan.noNetwork) Text(stringResource(R.string.add_no_wifi), Modifier.weight(1f))
                        else if (scan.found.isEmpty()) Text(stringResource(R.string.add_none), Modifier.weight(1f))
                        TextButton(onClick = { vm.scan() }) { Text(stringResource(R.string.add_again)) }
                    }
                }
            }
            if (!scan.running && !scan.noNetwork && scan.found.none { it.protocol == Protocol.RDP }) item(key = "windows") {
                Text(
                    stringResource(R.string.add_windows_hint), Modifier.padding(horizontal = 4.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            item(key = "other") { Text(stringResource(R.string.add_other), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 4.dp)) }
            item(key = "manual") { Choice(R.string.add_manual, R.string.add_manual_hint, onManual) }
            item(key = "import") { Choice(R.string.add_import, R.string.add_import_hint) { openDocuments.launch(arrayOf("*/*")) } }
        }
    }
}

@Composable
private fun FoundRow(found: NetworkScanner.Found, added: Boolean, modifier: Modifier, onAdd: () -> Unit) =
    Surface(modifier, shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(found.name, style = MaterialTheme.typography.titleMedium)
                val kind = when (found.protocol) {
                    Protocol.SSH -> R.string.kind_ssh
                    Protocol.RDP -> R.string.kind_rdp
                    Protocol.VNC -> R.string.kind_vnc
                }
                Text(
                    "${stringResource(kind)} · ${found.host}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(10.dp))
            FilledTonalButton(onClick = onAdd, enabled = !added, shape = RoundedCornerShape(15.dp)) {
                Text(stringResource(if (added) R.string.add_done else R.string.add_action))
            }
        }
    }

@Composable
private fun Choice(title: Int, hint: Int, onClick: () -> Unit) =
    Surface(onClick = onClick, shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
