package com.workineh.zippeek.ui.archiveviewer

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.workineh.zippeek.core.zip.Sort
import com.workineh.zippeek.core.zip.ZipItem
import com.workineh.zippeek.ui.*

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ArchiveScreen(uri: Uri, nav: NavController, vm: ArchiveViewModel = hiltViewModel()) {
    val ctx = LocalContext.current
    LaunchedEffect(uri) { vm.open(uri) }
    val loading by vm.loading.collectAsState(); val error by vm.error.collectAsState()
    val items by vm.visible.collectAsState(); val dir by vm.dir.collectAsState()
    val info by vm.session.info.collectAsState(); val query by vm.query.collectAsState()
    val grid by vm.grid.collectAsState(); val sel by vm.selected.collectAsState()
    val progress by vm.progress.collectAsState(); val result by vm.result.collectAsState(); val pending by vm.pending.collectAsState()
    var pendingPaths by remember { mutableStateOf<Set<String>?>(null) }
    var sortMenu by remember { mutableStateOf(false) }

    val pickDest = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { d ->
        d?.let {
            runCatching { ctx.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            vm.requestExtract(it, pendingPaths)
        }
    }
    fun extract(paths: Set<String>?) {
        pendingPaths = paths
        val def = vm.settings.extractDir.value
        if (def != null) vm.requestExtract(Uri.parse(def), paths) else pickDest.launch(null)
    }
    BackHandler { if (!vm.up()) nav.popBackStack() }

    Column(Modifier.fillMaxSize()) {
        val name = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "Archive"
        GradientHeader(name, info?.let { "${fmtSize(it.size)} · ${it.files} files · ${it.folders} folders · ${it.savedPercent}% saved by compression" }) {
            Text(uri.authority ?: "", color = androidx.compose.ui.graphics.Color.White.copy(.8f), style = MaterialTheme.typography.labelSmall)
            if ((info?.encrypted ?: 0) > 0) Text("${info!!.encrypted} password-protected file(s) cannot be opened.", color = androidx.compose.ui.graphics.Color.White)
            if ((info?.skipped ?: 0) > 0) Text("${info!!.skipped} unsafe path(s) were blocked.", color = androidx.compose.ui.graphics.Color.White)
        }
        when {
            loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            error != null -> Text(error!!, Modifier.padding(24.dp), color = MaterialTheme.colorScheme.error)
            else -> {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(query, { vm.query.value = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Search inside archive") }, leadingIcon = { Icon(Icons.Default.Search, null) })
                    IconButton({ vm.grid.value = !grid }) { Icon(if (grid) Icons.Default.ViewList else Icons.Default.GridView, "Toggle view") }
                    Box {
                        IconButton({ sortMenu = true }) { Icon(Icons.Default.Sort, "Sort") }
                        DropdownMenu(sortMenu, { sortMenu = false }) { Sort.values().forEach { s -> DropdownMenuItem({ Text(s.name.lowercase().replaceFirstChar { it.uppercase() }) }, { vm.sort.value = s; sortMenu = false }) } }
                    }
                }
                val parts = dir.split('/').filter { it.isNotEmpty() }
                LazyRow(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    item { AssistChip({ vm.enter("") }, { Text("Root") }) }
                    items(parts.size) { i -> Text(" › "); AssistChip({ vm.enter(parts.take(i + 1).joinToString("/") + "/") }, { Text(parts[i]) }) }
                }
                Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (sel.isEmpty()) FilledTonalButton({ extract(null) }) { Icon(Icons.Default.Unarchive, null); Spacer(Modifier.width(6.dp)); Text("Extract all") }
                    else { Button({ extract(sel) }) { Text("Extract ${sel.size} selected") }; TextButton({ vm.selected.value = emptySet() }) { Text("Clear") } }
                }
                val open = { i: ZipItem -> if (i.isDir) vm.enter(i.path) else nav.navigate("preview/${Uri.encode(i.path)}") }
                val click = { i: ZipItem -> if (sel.isNotEmpty()) vm.toggle(i.path) else open(i) }
                if (items.isEmpty()) Text("This folder is empty.", Modifier.padding(24.dp))
                if (grid) LazyVerticalGrid(GridCells.Adaptive(110.dp), Modifier.padding(8.dp)) {
                    items(items, key = { it.path }) { i ->
                        Column(Modifier.padding(6.dp).combinedClickable(onClick = { click(i) }, onLongClick = { vm.toggle(i.path) }), horizontalAlignment = Alignment.CenterHorizontally) {
                            TypeIcon(i); Text(i.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                } else LazyColumn(Modifier.padding(horizontal = 8.dp)) {
                    items(items, key = { it.path }) { i ->
                        Row(Modifier.fillMaxWidth().combinedClickable(onClick = { click(i) }, onLongClick = { vm.toggle(i.path) }).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (sel.isNotEmpty()) Checkbox(i.path in sel, { vm.toggle(i.path) })
                            TypeIcon(i)
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(i.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(if (i.isDir) "Folder" else "${i.ext.uppercase().ifEmpty { "FILE" }} · ${fmtSize(i.size)} (${fmtSize(i.compressed)} packed) · ${fmtDate(i.modified)}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }

    progress?.let { p ->
        AlertDialog({}, title = { Text("Extracting") }, text = { Column { LinearProgressIndicator({ if (p.total == 0) 0f else p.done / p.total.toFloat() }, Modifier.fillMaxWidth()); Text("${p.done}/${p.total}  ${p.current}") } },
            confirmButton = { TextButton({ vm.cancel() }) { Text("Cancel") } })
    }
    pending?.let { p ->
        AlertDialog({ vm.resolve(null) }, title = { Text("Files already exist") },
            text = { Text("${p.conflicts.size} file(s) already exist, for example ${p.conflicts.first()}.") },
            confirmButton = { TextButton({ vm.resolve(true) }) { Text("Overwrite") } },
            dismissButton = { Row { TextButton({ vm.resolve(false) }) { Text("Keep both") }; TextButton({ vm.resolve(null) }) { Text("Cancel") } } })
    }
    result?.let { (msg, dest) ->
        AlertDialog({ vm.result.value = null }, title = { Text("ZipPeek") }, text = { Text(msg) },
            confirmButton = { TextButton({ vm.result.value = null }) { Text("OK") } },
            dismissButton = {
                if (dest != null) TextButton({
                    runCatching {
                        val d = DocumentsContract.buildDocumentUriUsingTree(dest, DocumentsContract.getTreeDocumentId(dest))
                        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(d, "vnd.android.document/directory").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    }; vm.result.value = null
                }) { Text("Open folder") }
            })
    }
}
