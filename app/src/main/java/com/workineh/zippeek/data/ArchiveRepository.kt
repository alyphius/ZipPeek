
package com.workineh.zippeek.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.workineh.zippeek.core.storage.ZipDiscovery
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ArchiveRepository @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val db: AppDatabase,
    private val discovery: ZipDiscovery
) {

    val archives = db.archives().all()
    val folders = db.folders().all()

    fun persist(uri: Uri, write: Boolean = false) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                if (write) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0

        runCatching {
            ctx.contentResolver.takePersistableUriPermission(uri, flags)
        }
    }

    suspend fun addFolder(uri: Uri) {
        persist(uri)

        val name = DocumentFile.fromTreeUri(ctx, uri)?.name ?: "Folder"

        db.folders().add(
            FolderEntity(uri.toString(), name)
        )
    }

    suspend fun removeFolder(f: FolderEntity) {
        db.folders().remove(f)
    }

    /**
     * Scans selected folders and removes database records
     * only when their underlying files are confirmed missing.
     *
     * This never deletes actual files from device storage.
     */
    suspend fun rescan(
        folders: List<FolderEntity>
    ): Pair<Int, Int> {

        val result = discovery.scan(
            folders.map { Uri.parse(it.uri) }
        )

        result.found.forEach { archive ->
            upsert(archive)
        }

        // Clean up database records for deleted files.
        // Keep records when Android cannot verify their existence.
        val storedUris = db.archives().allUris()

        for (storedUri in storedUris) {
            if (isDefinitelyMissing(storedUri)) {
                db.archives().delete(storedUri)
            }
        }

        return result.found.size to result.inaccessible.size
    }

    /**
     * Returns true only when the file is confirmed missing.
     * If access is denied or the provider cannot be checked,
     * the existing database entry is preserved.
     */
    private suspend fun isDefinitelyMissing(
        rawUri: String
    ): Boolean = withContext(Dispatchers.IO) {

        val uri = runCatching {
            Uri.parse(rawUri)
        }.getOrNull() ?: return@withContext false

        when (uri.scheme) {

            "file" -> {
                val path = uri.path
                    ?: return@withContext false

                !java.io.File(path).exists()
            }

            "content" -> {
                try {
                    val cursor = ctx.contentResolver.query(
                        uri,
                        arrayOf(OpenableColumns.DISPLAY_NAME),
                        null,
                        null,
                        null
                    )

                    // A null cursor is inconclusive.
                    if (cursor == null) {
                        false
                    } else {
                        cursor.use {
                            !it.moveToFirst()
                        }
                    }

                } catch (_: SecurityException) {
                    false
                } catch (_: Exception) {
                    false
                }
            }

            // Unknown URI schemes are preserved.
            else -> false
        }
    }

    private suspend fun upsert(e: ArchiveEntity) {
        val inserted = db.archives().insert(e)

        if (inserted == -1L) {
            db.archives().meta(
                e.uri,
                e.name,
                e.size,
                e.modified,
                e.location
            )
        }
    }

    /**
     * Registers one archive opened through Android's
     * document picker or another application.
     */
    suspend fun addSingle(uri: Uri) {
        persist(uri)

        var name = "archive.zip"
        var size = 0L

        ctx.contentResolver.query(
            uri,
            null,
            null,
            null,
            null
        )?.use { cursor ->

            if (cursor.moveToFirst()) {

                val nameIndex = cursor.getColumnIndex(
                    OpenableColumns.DISPLAY_NAME
                )

                if (nameIndex >= 0) {
                    name = cursor.getString(nameIndex) ?: name
                }

                val sizeIndex = cursor.getColumnIndex(
                    OpenableColumns.SIZE
                )

                if (sizeIndex >= 0) {
                    size = cursor.getLong(sizeIndex)
                }
            }
        }

        upsert(
            ArchiveEntity(
                uri = uri.toString(),
                name = name,
                size = size,
                modified = System.currentTimeMillis(),
                location = uri.authority ?: ""
            )
        )
    }

    suspend fun markOpened(uri: Uri) {
        db.archives().opened(
            uri.toString(),
            System.currentTimeMillis()
        )
    }

    suspend fun markExtracted(uri: Uri) {
        db.archives().extracted(
            uri.toString(),
            System.currentTimeMillis()
        )
    }

    suspend fun setFavorite(uri: String, fav: Boolean) {
        db.archives().favorite(uri, fav)
    }

    suspend fun clearHistory() {
        db.archives().clearHistory()
    }
}
