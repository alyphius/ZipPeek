package com.workineh.zippeek.ui.filepreview

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workineh.zippeek.core.preview.*
import com.workineh.zippeek.core.zip.ArchiveSession
import com.workineh.zippeek.core.zip.ZipItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import javax.inject.Inject

sealed interface Preview {
    object Loading : Preview
    data class Text(val text: String) : Preview
    data class Table(val rows: List<List<String>>) : Preview
    data class Image(val bmp: Bitmap) : Preview
    data class Pdf(val file: File) : Preview
    data class Media(val file: File, val video: Boolean) : Preview
    data class Html(val html: String) : Preview
    data class Unknown(val hex: String) : Preview
    data class Error(val msg: String) : Preview
}

@HiltViewModel
class PreviewViewModel @Inject constructor(val session: ArchiveSession, private val cache: CacheManager, private val app: android.app.Application) : ViewModel() {
    val state = MutableStateFlow<Preview>(Preview.Loading)
    private val maxText = 2 * 1024 * 1024

    fun item(path: String): ZipItem? = session.items.value.firstOrNull { it.path == path }
    fun siblings(path: String): List<ZipItem> {
        val d = path.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
        return session.items.value.filter { !it.isDir && it.path.startsWith(d) && !it.path.removePrefix(d).contains('/') }.sortedBy { it.name.lowercase() }
    }

    /** Cached copy for "Open with" / Share. */
    suspend fun file(item: ZipItem): File = withContext(Dispatchers.IO) { cache.materialize(session.archive!!, item) }

    fun saveAs(item: ZipItem, dest: Uri) = viewModelScope.launch(Dispatchers.IO) {
        session.archive!!.open(item).use { i -> app.contentResolver.openOutputStream(dest)!!.use { o -> i.copyTo(o) } }
    }

    fun load(path: String) {
        viewModelScope.launch(Dispatchers.IO) {
            state.value = Preview.Loading
            val a = session.archive; val item = item(path)
            if (a == null || item == null) { state.value = Preview.Error("Archive is not open."); return@launch }
            if (item.encrypted) { state.value = Preview.Error("This file is password protected. ZipPeek cannot decrypt it."); return@launch }
            state.value = try {
                when (PreviewResolver.typeOf(item.ext)) {
                    PreviewType.TEXT -> Preview.Text(readText(a.open(item)))
                    PreviewType.JSON -> Preview.Text(readText(a.open(item)).let { t -> runCatching { if (t.trimStart().startsWith("[")) JSONArray(t).toString(2) else JSONObject(t).toString(2) }.getOrDefault(t) })
                    PreviewType.CSV -> Preview.Table(parseCsv(readText(a.open(item)), if (item.ext == "tsv") '\t' else ','))
                    PreviewType.HTML -> Preview.Html(readText(a.open(item)))
                                        PreviewType.DOCX ->
                        Preview.Text(a.open(item).use { DocumentText.docx(it) })

                    PreviewType.PPTX ->
                        Preview.Text(a.open(item).use { DocumentText.pptx(it) })

                    PreviewType.XLSX ->
                        Preview.Text(a.open(item).use { DocumentText.xlsx(it) })

                    PreviewType.ODT ->
                        Preview.Text(a.open(item).use { DocumentText.odt(it) })

                    PreviewType.ODS ->
                        Preview.Text(a.open(item).use { DocumentText.odt(it) })

                    PreviewType.ODP ->
                        Preview.Text(a.open(item).use { DocumentText.odp(it) })

                    PreviewType.EPUB ->
                        Preview.Text(a.open(item).use { DocumentText.epub(it) })

                    PreviewType.RTF ->
                        Preview.Text(a.open(item).use { DocumentText.rtf(it) })
                    PreviewType.IMAGE -> decode(cache.materialize(a, item))
                    PreviewType.PDF -> Preview.Pdf(cache.materialize(a, item))
                    PreviewType.AUDIO -> Preview.Media(cache.materialize(a, item), false)
                    PreviewType.VIDEO -> Preview.Media(cache.materialize(a, item), true)
                    PreviewType.UNKNOWN -> unknown(a.open(item).use { it.readUpTo(4096) })
                }
            } catch (e: Exception) { Preview.Error(e.message ?: "Could not read this file.") }
        }
    }

    private fun readText(s: java.io.InputStream) = s.use { String(it.readUpTo(maxText), Charsets.UTF_8) }
    private fun decode(f: File): Preview {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        o.inSampleSize = maxOf(1, maxOf(o.outWidth, o.outHeight) / 2048); o.inJustDecodeBounds = false
        return BitmapFactory.decodeFile(f.path, o)?.let { Preview.Image(it) } ?: Preview.Error("Unsupported image.")
    }
    private fun unknown(b: ByteArray): Preview {
        if (b.isNotEmpty() && b.count { it < 9 || (it in 14..31) } < b.size * 0.02) return Preview.Text(String(b, Charsets.UTF_8))
        val sb = StringBuilder()
        for (i in b.indices step 16) {
            val r = b.slice(i until minOf(i + 16, b.size))
            sb.append("%08x  ".format(i)).append(r.joinToString(" ") { "%02x".format(it) }.padEnd(48)).append(' ')
            sb.append(r.map { if (it in 32..126) it.toInt().toChar() else '.' }.joinToString("")).append('\n')
        }
        return Preview.Unknown(sb.toString())
    }
    private fun parseCsv(t: String, d: Char): List<List<String>> {
        val re = Regex("$d(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)")
        return t.lineSequence().take(2000).map { l -> l.split(re).map { it.trim().removeSurrounding("\"") } }.toList()
    }
}

/** Reads at most [n] bytes (readNBytes is not available before API 33). */
fun java.io.InputStream.readUpTo(n: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192); var left = n
    while (left > 0) { val r = read(buf, 0, minOf(buf.size, left)); if (r < 0) break; out.write(buf, 0, r); left -= r }
    return out.toByteArray()
}

