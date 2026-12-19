package com.workineh.zippeek.core.zip

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import com.workineh.zippeek.core.security.PathGuard
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

class ZipExtractor @Inject constructor(@ApplicationContext private val ctx: Context, private val opener: ArchiveOpener) {
    data class Progress(val done: Int, val total: Int, val current: String, val finished: Boolean = false, val skipped: Int = 0)

    /** [paths]: null = everything; otherwise file paths or folder paths ending in "/". Directory structure is preserved. */
    private fun targets(a: Archive, paths: Set<String>?) = a.items.filter { i ->
        paths == null || paths.any { p -> if (p.endsWith("/")) i.path.startsWith(p) else i.path == p }
    }

    private fun find(root: DocumentFile, rel: String): DocumentFile? {
        var cur = root
        for (part in rel.split('/')) cur = cur.findFile(part) ?: return null
        return cur
    }

    suspend fun conflicts(src: Uri, paths: Set<String>?, dest: Uri): List<String> = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(ctx, dest) ?: return@withContext emptyList()
        opener.open(src).use { a -> targets(a, paths).filter { !it.isDir && find(root, it.path) != null }.map { it.path } }
    }

    fun extract(src: Uri, paths: Set<String>?, dest: Uri, overwrite: Boolean): Flow<Progress> = flow {
        val root = DocumentFile.fromTreeUri(ctx, dest)?.takeIf { it.isDirectory && it.canWrite() } ?: throw IOException("The destination folder is not writable.")
        opener.open(src).use { a ->
            val list = targets(a, paths)
            val files = list.filter { !it.isDir }
            val dirCache = HashMap<String, DocumentFile>()
            fun dirFor(rel: String): DocumentFile {
                if (rel.isEmpty()) return root
                return dirCache.getOrPut(rel) {
                    val parent = dirFor(rel.substringBeforeLast('/', ""))
                    val n = rel.substringAfterLast('/')
                    parent.findFile(n)?.takeIf { it.isDirectory } ?: parent.createDirectory(n) ?: throw IOException("Cannot create folder $rel")
                }
            }
            for (d in list.filter { it.isDir }) dirFor(d.path.trimEnd('/'))
            var done = 0; var skipped = 0
            for (i in files) {
                currentCoroutineContext().ensureActive()
                emit(Progress(done, files.size, i.name, skipped = skipped))
                if (i.encrypted) { skipped++; continue }
                val parent = dirFor(i.path.substringBeforeLast('/', ""))
                val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(i.ext) ?: "application/octet-stream"
                var name = i.name
                val existing = parent.findFile(name)
                if (existing != null) {
                    if (overwrite) existing.delete()
                    else { val used = parent.listFiles().mapNotNull { it.name }.toMutableSet(); name = PathGuard.uniqueName(used, name) }
                }
                val target = parent.createFile(mime, name) ?: throw IOException("Cannot create $name")
                ctx.contentResolver.openOutputStream(target.uri, "wt")!!.use { out ->
                    a.open(i).use { inp ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = inp.read(buf); if (n < 0) break
                            currentCoroutineContext().ensureActive()
                            out.write(buf, 0, n)
                        }
                    }
                }
                done++
            }
            emit(Progress(done, files.size, "", finished = true, skipped = skipped))
        }
    }.flowOn(Dispatchers.IO)
}
