package com.workineh.zippeek.core.zip

object ZipBrowser {
    /** Direct children of [dir] ("" for root, otherwise "a/b/"). Folders without explicit entries are synthesised. */
    fun children(items: List<ZipItem>, dir: String): List<ZipItem> {
        val seen = LinkedHashMap<String, ZipItem>()
        for (i in items) {
            if (!i.path.startsWith(dir)) continue
            val rest = i.path.removePrefix(dir)
            if (rest.isEmpty()) continue
            val first = rest.substringBefore('/')
            if (i.isDir || rest.contains('/')) seen.putIfAbsent("$dir$first/", ZipItem("$dir$first/", "$dir$first/", first, true, 0, 0, i.modified, false))
            else seen[i.path] = i
        }
        return seen.values.toList()
    }

    fun search(items: List<ZipItem>, q: String): List<ZipItem> = items.filter { !it.isDir && it.path.contains(q, ignoreCase = true) }

    fun sort(list: List<ZipItem>, sort: Sort): List<ZipItem> {
        val cmp = when (sort) {
            Sort.NAME -> compareBy<ZipItem> { it.name.lowercase() }
            Sort.SIZE -> compareByDescending<ZipItem> { it.size }
            Sort.DATE -> compareByDescending<ZipItem> { it.modified }
        }
        return list.sortedWith(compareByDescending<ZipItem> { it.isDir }.then(cmp))
    }
}
