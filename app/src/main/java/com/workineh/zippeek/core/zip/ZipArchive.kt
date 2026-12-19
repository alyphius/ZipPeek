package com.workineh.zippeek.core.zip

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.workineh.zippeek.core.security.PathGuard
import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.InputStream

/** Random-access ZIP reader over a content Uri. Nothing is loaded into memory except the central directory. */
class ZipArchive private constructor(private val zf: ZipFile, private val pfd: ParcelFileDescriptor) : Archive {
    override val items: List<ZipItem>
    override val info: ArchiveInfo

    init {
        val list = ArrayList<ZipItem>()
        var skipped = 0
        val e = zf.entries
        while (e.hasMoreElements()) {
            val z = e.nextElement()
            val p = PathGuard.safeName(z.name)
            if (p == null) { skipped++; continue }   // path traversal attempt: never listed, never extracted
            val dir = z.isDirectory
            list += ZipItem(if (dir) "$p/" else p, z.name, p.substringAfterLast('/'), dir, z.size, z.compressedSize, z.time, z.generalPurposeBit.usesEncryption())
        }
        items = list
        val dirs = HashSet<String>()
        for (i in list) {
            var d = if (i.isDir) i.path.trimEnd('/') else i.path.substringBeforeLast('/', "")
            while (d.isNotEmpty() && dirs.add(d)) d = d.substringBeforeLast('/', "")
        }
        val files = list.filter { !it.isDir }
        info = ArchiveInfo(files.size, dirs.size, files.sumOf { it.size.coerceAtLeast(0) }, files.sumOf { it.compressed.coerceAtLeast(0) }, files.count { it.encrypted }, skipped)
    }

    /** Opens a streaming reader for one entry. */
    override fun open(item: ZipItem): InputStream {
        val e = zf.getEntry(item.raw) ?: throw FileNotFoundException(item.path)
        if (!zf.canReadEntryData(e)) throw EncryptedEntryException(item.path)
        return zf.getInputStream(e)
    }

    override fun close() { runCatching { zf.close() }; runCatching { pfd.close() } }

    companion object {
        fun open(cr: ContentResolver, uri: Uri): ZipArchive {
            val pfd = try { cr.openFileDescriptor(uri, "r") } catch (e: Exception) { throw ZipOpenException("Cannot open this file: ${e.message}", e) }
                ?: throw ZipOpenException("Cannot open this file")
            return try {
                ZipArchive(ZipFile.builder().setSeekableByteChannel(FileInputStream(pfd.fileDescriptor).channel).get(), pfd)
            } catch (e: Exception) {
                pfd.close(); throw ZipOpenException("This archive is corrupted or is not a ZIP file.", e)
            }
        }
    }
}
