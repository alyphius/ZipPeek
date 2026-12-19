package com.workineh.zippeek.core.zip

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.workineh.zippeek.core.security.PathGuard
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.BufferedOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject

class ZipCreator @Inject constructor(@ApplicationContext private val ctx: Context) {
    data class Source(val uri: Uri, val isTree: Boolean)

    fun create(sources: List<Source>, dest: Uri, level: Int): Flow<ZipExtractor.Progress> = flow {
        val files = ArrayList<Pair<String, DocumentFile>>()
        fun walk(d: DocumentFile, prefix: String) {
            for (c in d.listFiles()) {
                val n = prefix + (c.name ?: continue)
                if (c.isDirectory) walk(c, "$n/") else files += n to c
            }
        }
        for (s in sources) {
            if (s.isTree) DocumentFile.fromTreeUri(ctx, s.uri)?.let { walk(it, (it.name ?: "folder") + "/") }
            else DocumentFile.fromSingleUri(ctx, s.uri)?.let { files += (it.name ?: "file") to it }
        }
        val used = HashSet<String>()
        try {
            ctx.contentResolver.openOutputStream(dest)!!.use { o ->
                ZipOutputStream(BufferedOutputStream(o)).use { z ->
                    z.setLevel(level.coerceIn(0, 9))
                    files.forEachIndexed { idx, (n, f) ->
                        currentCoroutineContext().ensureActive()
                        emit(ZipExtractor.Progress(idx, files.size, n))
                        val safe = PathGuard.safeName(n) ?: return@forEachIndexed
                        z.putNextEntry(ZipEntry(PathGuard.uniqueName(used, safe)).apply { time = f.lastModified() })
                        ctx.contentResolver.openInputStream(f.uri)?.use { it.copyTo(z) }
                        z.closeEntry()
                    }
                }
            }
        } catch (e: CancellationException) {
            runCatching { DocumentsContract.deleteDocument(ctx.contentResolver, dest) }   // remove partial archive
            throw e
        }
        emit(ZipExtractor.Progress(files.size, files.size, "", finished = true))
    }.flowOn(Dispatchers.IO)
}
