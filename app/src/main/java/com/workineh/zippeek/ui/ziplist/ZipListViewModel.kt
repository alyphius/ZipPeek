package com.workineh.zippeek.ui.ziplist

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workineh.zippeek.core.zip.Sort
import com.workineh.zippeek.data.ArchiveEntity
import com.workineh.zippeek.data.ArchiveRepository
import com.workineh.zippeek.data.FolderEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ZipListViewModel @Inject constructor(private val repo: ArchiveRepository) : ViewModel() {
    val query = MutableStateFlow("")
    val sort = MutableStateFlow(Sort.NAME)
    val scanning = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    val all = repo.archives.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val folders = repo.folders.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList<FolderEntity>())
    val filtered = combine(all, query, sort) { list, q, s ->
        val l = list.filter { it.name.contains(q, true) }
        when (s) { Sort.NAME -> l.sortedBy { it.name.lowercase() }; Sort.SIZE -> l.sortedByDescending { it.size }; Sort.DATE -> l.sortedByDescending { it.modified } }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList<ArchiveEntity>())

    fun addFolder(uri: Uri) = viewModelScope.launch { repo.addFolder(uri); refresh() }
    fun removeFolder(f: FolderEntity) = viewModelScope.launch { repo.removeFolder(f) }
    fun addSingle(uri: Uri, then: () -> Unit) = viewModelScope.launch { repo.addSingle(uri); then() }
    fun toggleFavorite(a: ArchiveEntity) = viewModelScope.launch { repo.setFavorite(a.uri, !a.favorite) }
    fun clearHistory() = viewModelScope.launch { repo.clearHistory() }

    fun refresh() = viewModelScope.launch {
        scanning.value = true

        try {
            val fs = folders.value
            val (n, bad) = repo.rescan(fs)

            message.value = buildString {
                append("Found $n supported archive(s).")

                if (fs.isEmpty()) {
                    append(
                        " No folders selected. Only archives visible through Android's media index were scanned."
                    )
                }

                if (bad > 0) {
                    append(
                        " $bad folder(s) could not be read. Grant access again if necessary."
                    )
                }
            }
        } catch (e: Exception) {
            message.value = "Scan failed: ${e.message ?: "Unknown error"}"
        } finally {
            scanning.value = false
        }
    }}
