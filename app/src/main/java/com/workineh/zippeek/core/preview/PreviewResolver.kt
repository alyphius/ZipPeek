package com.workineh.zippeek.core.preview

import android.content.Context
import android.webkit.MimeTypeMap
import com.workineh.zippeek.core.zip.Archive
import com.workineh.zippeek.core.zip.ZipItem
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

enum class PreviewType { TEXT, JSON, CSV, HTML, IMAGE, PDF, AUDIO, VIDEO, DOCX, PPTX, XLSX, ODT, ODS, ODP, EPUB, RTF, UNKNOWN }

object PreviewResolver {
    private val groups = mapOf(
        PreviewType.IMAGE to "png jpg jpeg gif webp bmp ico heic avif",
        PreviewType.AUDIO to "mp3 wav ogg m4a aac flac opus amr",
        PreviewType.VIDEO to "mp4 webm mkv 3gp mov",
        PreviewType.PDF to "pdf",
        PreviewType.DOCX to "docx",
        PreviewType.PPTX to "pptx",
        PreviewType.XLSX to "xlsx",
        PreviewType.ODT to "odt",
        PreviewType.ODS to "ods",
        PreviewType.ODP to "odp",
        PreviewType.EPUB to "epub",
        PreviewType.RTF to "rtf",
        PreviewType.JSON to "json",
        PreviewType.CSV to "csv tsv",
        PreviewType.HTML to "html htm",
        PreviewType.TEXT to "txt md log xml yaml yml toml ini cfg conf properties kt java py js ts c cpp h cs go rs rb php sh sql swift dart gradle css srt",
    )
    private val byExt = HashMap<String, PreviewType>().also { m -> groups.forEach { (t, s) -> s.split(' ').forEach { m[it] = t } } }
    fun typeOf(ext: String) = byExt[ext] ?: PreviewType.UNKNOWN

    /** Executable or installable content is never handed to other apps. */
    val blockedOpenWith = setOf("apk", "exe", "bat", "cmd", "sh", "dex", "jar", "msi", "com", "scr", "apks", "xapk")
    fun mime(ext: String) = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
}

object DocxText {
    fun extract(input: InputStream): String {
        ZipInputStream(input).use { z ->
            var e = z.nextEntry
            while (e != null) {
                if (e.name == "word/document.xml") {
                    return z.readBytes().toString(Charsets.UTF_8)
                        .replace("</w:p>", "\n").replace(Regex("<[^>]+>"), "")
                        .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&").trim()
                }
                e = z.nextEntry
            }
        }
        return ""
    }
}

object DocumentText {

    private fun zipEntries(input: InputStream, accept: (String) -> Boolean): List<Pair<String, ByteArray>> {
        val result = mutableListOf<Pair<String, ByteArray>>()
        ZipInputStream(input).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && accept(entry.name)) {
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val count = zip.read(buffer)
                        if (count <= 0) break
                        total += count
                        if (total > 5 * 1024 * 1024) break
                        output.write(buffer, 0, count)
                    }
                    result.add(entry.name to output.toByteArray())
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return result
    }

    private fun xmlText(bytes: ByteArray): String {
        val parser = android.util.Xml.newPullParser()
        parser.setInput(java.io.ByteArrayInputStream(bytes), "UTF-8")

        val result = StringBuilder()
        var event = parser.eventType

        while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            when (event) {
                org.xmlpull.v1.XmlPullParser.TEXT,
                org.xmlpull.v1.XmlPullParser.CDSECT -> {
                    result.append(parser.text)
                }

                org.xmlpull.v1.XmlPullParser.END_TAG -> {
                    if (parser.name in setOf("p", "h", "tr", "li")) {
                        result.append('\n')
                    }
                }
            }
            event = parser.next()
        }

        return result.toString()
            .replace(Regex("[\\t ]+"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }

    fun docx(input: InputStream): String {
        val entry = zipEntries(input) { it == "word/document.xml" }.firstOrNull()
            ?: return "No readable Word document text found."
        return xmlText(entry.second).ifBlank { "No readable Word document text found." }
    }

    fun pptx(input: InputStream): String {
        val slides = zipEntries(input) {
            Regex("ppt/slides/slide[0-9]+\\.xml").matches(it)
        }.sortedBy {
            Regex("slide([0-9]+)\\.xml").find(it.first)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        }

        if (slides.isEmpty()) return "No readable PowerPoint slides found."

        return slides.mapIndexed { index, entry ->
            "SLIDE ${index + 1}\n${xmlText(entry.second)}"
        }.joinToString("\n\n")
    }

    fun odt(input: InputStream): String {
        val entry = zipEntries(input) { it == "content.xml" }.firstOrNull()
            ?: return "No readable OpenDocument text found."
        return xmlText(entry.second).ifBlank { "No readable document text found." }
    }

    fun odp(input: InputStream): String = odt(input)

    fun epub(input: InputStream): String {
        val chapters = zipEntries(input) {
            val lower = it.lowercase()
            (lower.endsWith(".xhtml") || lower.endsWith(".html") || lower.endsWith(".htm")) &&
                !lower.startsWith("meta-inf/")
        }.sortedBy { it.first.lowercase() }

        if (chapters.isEmpty()) return "No readable EPUB chapters found."

        return chapters.map { entry ->
            val html = entry.second.toString(Charsets.UTF_8)
            val text = android.text.Html.fromHtml(
                html,
                android.text.Html.FROM_HTML_MODE_COMPACT
            ).toString().trim()
            text
        }.filter { it.isNotBlank() }.joinToString("\n\n")
            .ifBlank { "No readable EPUB text found." }
    }

    fun xlsx(input: InputStream): String {
        val entries = zipEntries(input) {
            it == "xl/sharedStrings.xml" ||
                Regex("xl/worksheets/sheet[0-9]+\\.xml").matches(it)
        }.toMap()

        fun parseXml(bytes: ByteArray, onEvent: (Int, org.xmlpull.v1.XmlPullParser) -> Unit) {
            val parser = android.util.Xml.newPullParser()
            parser.setInput(java.io.ByteArrayInputStream(bytes), "UTF-8")
            var event = parser.eventType
            while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                onEvent(event, parser)
                event = parser.next()
            }
        }

        val shared = mutableListOf<String>()
        entries["xl/sharedStrings.xml"]?.let { bytes ->
            var value = StringBuilder()
            var inItem = false
            parseXml(bytes) { event, parser ->
                when (event) {
                    org.xmlpull.v1.XmlPullParser.START_TAG ->
                        if (parser.name == "si") {
                            inItem = true
                            value = StringBuilder()
                        }
                    org.xmlpull.v1.XmlPullParser.TEXT ->
                        if (inItem) value.append(parser.text)
                    org.xmlpull.v1.XmlPullParser.END_TAG ->
                        if (parser.name == "si") {
                            shared.add(value.toString())
                            inItem = false
                        }
                }
            }
        }

        val sheets = entries.filterKeys {
            Regex("xl/worksheets/sheet[0-9]+\\.xml").matches(it)
        }.toSortedMap()

        if (sheets.isEmpty()) return "No readable Excel worksheets found."

        fun columnIndex(reference: String): Int {
            val letters = reference.takeWhile { it.isLetter() }.uppercase()
            var result = 0
            for (char in letters) result = result * 26 + (char - 'A' + 1)
            return (result - 1).coerceAtLeast(0)
        }

        val output = StringBuilder()

        sheets.forEach { (sheetName, bytes) ->
            output.append(sheetName.substringAfterLast('/').removeSuffix(".xml"))
                .append('\n')

            var currentRow = mutableMapOf<Int, String>()
            var cellReference = ""
            var cellType = ""
            var cellValue = StringBuilder()
            var captureValue = false

            fun finishCell() {
                val raw = cellValue.toString()
                val value = when (cellType) {
                    "s" -> raw.toIntOrNull()?.let { shared.getOrNull(it) } ?: raw
                    "b" -> if (raw == "1") "TRUE" else "FALSE"
                    else -> raw
                }
                if (cellReference.isNotBlank()) {
                    currentRow[columnIndex(cellReference)] = value
                }
            }

            fun finishRow() {
                if (currentRow.isNotEmpty()) {
                    val maxColumn = currentRow.keys.maxOrNull() ?: 0
                    output.append((0..maxColumn).joinToString("\t") {
                        currentRow[it].orEmpty()
                    }).append('\n')
                }
                currentRow = mutableMapOf()
            }

            parseXml(bytes) { event, parser ->
                when (event) {
                    org.xmlpull.v1.XmlPullParser.START_TAG -> when (parser.name) {
                        "row" -> currentRow = mutableMapOf()
                        "c" -> {
                            cellReference = parser.getAttributeValue(null, "r") ?: ""
                            cellType = parser.getAttributeValue(null, "t") ?: ""
                            cellValue = StringBuilder()
                        }
                        "v", "t" -> captureValue = true
                    }

                    org.xmlpull.v1.XmlPullParser.TEXT ->
                        if (captureValue) cellValue.append(parser.text)

                    org.xmlpull.v1.XmlPullParser.END_TAG -> when (parser.name) {
                        "v", "t" -> captureValue = false
                        "c" -> finishCell()
                        "row" -> finishRow()
                    }
                }
            }

            output.append('\n')
        }

        return output.toString().trim().ifBlank {
            "No readable Excel cell values found."
        }
    }
    fun rtf(input: InputStream): String {
        val raw = input.use { it.readBytes().toString(Charsets.UTF_8) }
        return raw
            .replace(Regex("\\\\'[0-9a-fA-F]{2}"), " ")
            .replace(Regex("\\\\par[d]?\\b"), "\n")
            .replace(Regex("\\\\line\\b"), "\n")
            .replace(Regex("\\\\tab\\b"), "\t")
            .replace(Regex("\\\\[a-zA-Z]+-?[0-9]* ?"), "")
            .replace(Regex("[{}]"), "")
            .replace("\\\\", "\\")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }
}
/** Temporary files for formats that need random access (PDF, media) or an external app. */
@Singleton
class CacheManager @Inject constructor(@ApplicationContext private val ctx: Context) {
    private val dir get() = File(ctx.cacheDir, "preview").also { it.mkdirs() }

    fun materialize(a: Archive, item: ZipItem): File {
        val f = File(dir, "${item.path.hashCode().toUInt()}_" + item.name.replace(Regex("[^A-Za-z0-9._-]"), "_"))
        if (!f.exists()) a.open(item).use { i -> f.outputStream().use { o -> i.copyTo(o) } }
        return f
    }
    fun sizeBytes(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0L
    fun clear() { dir.listFiles()?.forEach { it.delete() } }
}



