package com.workineh.zippeek.ui.archiveviewer

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workineh.zippeek.core.zip.*
import com.workineh.zippeek.data.ArchiveRepository
import com.workineh.zippeek.data.SettingsStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PendingExtract(val dest: Uri, val paths: Set<String>?, val conflicts: List<String>)

@HiltViewModel
class ArchiveViewModel @Inject constructor(
    val session: ArchiveSession, private val extractor: ZipExtractor, private val repo: ArchiveRepository, val settings: SettingsStore,
) : ViewModel() {
    val loading = MutableStateFlow(true)
    val error = MutableStateFlow<String?>(null)
    val query = MutableStateFlow("")
    val grid = MutableStateFlow(false)
    val sort = MutableStateFlow(Sort.NAME)
    val selected = MutableStateFlow<Set<String>>(emptySet())
    val progress = MutableStateFlow<ZipExtractor.Progress?>(null)
    val result = MutableStateFlow<Pair<String, Uri?>?>(null)
    val pending = MutableStateFlow<PendingExtract?>(null)
    val dir get() = session.dir
    private var job: Job? = null
    private var uri: Uri? = null

    val visible = combine(session.items, session.dir, query, sort) { items, d, q, s ->
        ZipBrowser.sort(if (q.isBlank()) ZipBrowser.children(items, d) else ZipBrowser.search(items, q), s)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun open(u: Uri) {
        uri = u
        viewModelScope.launch {
            loading.value = true; error.value = null
            try { session.open(u); repo.markOpened(u) } catch (e: Exception) { error.value = e.message ?: "Cannot open archive" }
            loading.value = false
        }
    }

    fun enter(d: String) { session.dir.value = d; query.value = ""; selected.value = emptySet() }
    fun up(): Boolean {
        if (session.dir.value.isEmpty()) return false
        enter(session.dir.value.trimEnd('/').substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }); return true
    }
    fun toggle(path: String) { selected.value = selected.value.let { if (path in it) it - path else it + path } }

    fun requestExtract(dest: Uri, paths: Set<String>?) = viewModelScope.launch {
        val src = uri ?: return@launch
        val c = if (settings.confirmOverwrite) extractor.conflicts(src, paths, dest) else emptyList()
        if (c.isNotEmpty()) pending.value = PendingExtract(dest, paths, c) else run(dest, paths, false)
    }
    fun resolve(overwrite: Boolean?) { val p = pending.value ?: return; pending.value = null; if (overwrite != null) run(p.dest, p.paths, overwrite) }

    private fun run(dest: Uri, paths: Set<String>?, overwrite: Boolean) {
        val src = uri ?: return
        job = viewModelScope.launch {
            try {
                var last: ZipExtractor.Progress? = null
                extractor.extract(src, paths, dest, overwrite).collect { progress.value = it; last = it }
                repo.markExtracted(src)
                val skipped = last?.skipped ?: 0
                result.value = ("Extracted ${last?.done ?: 0} file(s)." + if (skipped > 0) " $skipped password-protected file(s) were skipped." else "") to dest
            } catch (e: CancellationException) { result.value = "Extraction cancelled." to null; throw e
            } catch (e: Exception) { result.value = "Extraction failed: ${e.message}" to null
            } finally { progress.value = null; selected.value = emptySet() }
        }
    }
    fun cancel() { job?.cancel() }
}
