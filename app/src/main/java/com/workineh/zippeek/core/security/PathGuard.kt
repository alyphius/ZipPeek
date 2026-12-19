package com.workineh.zippeek.core.security

/** ZIP Slip protection and duplicate-name handling. */
object PathGuard {
    /** Returns a safe relative path, or null if the name is absolute or escapes the destination. */
    fun safeName(raw: String): String? {
        val n = raw.replace('\\', '/')
        if (n.startsWith("/") || Regex("^[A-Za-z]:").containsMatchIn(n)) return null
        val parts = n.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.any { it == ".." } || parts.isEmpty()) return null
        return parts.joinToString("/")
    }

    /** Adds " (1)", " (2)" ... before the extension until the name is unused, then records it. */
    fun uniqueName(used: MutableSet<String>, name: String): String {
        var candidate = name
        var i = 1
        val dot = name.lastIndexOf('.').takeIf { it > name.lastIndexOf('/') + 1 } ?: name.length
        while (!used.add(candidate)) candidate = name.substring(0, dot) + " (${i++})" + name.substring(dot)
        return candidate
    }
}
