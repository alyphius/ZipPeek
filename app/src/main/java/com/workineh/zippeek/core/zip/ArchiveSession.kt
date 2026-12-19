package com.workineh.zippeek.core.zip

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Holds the open archive and the current folder so navigation state survives moving between viewers. */
@Singleton
class ArchiveSession @Inject constructor(private val opener: ArchiveOpener) {
    var archive: Archive? = null; private set
    var uri: Uri? = null; private set
    val items = MutableStateFlow<List<ZipItem>>(emptyList())
    val info = MutableStateFlow<ArchiveInfo?>(null)
    val dir = MutableStateFlow("")

    suspend fun open(u: Uri) {
        if (uri == u && archive != null) return
        withContext(Dispatchers.IO) {
            archive?.close(); archive = null
            val a = opener.open(u)
            archive = a; uri = u; items.value = a.items; info.value = a.info; dir.value = ""
        }
    }
}
