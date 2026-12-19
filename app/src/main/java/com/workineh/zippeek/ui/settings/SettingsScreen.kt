
package com.workineh.zippeek.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.workineh.zippeek.core.preview.CacheManager
import com.workineh.zippeek.data.SettingsStore
import com.workineh.zippeek.ui.GradientHeader
import com.workineh.zippeek.ui.fmtSize
import com.workineh.zippeek.ui.ziplist.ZipListViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

private data class ThemeOption(
    val key: String,
    val label: String,
    val colors: List<Color>
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    val settings: SettingsStore,
    val cache: CacheManager
) : ViewModel()

@Composable
fun SettingsScreen(
    vm: SettingsViewModel = hiltViewModel(),
    zips: ZipListViewModel = hiltViewModel()
) {
    val ctx = LocalContext.current
    val theme by vm.settings.theme.collectAsState()
    val dir by vm.settings.extractDir.collectAsState()
    val folders by zips.folders.collectAsState()

    var level by remember { mutableStateOf(vm.settings.level.toFloat()) }
    var confirm by remember { mutableStateOf(vm.settings.confirmOverwrite) }
    var cacheSize by remember { mutableStateOf(vm.cache.sizeBytes()) }

    val themes = listOf(
        ThemeOption(
            "system", "System",
            listOf(Color(0xFF6D3BFF), Color(0xFF18B7E8))
        ),
        ThemeOption(
            "ocean_blue", "Ocean",
            listOf(Color(0xFF087EA4), Color(0xFF4C9AFF))
        ),
        ThemeOption(
            "forest_green", "Forest",
            listOf(Color(0xFF287A45), Color(0xFFB1C96B))
        ),
        ThemeOption(
            "sunset_orange", "Sunset",
            listOf(Color(0xFFD65A24), Color(0xFFE85D75))
        ),
        ThemeOption(
            "royal_purple", "Purple",
            listOf(Color(0xFF6D3BFF), Color(0xFF18B7E8))
        ),
        ThemeOption(
            "rose_pink", "Rose",
            listOf(Color(0xFFC42D72), Color(0xFFFFA6C8))
        ),
        ThemeOption(
            "midnight_dark", "Midnight",
            listOf(Color(0xFF171B35), Color(0xFF55408F))
        ),
        ThemeOption(
            "classic_light", "Classic",
            listOf(Color(0xFF2457A7), Color(0xFF78909C))
        )
    )

    val pick = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let {
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(
                    it,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            vm.settings.setExtractDir(it.toString())
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        GradientHeader("Settings")

        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "Choose your theme",
                style = MaterialTheme.typography.titleMedium
            )

            Text(
                "Select a color style for ZipPeek.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                themes.forEach { option ->
                    val selected = theme == option.key

                    Column(
                        modifier = Modifier
                            .width(76.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                vm.settings.setTheme(option.key)
                            }
                            .background(
                                if (selected) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    Color.Transparent
                                }
                            )
                            .padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(option.colors)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected theme",
                                    tint = Color.White
                                )
                            }
                        }

                        Spacer(Modifier.height(7.dp))

                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                    }
                }
            }

            Text(
                "Selected: ${
                    themes.firstOrNull { it.key == theme }?.label
                        ?: "System"
                }",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )

            HorizontalDivider()

            Text(
                "Default extraction folder",
                style = MaterialTheme.typography.titleMedium
            )

            Text(dir?.let { Uri.parse(it).lastPathSegment } ?: "Ask every time")

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ pick.launch(null) }) {
                    Text("Choose")
                }

                TextButton({ vm.settings.setExtractDir(null) }) {
                    Text("Ask every time")
                }
            }

            Text("Default compression level: ${level.toInt()}")

            Slider(
                value = level,
                onValueChange = {
                    level = it
                    vm.settings.level = it.toInt()
                },
                valueRange = 0f..9f,
                steps = 8
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Confirm before overwriting",
                    Modifier.weight(1f)
                )

                Switch(
                    checked = confirm,
                    onCheckedChange = {
                        confirm = it
                        vm.settings.confirmOverwrite = it
                    }
                )
            }

            HorizontalDivider()

            Text("Temporary cache: ${fmtSize(cacheSize)}")

            OutlinedButton({
                vm.cache.clear()
                cacheSize = vm.cache.sizeBytes()
            }) {
                Text("Clear cache")
            }

            OutlinedButton({ zips.clearHistory() }) {
                Text("Clear recent history")
            }

            HorizontalDivider()

            Text(
                "Scanned folders",
                style = MaterialTheme.typography.titleMedium
            )

            if (folders.isEmpty()) {
                Text("None yet. Add one from Home with Scan folders.")
            }

            folders.forEach { folder ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        folder.name,
                        Modifier.weight(1f)
                    )

                    TextButton({
                        zips.removeFolder(folder)
                    }) {
                        Text("Remove")
                    }
                }
            }

            HorizontalDivider()

            Text(
                "About ZipPeek 1.0",
                style = MaterialTheme.typography.titleMedium
            )

            Text(
                "Offline archive manager. No internet permission, no tracking. " +
                        "Archive contents are never executed."
            )
        }
    }
}
