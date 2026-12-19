package com.workineh.zippeek.ui.ziplist

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.workineh.zippeek.data.ArchiveEntity
import com.workineh.zippeek.ui.*

enum class ListMode {
    ALL,
    FAVORITES,
    RECENT
}

private fun openWithAnotherApp(
    context: android.content.Context,
    archive: ArchiveEntity
) {
    val uri = Uri.parse(archive.uri)

    try {
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newRawUri(archive.name, uri)
        }

        context.startActivity(
            Intent.createChooser(
                viewIntent,
                "Open ${archive.name} with"
            )
        )

    } catch (e: ActivityNotFoundException) {
        Toast.makeText(
            context,
            "No compatible reader app was found.",
            Toast.LENGTH_LONG
        ).show()

    } catch (e: Exception) {
        Toast.makeText(
            context,
            "Unable to share archive: ${e.message}",
            Toast.LENGTH_LONG
        ).show()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ArchiveRow(
    a: ArchiveEntity,
    onOpen: () -> Unit,
    onFav: () -> Unit
) {
    val context = LocalContext.current

    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .combinedClickable(
                onClick = onOpen,
                onLongClick = {
                    openWithAnotherApp(context, a)
                }
            ),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TypeIcon(
                ZipItem(
                    a.uri,
                    "",
                    a.name,
                    false,
                    a.size,
                    0,
                    a.modified,
                    false
                )
            )

            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
            ) {
                Text(
                    a.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium
                )

                Text(
                    "${fmtSize(a.size)} Â· ${fmtDate(a.modified)}",
                    style = MaterialTheme.typography.bodySmall
                )

                Text(
                    a.location,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            IconButton(onClick = onFav) {
                Icon(
                    if (a.favorite) Icons.Default.Star
                    else Icons.Default.StarBorder,
                    contentDescription = "Favorite"
                )
            }
        }
    }
}

@Composable
fun ZipListScreen(
    nav: NavController,
    mode: ListMode,
    vm: ZipListViewModel = hiltViewModel()
) {
    val list by vm.filtered.collectAsState()
    val query by vm.query.collectAsState()
    val sort by vm.sort.collectAsState()
    val scanning by vm.scanning.collectAsState()
    val message by vm.message.collectAsState()

    var sortMenu by remember { mutableStateOf(false) }

    val shown = when (mode) {
        ListMode.ALL -> list
        ListMode.FAVORITES -> list.filter { it.favorite }
        ListMode.RECENT -> list
            .filter { it.lastOpened > 0 || it.lastExtracted > 0 }
            .sortedByDescending {
                maxOf(it.lastOpened, it.lastExtracted)
            }
    }

    val title = when (mode) {
        ListMode.ALL -> "Archives"
        ListMode.FAVORITES -> "Favorites"
        ListMode.RECENT -> "Recent"
    }

    Column(Modifier.fillMaxSize()) {
        GradientHeader(
            title,
            "${shown.size} archive(s)"
        )

        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { vm.query.value = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("Search archives") },
                leadingIcon = {
                    Icon(Icons.Default.Search, null)
                }
            )

            Box {
                IconButton(onClick = { sortMenu = true }) {
                    Icon(Icons.Default.Sort, "Sort")
                }

                DropdownMenu(
                    expanded = sortMenu,
                    onDismissRequest = { sortMenu = false }
                ) {
                    Sort.values().forEach { s ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    s.name.lowercase()
                                        .replaceFirstChar { it.uppercase() } +
                                            if (s == sort) " âœ“" else ""
                                )
                            },
                            onClick = {
                                vm.sort.value = s
                                sortMenu = false
                            }
                        )
                    }
                }
            }

            IconButton(
                onClick = { vm.refresh() },
                enabled = !scanning
            ) {
                Icon(Icons.Default.Refresh, "Refresh")
            }
        }

        message?.let {
            Text(
                it,
                Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.bodySmall
            )
        }

        if (scanning) {
            LinearProgressIndicator(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            )
        }

        if (shown.isEmpty()) {
            Text(
                "Nothing here yet. Use Home to open a file or scan a folder.",
                Modifier.padding(24.dp)
            )
        }

        LazyColumn(Modifier.padding(horizontal = 12.dp)) {
            items(
                items = shown,
                key = { it.uri }
            ) { archive ->
                ArchiveRow(
                    archive,
                    {
                        nav.navigate(
                            "archive/${Uri.encode(archive.uri)}"
                        )
                    },
                    {
                        vm.toggleFavorite(archive)
                    }
                )
            }
        }
    }
}
