
package com.workineh.zippeek.ui.dashboard

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.workineh.zippeek.ui.*
import com.workineh.zippeek.ui.ziplist.ArchiveRow
import com.workineh.zippeek.ui.ziplist.ZipListViewModel

@Composable
fun HomeScreen(
    nav: NavController,
    vm: ZipListViewModel = hiltViewModel()
) {
    val all by vm.all.collectAsState()
    val message by vm.message.collectAsState()
    val scanning by vm.scanning.collectAsState()

    var hasFullStorageAccess by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
                    Environment.isExternalStorageManager()
        )
    }

    val storageSettings = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        hasFullStorageAccess =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
                    Environment.isExternalStorageManager()

        if (hasFullStorageAccess) {
            vm.refresh()
        }
    }

    val openArchive = { u: Uri ->
        nav.navigate("archive/${Uri.encode(u.toString())}")
    }

    val pickZip = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { u ->
        u?.let {
            vm.addSingle(it) {
                openArchive(it)
            }
        }
    }

    val pickFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { u ->
        u?.let {
            vm.addFolder(it)
        }
    }

    val zipMimes =
        com.workineh.zippeek.core.zip.ArchiveFormats.MIME_TYPES

    val recent = all
        .filter { it.lastOpened > 0 }
        .sortedByDescending { it.lastOpened }
        .take(5)

    val extracted = all
        .filter { it.lastExtracted > 0 }
        .sortedByDescending { it.lastExtracted }
        .take(3)

    val favs = all
        .filter { it.favorite }
        .take(5)

    LazyColumn(Modifier.fillMaxSize()) {

        item {
            GradientHeader(
                "ZipPeek",
                "Look inside any supported archive without extracting it"
            ) {
                Spacer(Modifier.height(12.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Stat("${all.size}", "archives")
                    Stat(
                        fmtSize(all.sumOf { it.size }),
                        "accessible size"
                    )
                }
            }
        }

        item {
            Column(
                Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {

                // All files access permission
                if (
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                    !hasFullStorageAccess
                ) {
                    Button(
                        onClick = {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                Uri.parse("package:${nav.context.packageName}")
                            )

                            try {
                                storageSettings.launch(intent)
                            } catch (e: Exception) {
                                storageSettings.launch(
                                    Intent(
                                        Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION
                                    )
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.FolderOpen, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Enable full storage access")
                    }

                    Text(
                        "Allow ZipPeek to find supported archives throughout shared internal storage.",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Text(
                        "Full shared-storage access is enabled.",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                // Open and scan buttons
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button({
                        pickZip.launch(zipMimes)
                    }) {
                        Icon(Icons.Default.FolderOpen, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Open File")
                    }

                    FilledTonalButton({
                        pickFolder.launch(null)
                    }) {
                        Icon(Icons.Default.CreateNewFolder, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Scan folders")
                    }
                }

                // Archive actions
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton({
                        pickZip.launch(zipMimes)
                    }) {
                        Text("Extract archive")
                    }

                    FilledTonalButton({
                        nav.navigate("creator")
                    }) {
                        Text("Create ZIP")
                    }

                    IconButton(
                        onClick = { vm.refresh() },
                        enabled = !scanning
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh archives"
                        )
                    }
                }

                Text(
                    message ?: if (hasFullStorageAccess) {
                        "Refresh to scan for supported archives in shared storage. Protected Android directories remain restricted."
                    } else {
                        "Enable full storage access or choose folders to find supported archives."
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        section("Recently opened", recent, vm, nav)
        section("Recently extracted", extracted, vm, nav)
        section("Favorites", favs, vm, nav)
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column {
        Text(
            value,
            color = androidx.compose.ui.graphics.Color.White,
            style = MaterialTheme.typography.titleLarge
        )

        Text(
            label,
            color = androidx.compose.ui.graphics.Color.White.copy(.85f)
        )
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.section(
    title: String,
    list: List<com.workineh.zippeek.data.ArchiveEntity>,
    vm: ZipListViewModel,
    nav: NavController
) {
    if (list.isEmpty()) return

    item {
        Text(
            title,
            Modifier.padding(start = 16.dp, top = 8.dp),
            style = MaterialTheme.typography.titleMedium
        )
    }

    items(list, key = { title + it.uri }) { a ->
        Box(Modifier.padding(horizontal = 12.dp)) {
            ArchiveRow(
                a,
                { nav.navigate("archive/${Uri.encode(a.uri)}") },
                { vm.toggleFavorite(a) }
            )
        }
    }
}
