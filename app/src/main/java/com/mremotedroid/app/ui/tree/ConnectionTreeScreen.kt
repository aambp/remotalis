package com.mremotedroid.app.ui.tree

import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Settings
import com.mremotedroid.app.data.repo.TreeRow
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.DocumentsContract
import com.mremotedroid.app.R
import androidx.compose.ui.res.stringResource
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.automirrored.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.RadioButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import com.freerdp.freerdpcore.application.GlobalApp
import com.mremotedroid.app.data.settings.HealthStore
import com.mremotedroid.app.data.settings.Snippet
import com.mremotedroid.app.data.settings.SnippetStore
import com.mremotedroid.app.remote.RemoteSessions
import com.mremotedroid.app.remote.ssh.SshSession
import com.mremotedroid.app.ui.theme.SquareButton
import kotlinx.coroutines.delay
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mremotedroid.app.data.db.NodeEntity
import com.mremotedroid.app.data.model.Protocol
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.mremotedroid.app.data.db.CredentialEntity
import com.mremotedroid.app.data.repo.ResolvedLogin
import com.mremotedroid.app.launch.ActiveSessions
import com.mremotedroid.app.launch.ConnectionShortcuts
import com.mremotedroid.app.launch.SharedFiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import com.mremotedroid.app.launch.EmbeddedRdpLauncher
import com.mremotedroid.app.security.BiometricGate
import com.mremotedroid.app.data.importer.MRemoteNgCrypto
import com.mremotedroid.app.launch.RdpTunnelStart
import com.mremotedroid.app.remote.SessionUi
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.semantics.contentDescription

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionTreeScreen(
    vm: TreeViewModel,
    onAdd: () -> Unit,
    onHealth: (token: String) -> Unit,
    onAddConnection: (parentId: String?) -> Unit,
    onEditConnection: (nodeId: String) -> Unit,
    onCredentials: () -> Unit,
    onSnippets: () -> Unit,
    onSettings: () -> Unit,
    onAbout: () -> Unit,
    incomingIntent: MutableStateFlow<Intent?>
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val activity = context as? FragmentActivity
    val rows by vm.rows.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()
    val openSessions by ActiveSessions.nodeIds.collectAsStateWithLifecycle()
    val all by vm.all.collectAsStateWithLifecycle()
    val snippets by remember { SnippetStore.get(context).snippets }.collectAsStateWithLifecycle()
    val disks by remember { HealthStore.get(context).disks }.collectAsStateWithLifecycle()
    val credentials by vm.credentials.collectAsStateWithLifecycle()
    val pendingConfCons by vm.pendingConfCons.collectAsStateWithLifecycle()
    val incoming by incomingIntent.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var filter by rememberSaveable { mutableStateOf(HomeFilter.ALL) }
    var sheetFor by rememberSaveable { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf<Snippet?>(null) }
    var deleting by remember { mutableStateOf<NodeEntity?>(null) }
    var overflowOpen by remember { mutableStateOf(false) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var showFolderDialog by remember { mutableStateOf(false) }
    var folderLoginFor by remember { mutableStateOf<NodeEntity?>(null) }
    var resultText by remember { mutableStateOf<String?>(null) }
    var newFolderIn by remember { mutableStateOf<NodeEntity?>(null) }
    var renaming by remember { mutableStateOf<NodeEntity?>(null) }
    var moving by remember { mutableStateOf<NodeEntity?>(null) }
    var showExportDialog by remember { mutableStateOf(false) }
    var pendingExportPassword by remember { mutableStateOf<String?>(null) }
    var tunnelStart by remember { mutableStateOf<RdpTunnelStart?>(null) }
    val showReachability by vm.showReachability.collectAsStateWithLifecycle()
    val reachable by vm.reachable.collectAsStateWithLifecycle()
    val names by vm.names.collectAsStateWithLifecycle()

    LaunchedEffect(rows, showReachability) { vm.refreshReachability() }
    LifecycleResumeEffect(Unit) {
        vm.reloadSettings()
        vm.refreshReachability()
        onPauseOrDispose { }
    }

    fun wake(node: NodeEntity) {
        vm.wake(node) { valid ->
            Toast.makeText(
                context,
                if (valid) resources.getString(R.string.wol_sent, node.name) else resources.getString(R.string.wol_bad_mac),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val openDocuments = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) vm.importFiles(context.contentResolver, uris)
    }

    val createDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/xml")
    ) { uri ->
        val pwd = pendingExportPassword
        if (uri != null && pwd != null) {
            context.contentResolver.openOutputStream(uri)?.let { vm.export(pwd, it) }
        }
        pendingExportPassword = null
    }

    LaunchedEffect(message) {
        message?.let {
            // Android cuts toasts to two lines, too short for import summaries.
            if (it is TreeMessage.Exported) Toast.makeText(context, it.toText(context), Toast.LENGTH_LONG).show()
            else resultText = it.toText(context)
            vm.clearMessage()
        }
    }

    // Sessions always run in the embedded FreeRDP engine.
    fun connect(node: NodeEntity, login: ResolvedLogin, input: ByteArray?) {
        val decrypted = vm.decrypted(login).also { it.input = input }
        when (val res = EmbeddedRdpLauncher.launch(context, node, decrypted)) {
            is EmbeddedRdpLauncher.Result.Error -> Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
            is EmbeddedRdpLauncher.Result.Tunnel -> tunnelStart = res.start
            EmbeddedRdpLauncher.Result.Ok -> vm.markConnected(context, node)
        }
    }

    /** [input] is typed into the terminal of an SSH session once it is there. */
    fun connectWithGate(node: NodeEntity, input: ByteArray? = null) {
        // an open session needs no password: just switch to its window
        if (EmbeddedRdpLauncher.reopen(context, node)) {
            val terminal = (RemoteSessions.find(ActiveSessions.tagFor(node.id)) as? SshSession)?.terminal
            if (input != null) terminal?.write(input, 0, input.size)
            return
        }
        scope.launch {
            val login = vm.loginFor(node)
            if (vm.needsUnlock(login) && activity != null) {
                BiometricGate.authenticate(
                    activity = activity,
                    title = resources.getString(R.string.unlock_title),
                    subtitle = node.name,
                    onSuccess = { vm.markUnlocked(); connect(node, login, input) },
                    onFailure = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
                )
            } else {
                connect(node, login, input)
            }
        }
    }

    fun openFiles(node: NodeEntity) {
        scope.launch {
            val login = vm.loginFor(node)
            val open = { EmbeddedRdpLauncher.openFiles(context, node, vm.decrypted(login)) }
            if (vm.needsUnlock(login) && activity != null) {
                BiometricGate.authenticate(
                    activity = activity,
                    title = resources.getString(R.string.unlock_title),
                    subtitle = node.name,
                    onSuccess = { vm.markUnlocked(); open() },
                    onFailure = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
                )
            } else {
                open()
            }
        }
    }

    LaunchedEffect(incoming) {
        val intent = incoming ?: return@LaunchedEffect
        incomingIntent.value = null
        when (intent.action) {
            ConnectionShortcuts.ACTION_CONNECT -> {
                val node = intent.getStringExtra(ConnectionShortcuts.EXTRA_NODE_ID)?.let { vm.nodeById(it) }
                if (node != null) connectWithGate(node)
                else Toast.makeText(context, R.string.msg_connection_missing, Toast.LENGTH_LONG).show()
            }
            Intent.ACTION_VIEW -> intent.data?.takeIf { it.scheme == "content" }?.let {
                vm.importFiles(context.contentResolver, listOf(it))
            }
        }
    }

    /** An exported file holds every password, so it is behind the same lock. */
    fun unlockForExport(then: () -> Unit) {
        if (!vm.locked || activity == null) return then()
        BiometricGate.authenticate(
            activity = activity,
            title = resources.getString(R.string.unlock_title),
            subtitle = resources.getString(R.string.menu_export),
            onSuccess = { vm.markUnlocked(); then() },
            onFailure = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
        )
    }

    fun openSharedFolder() {
        val authority = SharedFiles.authority(context)
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(
                DocumentsContract.buildRootUri(authority, SharedFiles.ROOT_ID),
                DocumentsContract.Root.MIME_TYPE_ITEM
            )
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            context.startActivity(view)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.msg_no_files_app, Toast.LENGTH_LONG).show()
        }
    }

    fun addShortcut(node: NodeEntity) {
        if (!ConnectionShortcuts.pin(context, node)) {
            Toast.makeText(context, R.string.msg_shortcut_unsupported, Toast.LENGTH_LONG).show()
        }
    }

    fun openHealth(node: NodeEntity) {
        scope.launch {
            val login = vm.loginFor(node)
            val open = { onHealth(RemoteSessions.putPending(node, vm.decrypted(login))) }
            if (vm.needsUnlock(login) && activity != null) {
                BiometricGate.authenticate(
                    activity = activity,
                    title = resources.getString(R.string.unlock_title),
                    subtitle = node.name,
                    onSuccess = { vm.markUnlocked(); open() },
                    onFailure = { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
                )
            } else {
                open()
            }
        }
    }

    val sections = remember(rows, all, filter, query, reachable, openSessions) {
        val shown = if (filter == HomeFilter.ALL || query.isNotBlank()) rows
        // a filter looks into collapsed folders too
        else all.filter { it.nodeType == NodeEntity.TYPE_CONNECTION }.sortedBy { it.name.lowercase() }.map { TreeRow(it, 0, false) }
        Section.of(shown).map { sec ->
            sec.copy(machines = sec.machines.filter { filter.accepts(it, reachable[it.id], it.id in openSessions) })
        }
    }
    val commands = remember(query, snippets) {
        val q = query.trim()
        if (q.length < 2) emptyList() else snippets.filter { it.name.contains(q, true) || it.command.contains(q, true) }
    }
    val open = remember(all, openSessions) { all.filter { it.id in openSessions } }
    val warning = remember(all, disks) {
        all.filter { (disks[it.id] ?: 0) >= HealthStore.WARN_PERCENT }.maxByOrNull { disks.getValue(it.id) }
    }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(openSessions) {
        while (true) {
            now = System.currentTimeMillis()
            delay(20_000)
        }
    }

    Scaffold(
        topBar = {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Logo()
                Text(
                    stringResource(R.string.app_name), Modifier.weight(1f).padding(start = 12.dp),
                    style = MaterialTheme.typography.headlineSmall
                )
            Box {
                IconButton(onClick = { sortMenuOpen = true }) {
                    Icon(Icons.Default.SortByAlpha, contentDescription = stringResource(R.string.cd_sort))
                }
                DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                    SortMode.entries.forEach { mode ->
                        DropdownMenuItem(
                            text = { Text(stringResource(mode.labelRes)) },
                            trailingIcon = {
                                if (mode == sort) Icon(Icons.Default.Check, null)
                            },
                            onClick = { vm.setSort(mode); sortMenuOpen = false }
                        )
                    }
                }
            }
            Box {
                IconButton(onClick = { overflowOpen = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.cd_menu))
                }
                DropdownMenu(expanded = overflowOpen, onDismissRequest = { overflowOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_new_folder)) },
                        leadingIcon = { Icon(Icons.Default.CreateNewFolder, null) },
                        onClick = { overflowOpen = false; showFolderDialog = true }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_import)) },
                        leadingIcon = { Icon(Icons.Default.Upload, null) },
                        onClick = { overflowOpen = false; openDocuments.launch(arrayOf("*/*")) }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_export)) },
                        leadingIcon = { Icon(Icons.Default.Download, null) },
                        onClick = { overflowOpen = false; unlockForExport { showExportDialog = true } }
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.credentials_title)) },
                        leadingIcon = { Icon(Icons.Default.Key, null) },
                        onClick = { overflowOpen = false; onCredentials() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.snippets_title)) },
                        leadingIcon = { Icon(Icons.Default.Terminal, null) },
                        onClick = { overflowOpen = false; onSnippets() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_shared_folder)) },
                        leadingIcon = { Icon(Icons.Default.Folder, null) },
                        onClick = { overflowOpen = false; openSharedFolder() }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.settings_title)) },
                        leadingIcon = { Icon(Icons.Default.Settings, null) },
                        onClick = { overflowOpen = false; onSettings() }
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.menu_about)) },
                        leadingIcon = { Icon(Icons.Default.Info, null) },
                        onClick = { overflowOpen = false; onAbout() }
                    )
                }
            }
                SquareButton(
                    Icons.Default.Add, stringResource(R.string.cd_add_connection), onAdd, Modifier.padding(start = 4.dp),
                    color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary
                )
            }
        },
        bottomBar = { HomeBar(onTools = onSnippets, onSettings = onSettings) }
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 8.dp)
        ) {
            item(key = "search") { SearchField(query, vm::setQuery, Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) }
            if (query.isBlank()) {
                if (warning != null) item(key = "warning") {
                    AlertStrip(
                        stringResource(R.string.home_disk_warning, warning.name, disks[warning.id] ?: 0),
                        onClick = { openHealth(warning) },
                        modifier = Modifier.animateItem().padding(horizontal = 20.dp, vertical = 6.dp)
                    )
                }
                if (open.isNotEmpty()) item(key = "sessions") {
                    Column(Modifier.animateItem()) {
                        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.home_sessions), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.home_sessions_count, open.size, GlobalApp.MAX_SESSIONS),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(open, key = { it.id }) { node ->
                                val since = ActiveSessions.startedAt(node.id) ?: now
                                SessionCard(node, ((now - since) / 60_000).toInt().coerceAtLeast(0)) { connectWithGate(node) }
                            }
                        }
                    }
                }
                if (all.isNotEmpty()) item(key = "filters") {
                    Box(Modifier.padding(top = 14.dp, bottom = 4.dp)) { FilterChips(filter, showReachability) { filter = it } }
                }
            }
            if (commands.isNotEmpty()) {
                item(key = "commands") { GroupTitle(stringResource(R.string.snippets_title)) }
                items(commands, key = { "command-${it.id}" }) { c -> CommandRow(c.name, c.command) { sending = c } }
            }
            sections.forEach { section ->
                val folder = section.folder
                if (folder != null && (filter == HomeFilter.ALL || section.machines.isNotEmpty())) {
                    item(key = folder.node.id) {
                        FolderHeader(
                            folder, all.count { it.parentId == folder.node.id && it.nodeType == NodeEntity.TYPE_CONNECTION },
                            onToggle = { vm.toggleExpand(folder.node) },
                            menu = {
                                FolderMenu(
                                    folder.node,
                                    onAddHere = { onAddConnection(folder.node.id) },
                                    onNewFolder = { newFolderIn = folder.node },
                                    onRename = { renaming = folder.node },
                                    onFolderLogin = { folderLoginFor = folder.node },
                                    onMove = { moving = folder.node },
                                    onDelete = { deleting = folder.node }
                                )
                            },
                            modifier = Modifier.animateItem()
                        )
                    }
                } else if (folder == null && section.machines.isNotEmpty()) {
                    item(key = "no-folder") { Spacer(Modifier.height(10.dp)) }
                }
                itemsIndexed(section.machines, key = { _, n -> n.id }) { i, node ->
                    MachineRow(
                        node, node.id in openSessions, reachable[node.id].takeIf { showReachability },
                        first = i == 0, last = i == section.machines.lastIndex,
                        onClick = { sheetFor = node.id },
                        onLongClick = { connectWithGate(node) },
                        onEdit = { onEditConnection(node.id) },
                        modifier = Modifier.animateItem()
                    )
                }
            }
            if (commands.isEmpty() && sections.all { it.machines.isEmpty() && (it.folder == null || filter != HomeFilter.ALL) }) item(key = "empty") {
                Text(
                    stringResource(if (all.isEmpty()) R.string.home_empty else R.string.nothing_found),
                    Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 48.dp),
                    style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    all.find { it.id == sheetFor }?.let { node ->
        var username by remember(node) { mutableStateOf<String?>(null) }
        LaunchedEffect(node) { username = vm.loginFor(node).username }
        val ssh = node.protocol == Protocol.SSH.name
        // SSH cannot even start without a user name
        val incomplete = ssh && username?.isBlank() == true
        fun then(action: () -> Unit): () -> Unit = {
            sheetFor = null
            action()
        }
        fun login(action: () -> Unit) = then {
            if (incomplete) {
                Toast.makeText(context, R.string.sheet_user_needed, Toast.LENGTH_LONG).show()
                onEditConnection(node.id)
            } else action()
        }
        MachineSheet(
            node, node.id in openSessions, reachable[node.id].takeIf { showReachability }, username,
            node.sshTunnelId?.let(names::get),
            actions = buildList {
                if (ssh) {
                    add(SheetAction(Icons.Default.FolderShared, R.string.sheet_files, login { openFiles(node) }))
                    add(SheetAction(Icons.Default.MonitorHeart, R.string.sheet_health, login { openHealth(node) }))
                }
                if (node.macAddress.isNotBlank()) add(SheetAction(Icons.Default.PowerSettingsNew, R.string.sheet_wake, then { wake(node) }))
                add(SheetAction(Icons.Default.Edit, R.string.action_edit, then { onEditConnection(node.id) }))
                add(SheetAction(Icons.AutoMirrored.Filled.AddToHomeScreen, R.string.sheet_shortcut, then { addShortcut(node) }))
                add(SheetAction(Icons.AutoMirrored.Filled.DriveFileMove, R.string.sheet_move, then { moving = node }))
                add(SheetAction(Icons.Default.Delete, R.string.action_delete, then { deleting = node }))
            },
            onOpen = login { connectWithGate(node) },
            onDismiss = { sheetFor = null }
        )
    }

    sending?.let { snippet ->
        val servers = all.filter { it.protocol == Protocol.SSH.name && it.nodeType == NodeEntity.TYPE_CONNECTION }.sortedBy { it.name.lowercase() }
        AlertDialog(
            onDismissRequest = { sending = null },
            title = { Text(stringResource(R.string.command_send_title, snippet.name)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (servers.isEmpty()) Text(stringResource(R.string.command_no_server))
                    servers.forEach { server ->
                        Text(
                            server.name,
                            Modifier.fillMaxWidth().clickable {
                                sending = null
                                connectWithGate(server, SnippetStore.keystrokes(snippet))
                            }.padding(vertical = 14.dp),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { sending = null }) { Text(stringResource(R.string.action_cancel)) } }
        )
    }

    deleting?.let { node ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.delete_title)) },
            text = {
                Text(
                    stringResource(
                        if (node.nodeType == NodeEntity.TYPE_FOLDER) R.string.delete_folder_message else R.string.delete_connection_message,
                        node.name
                    )
                )
            },
            confirmButton = { TextButton(onClick = { deleting = null; vm.delete(node) }) { Text(stringResource(R.string.action_delete)) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.action_cancel)) } }
        )
    }

    if (showFolderDialog) {
        TextPromptDialog(
            title = stringResource(R.string.menu_new_folder),
            label = stringResource(R.string.field_name),
            onConfirm = { vm.createFolder(null, it); showFolderDialog = false },
            onDismiss = { showFolderDialog = false }
        )
    }

    newFolderIn?.let { folder ->
        TextPromptDialog(
            title = stringResource(R.string.folder_new_inside),
            label = stringResource(R.string.field_name),
            onConfirm = { vm.createFolder(folder.id, it); newFolderIn = null },
            onDismiss = { newFolderIn = null }
        )
    }

    renaming?.let { folder ->
        TextPromptDialog(
            title = stringResource(R.string.sftp_rename),
            label = stringResource(R.string.field_name),
            initial = folder.name,
            onConfirm = { vm.rename(folder, it); renaming = null },
            onDismiss = { renaming = null }
        )
    }

    moving?.let { node ->
        MoveDialog(vm, node, onDismiss = { moving = null })
    }

    tunnelStart?.let { start ->
        val state by start.state.collectAsStateWithLifecycle()
        // host key and password questions of the tunnel, as in SSH sessions
        LaunchedEffect(start) {
            var dialog: android.app.AlertDialog? = null
            try {
                start.prompt.collect { prompt ->
                    dialog = if (activity != null) SessionUi.showPrompt(activity, start, prompt, dialog) else null
                }
            } finally {
                dialog?.dismiss()
            }
        }
        LaunchedEffect(state) {
            when (val s = state) {
                RdpTunnelStart.State.Done -> {
                    vm.markConnected(context, vm.nodeById(start.nodeId) ?: return@LaunchedEffect)
                    tunnelStart = null
                }
                is RdpTunnelStart.State.Failed -> {
                    resultText = s.message
                    tunnelStart = null
                }
                RdpTunnelStart.State.Connecting -> Unit
            }
        }
        AlertDialog(
            onDismissRequest = {},
            title = { Text(start.title) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Spacer(Modifier.width(16.dp))
                    Text(stringResource(R.string.tunnel_connecting, start.tunnelName))
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { start.disconnect(); tunnelStart = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    resultText?.let { text ->
        AlertDialog(
            onDismissRequest = { resultText = null },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { resultText = null }) { Text(stringResource(R.string.action_ok)) } }
        )
    }

    if (pendingConfCons != null) {
        PasswordActionDialog(
            title = stringResource(R.string.import_title),
            hint = stringResource(R.string.import_hint),
            confirmLabel = stringResource(R.string.menu_import),
            showReplace = true,
            onConfirm = { pwd, replace -> vm.importConfCons(pwd, replace == true) },
            onDismiss = { vm.cancelConfCons() }
        )
    }

    folderLoginFor?.let { folder ->
        FolderLoginDialog(
            folder = folder,
            credentials = credentials,
            onManage = { folderLoginFor = null; onCredentials() },
            onConfirm = { id, apply ->
                vm.setFolderCredential(folder, id, apply)
                folderLoginFor = null
            },
            onDismiss = { folderLoginFor = null }
        )
    }

    if (showExportDialog) {
        PasswordActionDialog(
            title = stringResource(R.string.export_title),
            hint = stringResource(R.string.export_hint),
            confirmLabel = stringResource(R.string.export_save_file),
            showReplace = false,
            export = true,
            onConfirm = { pwd, _ ->
                showExportDialog = false
                pendingExportPassword = pwd
                createDocument.launch("confCons.xml")
            },
            onDismiss = { showExportDialog = false }
        )
    }
}

private fun TreeMessage.toText(context: Context): String = when (this) {
    is TreeMessage.ImportError -> context.getString(R.string.msg_import_error, detail.orEmpty())
    is TreeMessage.ExportError -> context.getString(R.string.msg_export_error, detail.orEmpty())
    TreeMessage.Exported -> context.getString(R.string.msg_export_done)
    TreeMessage.UnknownFormat -> context.getString(R.string.msg_import_unknown)
    TreeMessage.FileTooLarge -> context.getString(R.string.msg_import_too_large)
    is TreeMessage.ImportedExternal -> buildString {
        append(context.getString(R.string.msg_import_done, connections, folders))
        if (duplicates > 0) append(' ').append(context.getString(R.string.msg_import_duplicates, duplicates))
        if (passwordsNotTransferred > 0) append(' ').append(context.getString(R.string.msg_import_no_passwords))
    }
    is TreeMessage.Imported -> buildString {
        append(context.getString(R.string.msg_import_done, connections, folders))
        if (passwordsDecrypted > 0) append(' ').append(context.getString(R.string.msg_import_passwords, passwordsDecrypted))
        if (passwordsFailed > 0) append(' ').append(context.getString(R.string.msg_import_passwords_failed, passwordsFailed))
        if (passwordsFailed > 0 && passwordsDecrypted == 0) append(' ').append(context.getString(R.string.msg_import_password_hint))
    }
}

@Composable
private fun GroupTitle(text: String) = Text(
    text, Modifier.padding(start = 24.dp, top = 14.dp, bottom = 6.dp),
    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
)

@Composable
private fun FolderMenu(
    node: NodeEntity,
    onAddHere: () -> Unit,
    onNewFolder: () -> Unit,
    onRename: () -> Unit,
    onFolderLogin: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit
) = Box {
    var open by remember(node.id) { mutableStateOf(false) }

    @Composable
    fun Item(label: Int, icon: ImageVector, action: () -> Unit) = DropdownMenuItem(
        text = { Text(stringResource(label)) },
        leadingIcon = { Icon(icon, null) },
        onClick = { open = false; action() }
    )
    IconButton(onClick = { open = true }) {
        Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.cd_actions), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        Item(R.string.action_add_here, Icons.Default.Add, onAddHere)
        Item(R.string.folder_new_inside, Icons.Default.CreateNewFolder, onNewFolder)
        Item(R.string.sftp_rename, Icons.Default.Edit, onRename)
        Item(R.string.folder_login, Icons.Default.Key, onFolderLogin)
        Item(R.string.action_move, Icons.AutoMirrored.Filled.DriveFileMove, onMove)
        Item(R.string.action_delete, Icons.Default.Delete, onDelete)
    }
}

@Composable
private fun TextPromptDialog(
    title: String,
    label: String,
    initial: String = "",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(label) },
                singleLine = true
            )
        },
        confirmButton = {
            TextButton(onClick = { if (text.isNotBlank()) onConfirm(text.trim()) }) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

/** Picks the folder a connection or folder goes into. */
@Composable
private fun MoveDialog(vm: TreeViewModel, node: NodeEntity, onDismiss: () -> Unit) {
    var targets by remember { mutableStateOf<List<TreeRow>?>(null) }
    LaunchedEffect(node.id) { targets = vm.moveTargets(node) }

    @Composable
    fun Target(id: String?, label: String, depth: Int) {
        val current = node.parentId == id
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(enabled = !current) { vm.move(node, id); onDismiss() }
                .padding(start = (depth * 16).dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Folder, null, tint = MaterialTheme.colorScheme.secondary)
            Spacer(Modifier.width(12.dp))
            Text(label, Modifier.weight(1f))
            if (current) Icon(Icons.Default.Check, null)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.move_title, node.name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Target(null, stringResource(R.string.move_top_level), 0)
                targets?.forEach { Target(it.node.id, it.node.name, it.depth + 1) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@Composable
private fun FolderLoginDialog(
    folder: NodeEntity,
    credentials: List<CredentialEntity>,
    onManage: () -> Unit,
    onConfirm: (credentialId: String?, applyToChildren: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var selected by remember { mutableStateOf(folder.credentialId) }
    var apply by remember { mutableStateOf(true) }

    @Composable
    fun Option(id: String?, label: String) {
        Row(
            Modifier.fillMaxWidth().clickable { selected = id },
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = selected == id, onClick = { selected = id })
            Text(label)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.folder_login)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.folder_login_hint, folder.name), style = MaterialTheme.typography.bodySmall)
                Option(null, stringResource(R.string.folder_login_none))
                credentials.forEach { Option(it.id, it.name) }
                if (credentials.isEmpty()) {
                    TextButton(onClick = onManage) { Text(stringResource(R.string.credential_add)) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = apply, onCheckedChange = { apply = it })
                    Text(stringResource(R.string.folder_login_apply))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selected, apply && selected != null) }) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

/**
 * Shared dialog for import/export: a file-password field and an optional "replace" checkbox.
 * An [export] starts without a password; mRemoteNG's well-known default, which protects
 * nothing, has to be chosen explicitly.
 */
@Composable
private fun PasswordActionDialog(
    title: String,
    hint: String,
    confirmLabel: String,
    showReplace: Boolean,
    export: Boolean = false,
    onConfirm: (password: String, replace: Boolean?) -> Unit,
    onDismiss: () -> Unit
) {
    var password by remember { mutableStateOf(if (export) "" else MRemoteNgCrypto.DEFAULT_FILE_PASSWORD) }
    var replace by remember { mutableStateOf(false) }
    var unprotected by remember { mutableStateOf(false) }
    val weak = password.isBlank() || password == MRemoteNgCrypto.DEFAULT_FILE_PASSWORD
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(hint, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.file_password)) },
                    enabled = !unprotected,
                    singleLine = true
                )
                if (export) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = unprotected, onCheckedChange = { unprotected = it })
                        Text(stringResource(R.string.export_unprotected), style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (showReplace) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = replace, onCheckedChange = { replace = it })
                        Text(stringResource(R.string.import_replace))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !export || unprotected || !weak,
                onClick = {
                    onConfirm(
                        if (unprotected) MRemoteNgCrypto.DEFAULT_FILE_PASSWORD else password,
                        if (showReplace) replace else null
                    )
                }
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
    )
}

