package com.workineh.zippeek.ui.creator

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.workineh.zippeek.core.zip.ZipCreator
import com.workineh.zippeek.core.zip.ZipExtractor
import com.workineh.zippeek.data.SettingsStore
import com.workineh.zippeek.ui.GradientHeader
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CreatorViewModel @Inject constructor(private val creator: ZipCreator, val settings: SettingsStore) : ViewModel() {
    val sources = MutableStateFlow<List<ZipCreator.Source>>(emptyList())
    val progress = MutableStateFlow<ZipExtractor.Progress?>(null)
    val message = MutableStateFlow<String?>(null)
    private var job: Job? = null
    fun add(s: List<ZipCreator.Source>) { sources.value = sources.value + s }
    fun clear() { sources.value = emptyList() }
    fun create(dest: Uri, level: Int) {
        job = viewModelScope.launch {
            try { creator.create(sources.value, dest, level).collect { progress.value = it }; message.value = "ZIP created."; clear() }
            catch (e: CancellationException) { message.value = "Cancelled. The partial archive was removed."; throw e }
            catch (e: Exception) { message.value = "Could not create ZIP: ${e.message}" }
            finally { progress.value = null }
        }
    }
    fun cancel() { job?.cancel() }
}

@Composable
fun CreatorScreen(nav: NavController, vm: CreatorViewModel = hiltViewModel()) {
    val sources by vm.sources.collectAsState(); val progress by vm.progress.collectAsState(); val message by vm.message.collectAsState()
    var name by remember { mutableStateOf("archive.zip") }
    var level by remember { mutableStateOf(vm.settings.level.toFloat()) }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l -> vm.add(l.map { ZipCreator.Source(it, false) }) }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u -> u?.let { vm.add(listOf(ZipCreator.Source(it, true))) } }
    val dest = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { u -> u?.let { vm.create(it, level.toInt()) } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        GradientHeader("Create ZIP", "${sources.size} item(s) selected")
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ pickFiles.launch(arrayOf("*/*")) }) { Text("Add files") }
                FilledTonalButton({ pickFolder.launch(null) }) { Text("Add folder") }
                TextButton({ vm.clear() }, enabled = sources.isNotEmpty()) { Text("Clear") }
            }
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Archive name") }, singleLine = true)
            Text("Compression level: ${level.toInt()} (0 = store only, 9 = smallest)")
            Slider(level, { level = it }, valueRange = 0f..9f, steps = 8)
            Button({ dest.launch(if (name.endsWith(".zip", true)) name else "$name.zip") }, enabled = sources.isNotEmpty() && name.isNotBlank()) { Text("Choose destination and create") }
            message?.let { Text(it) }
        }
    }
    progress?.let { p ->
        AlertDialog({}, title = { Text("Creating ZIP") },
            text = { Column { LinearProgressIndicator({ if (p.total == 0) 0f else p.done / p.total.toFloat() }, Modifier.fillMaxWidth()); Text("${p.done}/${p.total}  ${p.current}") } },
            confirmButton = { TextButton({ vm.cancel() }) { Text("Cancel") } })
    }
}
