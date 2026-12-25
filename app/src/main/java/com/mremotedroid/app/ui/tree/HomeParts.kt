package com.mremotedroid.app.ui.tree

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mremotedroid.app.R
import com.mremotedroid.app.data.db.NodeEntity
import com.mremotedroid.app.data.model.Protocol
import com.mremotedroid.app.data.repo.TreeRow
import com.mremotedroid.app.launch.Reachability
import com.mremotedroid.app.ui.theme.pressScale

/** What the chips above the list show. */
enum class HomeFilter(val label: Int) {
    ALL(R.string.filter_all), ONLINE(R.string.filter_online), RDP(R.string.filter_rdp), SSH(R.string.filter_ssh), VNC(R.string.filter_vnc);

    fun accepts(node: NodeEntity, reach: Reachability.Status?, open: Boolean) = when (this) {
        ALL -> true
        ONLINE -> open || reach == Reachability.Status.UP
        else -> node.protocol == name
    }
}

/** A folder (null: no folder) with the connections shown under it. */
data class Section(val folder: TreeRow?, val machines: List<NodeEntity>) {
    companion object {
        /** Groups the visible tree rows; a connection whose folder is not shown goes to the folderless one. */
        fun of(rows: List<TreeRow>): List<Section> {
            val order = ArrayList<TreeRow?>()
            val content = HashMap<String?, MutableList<NodeEntity>>()
            rows.filter { it.node.nodeType == NodeEntity.TYPE_FOLDER }.forEach {
                order += it
                content[it.node.id] = ArrayList()
            }
            rows.filter { it.node.nodeType == NodeEntity.TYPE_CONNECTION }.forEach { row ->
                val list = content[row.node.parentId] ?: content.getOrPut(null) { ArrayList() }
                list += row.node
            }
            if (content.containsKey(null)) order += null
            return order.map { Section(it, content.getValue(it?.node?.id)) }
        }
    }
}

fun protocolOf(node: NodeEntity): Protocol = runCatching { Protocol.valueOf(node.protocol) }.getOrDefault(Protocol.RDP)

private fun iconOf(protocol: Protocol): ImageVector = when (protocol) {
    Protocol.RDP -> Icons.Default.Computer
    Protocol.SSH -> Icons.Default.Terminal
    Protocol.VNC -> Icons.Default.Cast
}

@Composable
fun Logo() = Box(
    Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
        .background(Brush.linearGradient(listOf(Color(0xFF22407F), Color(0xFF2AA39C)))),
    contentAlignment = Alignment.Center
) { Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.requiredSize(58.dp)) }

@Composable
fun SearchField(query: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val hint = stringResource(R.string.home_search)
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Row(Modifier.height(52.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = query,
                onValueChange = onChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.secondary),
                modifier = Modifier.weight(1f).semantics { contentDescription = hint },
                decorationBox = { field ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        field()
                    }
                }
            )
            if (query.isNotEmpty()) {
                IconButton(onClick = { onChange("") }) { Icon(Icons.Default.Close, stringResource(R.string.cd_clear)) }
            }
        }
    }
}

@Composable
fun AlertStrip(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) =
    Surface(
        onClick = onClick, modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer
    ) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Warning, null, Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.home_view), style = MaterialTheme.typography.labelLarge)
        }
    }

@Composable
fun FilterChips(selected: HomeFilter, showOnline: Boolean, onSelect: (HomeFilter) -> Unit) =
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HomeFilter.entries.filter { showOnline || it != HomeFilter.ONLINE }.forEach { f ->
            val on = f == selected
            Box(
                Modifier
                    .height(44.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(if (on) MaterialTheme.colorScheme.inverseSurface else MaterialTheme.colorScheme.surfaceContainerLowest)
                    .selectable(selected = on, role = Role.Tab) { onSelect(f) }
                    .padding(horizontal = 17.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    stringResource(f.label), style = MaterialTheme.typography.labelLarge,
                    color = if (on) MaterialTheme.colorScheme.inverseOnSurface else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }

/** An open session. The picture stands for its kind: the real screen is not shown outside its window. */
@Composable
fun SessionCard(node: NodeEntity, minutes: Int, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val protocol = protocolOf(node)
    Surface(
        onClick = onClick, interactionSource = source, shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = Modifier.pressScale(source).width(206.dp)
    ) {
        Column {
            Canvas(Modifier.fillMaxWidth().height(80.dp)) {
                fun line(x: Float, y: Float, w: Float, color: Color) =
                    drawLine(color, Offset(x.dp.toPx(), y.dp.toPx()), Offset((x + w).dp.toPx(), y.dp.toPx()), 3.5.dp.toPx(), StrokeCap.Round)
                if (protocol == Protocol.SSH) {
                    drawRect(Color(0xFF0F1A33))
                    listOf(58f, 112f, 88f, 34f).forEachIndexed { i, w -> line(16f, 18f + i * 13, w, Color(0xFF5F7196)) }
                    line(84f, 18f, 40f, Color(0xFF7FD3C4))
                    line(60f, 57f, 24f, Color(0xFF7FD3C4))
                } else {
                    fun box(x: Float, y: Float, w: Float, h: Float, color: Color) =
                        drawRoundRect(color, Offset(x.dp.toPx(), y.dp.toPx()), Size(w.dp.toPx(), h.dp.toPx()), CornerRadius(4.dp.toPx()))
                    drawRect(Color(0xFF22407F))
                    box(22f, 12f, 100f, 52f, Color(0xFFF7F9FC))
                    listOf(52f, 72f, 44f).forEachIndexed { i, w -> line(32f, 26f + i * 11, w, Color(0xFFA9B8D3)) }
                    box(100f, 28f, 84f, 42f, Color.White)
                    listOf(12f, 20f, 15f, 24f, 18f).forEachIndexed { i, h -> box(110f + i * 13, 62f - h, 7f, h, Color(0xFF2AA39C)) }
                }
            }
            Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 12.dp)) {
                Text(node.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val kind = stringResource(if (protocol == Protocol.SSH) R.string.kind_terminal else R.string.kind_desktop)
                Text(
                    if (minutes < 1) kind else stringResource(R.string.home_session_minutes, kind, minutes),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun FolderHeader(row: TreeRow, count: Int, onToggle: () -> Unit, menu: @Composable () -> Unit, modifier: Modifier = Modifier) {
    val angle by animateFloatAsState(if (row.node.expanded) 0f else -90f, label = "folder")
    Row(
        modifier.fillMaxWidth().padding(start = (12 + row.depth * 14).dp, end = 8.dp, top = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(onClick = onToggle).heightIn(min = 46.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(20.dp).rotate(angle), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            Text(
                if (count > 0) "${row.node.name}  $count" else row.node.name,
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        menu()
    }
}

@Composable
private fun ProtocolTile(protocol: Protocol, size: Int) {
    val ssh = protocol == Protocol.SSH
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape((size / 3).dp)).background(if (ssh) colors.secondaryContainer else colors.primaryContainer),
        contentAlignment = Alignment.Center
    ) { Icon(iconOf(protocol), protocol.displayName, Modifier.size((size / 2).dp), tint = if (ssh) colors.onSecondaryContainer else colors.onPrimaryContainer) }
}

@Composable
private fun StatusText(open: Boolean, reach: Reachability.Status?) {
    val (label, color) = when {
        open -> R.string.state_open to MaterialTheme.colorScheme.secondary
        reach == Reachability.Status.UP -> R.string.state_up to MaterialTheme.colorScheme.secondary
        reach == Reachability.Status.DOWN -> R.string.state_down to MaterialTheme.colorScheme.onSurfaceVariant
        else -> return
    }
    Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = color)
}

/** One connection; rows of a group share a card, so only the first and last have round corners. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MachineRow(
    node: NodeEntity, open: Boolean, reach: Reachability.Status?, first: Boolean, last: Boolean,
    onClick: () -> Unit, onLongClick: () -> Unit, onEdit: () -> Unit, modifier: Modifier = Modifier
) {
    val top = if (first) 22.dp else 0.dp
    val bottom = if (last) 22.dp else 0.dp
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .combinedClickable(onLongClickLabel = stringResource(R.string.sheet_open), onLongClick = onLongClick, onClick = onClick)
            .heightIn(min = 68.dp)
            .padding(start = 12.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ProtocolTile(protocolOf(node), 46)
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(node.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${protocolOf(node).displayName} · ${node.hostname}", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        StatusText(open, reach)
        // always visible: a tap on the row opens its sheet, a long press connects
        IconButton(onClick = onEdit) {
            Icon(
                Icons.Default.MoreVert,
                contentDescription = stringResource(R.string.action_edit)
            )
        }
    }
}

/** A saved command found by the search. */
@Composable
fun CommandRow(name: String, command: String, onClick: () -> Unit) =
    Surface(
        onClick = onClick, shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium)
            Text(command, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

class SheetAction(val icon: ImageVector, val label: Int, val run: () -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MachineSheet(
    node: NodeEntity, open: Boolean, reach: Reachability.Status?, username: String?, tunnelName: String?,
    actions: List<SheetAction>, onOpen: () -> Unit, onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 20.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProtocolTile(protocolOf(node), 58)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(node.name, style = MaterialTheme.typography.titleLarge)
                    StatusText(open, reach)
                }
            }
            Spacer(Modifier.height(20.dp))
            Button(onClick = onOpen, modifier = Modifier.fillMaxWidth().height(58.dp), shape = RoundedCornerShape(20.dp)) {
                Text(stringResource(if (open) R.string.sheet_resume else R.string.sheet_open), style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                actions.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { ActionTile(it, Modifier.weight(1f)) }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Detail(stringResource(R.string.sheet_address), "${node.hostname}:${node.port}")
            if (!username.isNullOrBlank()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Detail(stringResource(R.string.sheet_user), username)
            }
            if (tunnelName != null) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Detail(stringResource(R.string.sheet_via), tunnelName)
            }
        }
    }
}

@Composable
private fun ActionTile(action: SheetAction, modifier: Modifier) {
    val source = remember { MutableInteractionSource() }
    Surface(
        onClick = action.run, interactionSource = source, modifier = modifier.pressScale(source),
        shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            Modifier.heightIn(min = 76.dp).padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
        ) {
            Icon(action.icon, null, Modifier.size(22.dp))
            Spacer(Modifier.height(6.dp))
            Text(stringResource(action.label), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun Detail(label: String, value: String) = Row(Modifier.padding(horizontal = 2.dp, vertical = 12.dp)) {
    Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.width(16.dp))
    Text(value, Modifier.weight(1f), textAlign = TextAlign.End)
}

@Composable
fun HomeBar(onTools: () -> Unit, onSettings: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp).fillMaxWidth()
            .clip(RoundedCornerShape(24.dp)).background(colors.inverseSurface).padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        @Composable
        fun Item(label: Int, on: Boolean, onClick: () -> Unit) = Box(
            Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(18.dp))
                .background(if (on) colors.surfaceContainerLowest else Color.Transparent)
                .selectable(selected = on, role = Role.Tab, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Text(stringResource(label), style = MaterialTheme.typography.labelLarge, color = if (on) colors.onSurface else colors.inverseOnSurface)
        }
        Item(R.string.nav_machines, true) {}
        Item(R.string.nav_commands, false, onTools)
        Item(R.string.settings_title, false, onSettings)
    }
}
