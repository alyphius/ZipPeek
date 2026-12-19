package com.workineh.zippeek.core.storage

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.MediaStore
import com.workineh.zippeek.data.ArchiveEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Finds .zip files only in places Android lets this app see: folders the user granted
 * through the Storage Access Framework, plus whatever MediaStore exposes. Restricted
 * directories (e.g. Android/data) are never scanned and are reported as inaccessible.
 */
class ZipDiscovery @Inject constructor(@ApplicationContext private val ctx: Context) {
    data class Result(val found: List<ArchiveEntity>, val inaccessible: List<Uri>)

    fun scan(roots: List<Uri>): Result {
        val out = LinkedHashMap<String, ArchiveEntity>()
        val bad = ArrayList<Uri>()
        for (r in roots) {
            try { walk(r, DocumentsContract.getTreeDocumentId(r), out, 0) } catch (e: Exception) { bad += r }
        }
        for (e in mediaStore()) out.putIfAbsent(e.uri, e)
        return Result(out.values.toList(), bad)
    }

    private fun walk(tree: Uri, docId: String, out: MutableMap<String, ArchiveEntity>, depth: Int) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        val cols = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
        ctx.contentResolver.query(children, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0); val name = c.getString(1) ?: continue
                if (c.getString(2) == Document.MIME_TYPE_DIR) { if (depth < 12) walk(tree, id, out, depth + 1) }
                else if (com.workineh.zippeek.core.zip.ArchiveFormats.isArchiveName(name)) {
                    val u = DocumentsContract.buildDocumentUriUsingTree(tree, id).toString()
                    out[u] = ArchiveEntity(u, name, c.getLong(3), c.getLong(4), id.substringBeforeLast('/', id).replace(':', '/'))
                }
            }
        }
    }

    private fun mediaStore(): List<ArchiveEntity> = runCatching {
        val files = MediaStore.Files.getContentUri("external")
        val res = ArrayList<ArchiveEntity>()
        ctx.contentResolver.query(
            files,
            arrayOf(MediaStore.Files.FileColumns._ID, MediaStore.Files.FileColumns.DISPLAY_NAME, MediaStore.Files.FileColumns.SIZE, MediaStore.Files.FileColumns.DATE_MODIFIED, MediaStore.Files.FileColumns.RELATIVE_PATH),
            com.workineh.zippeek.core.zip.ArchiveFormats.EXTENSIONS.joinToString(" OR ") { "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ?" },
            com.workineh.zippeek.core.zip.ArchiveFormats.EXTENSIONS.map { "%.$it" }.toTypedArray(), null,
        )?.use { c ->
            while (c.moveToNext()) {
                val u = ContentUris.withAppendedId(files, c.getLong(0)).toString()
                res += ArchiveEntity(u, c.getString(1) ?: continue, c.getLong(2), c.getLong(3) * 1000, c.getString(4) ?: "")
            }
        }
        res
    }.getOrDefault(emptyList())
}
