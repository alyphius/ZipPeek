package com.workineh.zippeek.core.zip

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.github.junrar.Archive as RarFile
import com.workineh.zippeek.core.security.PathGuard
import dagger.hilt.android.qualifiers.ApplicationContext
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.*
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import javax.inject.Inject
import javax.inject.Singleton

/** Common contract for every supported container so the browser, previews and extractor work on all of them. */
interface Archive : Closeable {
    val items: List<ZipItem>
    val info: ArchiveInfo
    fun open(item: ZipItem): InputStream
}

fun summarize(list: List<ZipItem>, skipped: Int): ArchiveInfo {
    val dirs = HashSet<String>()
    for (i in list) {
        var d = if (i.isDir) i.path.trimEnd('/') else i.path.substringBeforeLast('/', "")
        while (d.isNotEmpty() && dirs.add(d)) d = d.substringBeforeLast('/', "")
    }
    val files = list.filter { !it.isDir }
    return ArchiveInfo(files.size, dirs.size, files.sumOf { it.size.coerceAtLeast(0) }, files.sumOf { it.compressed.coerceAtLeast(0) }, files.count { it.encrypted }, skipped)
}

object ArchiveFormats {
    val EXTENSIONS = listOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "tbz2", "xz", "txz", "iso")
    val MIME_TYPES = arrayOf(
        "application/zip", "application/x-zip-compressed", "application/vnd.rar", "application/x-rar-compressed", "application/x-rar",
        "application/x-7z-compressed", "application/x-tar", "application/gzip", "application/x-gzip", "application/x-bzip2",
        "application/x-xz", "application/x-iso9660-image", "application/octet-stream",   // many providers report .rar/.7z/.iso as octet-stream
    )
    fun isArchiveName(n: String) = EXTENSIONS.any { n.endsWith(".$it", ignoreCase = true) }
}

private enum class Fmt { ZIP, RAR, SEVENZ, TAR, GZ, BZ2, XZ, ISO }

@Singleton
class ArchiveOpener @Inject constructor(@ApplicationContext private val ctx: Context) {
    private val cr get() = ctx.contentResolver

    fun nameOf(uri: Uri): String = runCatching {
        cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "archive"

    fun open(uri: Uri): Archive {
        val name = nameOf(uri)
        val lower = name.lowercase()
        return when (val f = sniff(uri, lower)) {
            Fmt.ZIP -> ZipArchive.open(cr, uri)
            Fmt.SEVENZ -> sevenZ(uri)
            Fmt.RAR -> rar(uri)
            Fmt.ISO -> IsoArchive.open(pfd(uri))
            Fmt.TAR -> TarArchive({ stream(uri) }, { it })
            Fmt.GZ, Fmt.BZ2, Fmt.XZ -> compressed(uri, name, lower, f)
        }
    }

    private fun stream(uri: Uri): InputStream = BufferedInputStream(cr.openInputStream(uri) ?: throw ZipOpenException("Cannot open this file"))
    private fun pfd(uri: Uri): ParcelFileDescriptor = try { cr.openFileDescriptor(uri, "r") } catch (e: Exception) { throw ZipOpenException("Cannot open this file: ${e.message}", e) } ?: throw ZipOpenException("Cannot open this file")

    private fun sniff(uri: Uri, lower: String): Fmt {
        val head = pfd(uri).use { p -> FileInputStream(p.fileDescriptor).channel.let { readAt(it, 0, 32774) } } ?: throw ZipOpenException("This file is empty.")
        fun at(o: Int, s: String) = head.size >= o + s.length && String(head, o, s.length, Charsets.ISO_8859_1) == s
        return when {
            at(0, "PK") && head.size > 3 && head[2].toInt() in 3..7 -> Fmt.ZIP
            at(0, "Rar!") -> Fmt.RAR
            head.size > 5 && head[0] == '7'.code.toByte() && head[1] == 'z'.code.toByte() && head[2] == 0xBC.toByte() && head[3] == 0xAF.toByte() -> Fmt.SEVENZ
            head.size > 1 && head[0] == 0x1F.toByte() && head[1] == 0x8B.toByte() -> Fmt.GZ
            at(0, "BZh") -> Fmt.BZ2
            head.size > 5 && head[0] == 0xFD.toByte() && at(1, "7zXZ") -> Fmt.XZ
            at(257, "ustar") -> Fmt.TAR
            at(32769, "CD001") -> Fmt.ISO
            lower.endsWith(".tar") -> Fmt.TAR
            lower.endsWith(".iso") -> Fmt.ISO
            else -> throw ZipOpenException("This is not a supported archive. ZipPeek opens ZIP, RAR, 7Z, TAR, GZ, BZ2, XZ and ISO files.")
        }
    }

    private fun compressed(uri: Uri, name: String, lower: String, f: Fmt): Archive {
        val wrap: (InputStream) -> InputStream = when (f) {
            Fmt.GZ -> { s -> GzipCompressorInputStream(s) }
            Fmt.BZ2 -> { s -> BZip2CompressorInputStream(s) }
            else -> { s -> XZCompressorInputStream(s) }
        }
        val isTar = lower.contains(".tar") || lower.endsWith(".tgz") || lower.endsWith(".tbz2") || lower.endsWith(".txz") ||
            runCatching { wrap(stream(uri)).use { s -> ByteArray(512).also { b -> var o = 0; while (o < 512) { val r = s.read(b, o, 512 - o); if (r < 0) break; o += r } } }.let { String(it, 257, 5, Charsets.ISO_8859_1) == "ustar" } }.getOrDefault(false)
        if (isTar) return TarArchive({ stream(uri) }, wrap)
        val inner = name.substringBeforeLast('.', name).ifEmpty { "file" }
        val p = pfd(uri)
        val (packed, size) = p.use { x -> val ch = FileInputStream(x.fileDescriptor).channel; ch.size() to (if (f == Fmt.GZ) gzSize(ch) else 0L) }
        return SingleFileArchive(inner, { stream(uri) }, wrap, packed, size)
    }

    private fun gzSize(ch: FileChannel): Long = runCatching {
        val b = readAt(ch, ch.size() - 4, 4)!!; (b[0].toLong() and 255) or ((b[1].toLong() and 255) shl 8) or ((b[2].toLong() and 255) shl 16) or ((b[3].toLong() and 255) shl 24)
    }.getOrDefault(0L)

    private fun sevenZ(uri: Uri): Archive {
        val p = pfd(uri)
        return try { SevenZArchive(SevenZFile.builder().setSeekableByteChannel(FileInputStream(p.fileDescriptor).channel).get(), p) }
        catch (e: org.apache.commons.compress.PasswordRequiredException) { p.close(); throw ZipOpenException("This 7Z archive is password protected. ZipPeek cannot decrypt it yet.", e) }
        catch (e: Exception) { p.close(); throw ZipOpenException("This 7Z archive is corrupted or uses an unsupported method.", e) }
    }

    private fun rar(uri: Uri): Archive {
        val dir = File(ctx.cacheDir, "rar").also { it.mkdirs() }
        val f = File(dir, "${uri.toString().hashCode().toUInt()}.rar")
        try { stream(uri).use { i -> f.outputStream().use { o -> i.copyTo(o) } }; return RarArchive(RarFile(f), f) }
        catch (e: Exception) {
            f.delete()
            throw ZipOpenException(if (e.javaClass.simpleName.contains("V5")) "RAR5 archives are not supported yet. RAR4 and older work." else "This RAR archive is corrupted, password protected, or unsupported.", e)
        }
    }
}

fun readAt(ch: FileChannel, pos: Long, len: Int): ByteArray? {
    if (pos < 0) return null
    val b = ByteBuffer.allocate(len); var off = 0
    while (off < len) { val r = ch.read(b, pos + off); if (r < 0) break; off += r }
    return if (off == 0) null else b.array().copyOf(off)
}

class TarArchive(private val src: () -> InputStream, private val wrap: (InputStream) -> InputStream) : Archive {
    override val items: List<ZipItem>
    override val info: ArchiveInfo
    init {
        val l = ArrayList<ZipItem>(); var skipped = 0
        TarArchiveInputStream(wrap(src())).use { t ->
            while (true) {
                val e = t.nextTarEntry ?: break
                if (e.isSymbolicLink || e.isLink) { skipped++; continue }
                val p = PathGuard.safeName(e.name)
                if (p == null) { skipped++; continue }
                val d = e.isDirectory
                l += ZipItem(if (d) "$p/" else p, e.name, p.substringAfterLast('/'), d, e.size, e.size, e.modTime?.time ?: 0, false)
            }
        }
        items = l; info = summarize(l, skipped)
    }
    override fun open(item: ZipItem): InputStream {
        val t = TarArchiveInputStream(wrap(src()))
        while (true) {
            val e = t.nextTarEntry
            if (e == null) { t.close(); throw FileNotFoundException(item.path) }
            if (e.name == item.raw && !e.isDirectory) return t   // reads stop at the end of this entry
        }
    }
    override fun close() {}
}

class SingleFileArchive(name: String, private val src: () -> InputStream, private val wrap: (InputStream) -> InputStream, packed: Long, size: Long) : Archive {
    override val items = listOf(ZipItem(name, name, name, false, size, packed, 0, false))
    override val info = summarize(items, 0)
    override fun open(item: ZipItem): InputStream = wrap(src())
    override fun close() {}
}

class SevenZArchive(private val sz: SevenZFile, private val pfd: ParcelFileDescriptor) : Archive {
    private val map = HashMap<String, SevenZArchiveEntry>()
    override val items: List<ZipItem>
    override val info: ArchiveInfo
    init {
        val l = ArrayList<ZipItem>(); var skipped = 0
        for (e in sz.entries) {
            if (e.isAntiItem) continue
            val p = PathGuard.safeName(e.name)
            if (p == null) { skipped++; continue }
            val path = if (e.isDirectory) "$p/" else p
            map[path] = e
            l += ZipItem(path, path, p.substringAfterLast('/'), e.isDirectory, e.size, e.size, if (e.hasLastModifiedDate) e.lastModifiedDate.time else 0, false)
        }
        items = l; info = summarize(l, skipped)
    }
    override fun open(item: ZipItem): InputStream = sz.getInputStream(map[item.raw] ?: throw FileNotFoundException(item.path))
    override fun close() { runCatching { sz.close() }; runCatching { pfd.close() } }
}

class RarArchive(private val rar: RarFile, private val tmp: File) : Archive {
    private val map = HashMap<String, com.github.junrar.rarfile.FileHeader>()
    override val items: List<ZipItem>
    override val info: ArchiveInfo
    init {
        val l = ArrayList<ZipItem>(); var skipped = 0
        for (h in rar.fileHeaders) {
            val p = PathGuard.safeName(h.fileName.replace('\\', '/'))
            if (p == null) { skipped++; continue }
            val path = if (h.isDirectory) "$p/" else p
            map[path] = h
            l += ZipItem(path, path, p.substringAfterLast('/'), h.isDirectory, h.fullUnpackSize, h.fullPackSize, h.mTime?.time ?: 0, h.isEncrypted)
        }
        items = l; info = summarize(l, skipped)
    }
    override fun open(item: ZipItem): InputStream {
        val h = map[item.raw] ?: throw FileNotFoundException(item.path)
        if (h.isEncrypted) throw EncryptedEntryException(item.path)
        return rar.getInputStream(h)
    }
    override fun close() { runCatching { rar.close() }; tmp.delete() }
}

/** Minimal ISO 9660 reader (Joliet names when present). UDF-only discs are not supported. */
class IsoArchive private constructor(
    private val pfd: ParcelFileDescriptor, private val ch: FileChannel,
    override val items: List<ZipItem>, private val loc: Map<String, LongArray>, skipped: Int,
) : Archive {
    override val info = summarize(items, skipped)
    override fun open(item: ZipItem): InputStream {
        val (off, size) = loc[item.raw]!!.let { it[0] to it[1] }
        return object : InputStream() {
            var pos = 0L
            override fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) < 0) -1 else b[0].toInt() and 0xff }
            override fun read(b: ByteArray, o: Int, l: Int): Int {
                if (pos >= size) return -1
                val r = ch.read(ByteBuffer.wrap(b, o, minOf(l.toLong(), size - pos).toInt()), off + pos)
                if (r < 0) return -1; pos += r; return r
            }
        }
    }
    override fun close() { runCatching { ch.close() }; runCatching { pfd.close() } }

    companion object {
        private fun le32(d: ByteArray, o: Int) = (d[o].toLong() and 255) or ((d[o + 1].toLong() and 255) shl 8) or ((d[o + 2].toLong() and 255) shl 16) or ((d[o + 3].toLong() and 255) shl 24)

        fun open(pfd: ParcelFileDescriptor): IsoArchive {
            val ch = FileInputStream(pfd.fileDescriptor).channel
            try {
                var root: ByteArray? = null; var joliet = false; var s = 16L
                while (true) {
                    val b = readAt(ch, s * 2048, 2048)?.takeIf { it.size == 2048 } ?: break
                    if (String(b, 1, 5, Charsets.ISO_8859_1) != "CD001" || b[0].toInt() == 255) break
                    if (b[0].toInt() == 1 && !joliet) root = b.copyOfRange(156, 190)
                    if (b[0].toInt() == 2 && String(b, 88, 3, Charsets.ISO_8859_1) in setOf("%/@", "%/C", "%/E")) { root = b.copyOfRange(156, 190); joliet = true }
                    s++
                }
                val r = root ?: throw ZipOpenException("Not a readable ISO 9660 image. UDF-only discs are not supported.")
                val items = ArrayList<ZipItem>(); val loc = HashMap<String, LongArray>(); var skipped = 0
                fun walk(extent: Long, size: Long, prefix: String, depth: Int) {
                    if (depth > 20 || size > 4_000_000) return
                    val data = readAt(ch, extent * 2048, size.toInt()) ?: return
                    var p = 0
                    while (p < data.size) {
                        val len = data[p].toInt() and 255
                        if (len == 0) { p = (p / 2048 + 1) * 2048; continue }
                        val flags = data[p + 25].toInt(); val nl = data[p + 32].toInt() and 255
                        val ext = le32(data, p + 2); val sz = le32(data, p + 10)
                        val nb = data.copyOfRange(p + 33, p + 33 + nl)
                        p += len
                        if (nl == 1 && (nb[0].toInt() == 0 || nb[0].toInt() == 1)) continue
                        var name = String(nb, if (joliet) Charsets.UTF_16BE else Charsets.ISO_8859_1).substringBefore(';')
                        if (!joliet && name.endsWith(".")) name = name.dropLast(1)
                        val safe = PathGuard.safeName(prefix + name)
                        if (safe == null) { skipped++; continue }
                        if (flags and 2 != 0) { items += ZipItem("$safe/", "$safe/", name, true, 0, 0, 0, false); walk(ext, sz, "$prefix$name/", depth + 1) }
                        else { items += ZipItem(safe, safe, name, false, sz, sz, 0, false); loc[safe] = longArrayOf(ext * 2048, sz) }
                    }
                }
                walk(le32(r, 2), le32(r, 10), "", 0)
                return IsoArchive(pfd, ch, items, loc, skipped)
            } catch (e: ZipOpenException) { pfd.close(); throw e
            } catch (e: Exception) { pfd.close(); throw ZipOpenException("This ISO image is corrupted or unsupported.", e) }
        }
    }
}
