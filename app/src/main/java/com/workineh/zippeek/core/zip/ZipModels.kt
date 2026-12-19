package com.workineh.zippeek.core.zip

data class ZipItem(
    val path: String, val raw: String, val name: String, val isDir: Boolean,
    val size: Long, val compressed: Long, val modified: Long, val encrypted: Boolean,
) {
    val ext: String get() = if (isDir) "" else name.substringAfterLast('.', "").lowercase()
}

data class ArchiveInfo(val files: Int, val folders: Int, val size: Long, val compressed: Long, val encrypted: Int, val skipped: Int) {
    val savedPercent: Int get() = if (size > 0) (100 - compressed * 100 / size).toInt().coerceIn(0, 100) else 0
}

enum class Sort { NAME, SIZE, DATE }

class ZipOpenException(message: String, cause: Throwable? = null) : Exception(message, cause)
class EncryptedEntryException(path: String) : Exception("\"$path\" is password protected and cannot be read.")
