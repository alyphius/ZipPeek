package com.workineh.zippeek

import com.workineh.zippeek.core.security.PathGuard
import com.workineh.zippeek.core.zip.Sort
import com.workineh.zippeek.core.zip.ZipBrowser
import com.workineh.zippeek.core.zip.ZipItem
import org.junit.Assert.*
import org.junit.Test

class PathGuardTest {
    @Test fun blocksTraversal() {
        assertNull(PathGuard.safeName("../evil.txt")); assertNull(PathGuard.safeName("a/../../evil"))
        assertNull(PathGuard.safeName("/etc/passwd")); assertNull(PathGuard.safeName("C:\\Windows\\x")); assertNull(PathGuard.safeName("..\\evil"))
    }
    @Test fun allowsNormalPaths() { assertEquals("a/b/c.txt", PathGuard.safeName("a//b/./c.txt")) }
    @Test fun duplicateNames() {
        val used = mutableSetOf<String>()
        assertEquals("a.txt", PathGuard.uniqueName(used, "a.txt")); assertEquals("a (1).txt", PathGuard.uniqueName(used, "a.txt")); assertEquals("a (2).txt", PathGuard.uniqueName(used, "a.txt"))
    }
}

class ZipBrowserTest {
    private fun f(p: String, dir: Boolean = false) = ZipItem(p, p, p.trimEnd('/').substringAfterLast('/'), dir, 10, 5, 0, false)
    private val items = listOf(f("a/b/c.txt"), f("a/d.txt"), f("root.txt"))
    @Test fun rootShowsImpliedFolders() { assertEquals(listOf("a/", "root.txt"), ZipBrowser.children(items, "").map { it.path }) }
    @Test fun nestedFolder() { assertEquals(setOf("a/b/", "a/d.txt"), ZipBrowser.children(items, "a/").map { it.path }.toSet()) }
    @Test fun searchFindsDeepFiles() { assertEquals(listOf("a/b/c.txt"), ZipBrowser.search(items, "c.t").map { it.path }) }
    @Test fun foldersFirst() { assertTrue(ZipBrowser.sort(ZipBrowser.children(items, ""), Sort.NAME).first().isDir) }
}

class ArchiveFormatsTest {
    @Test fun recognisesArchiveNames() {
        listOf("a.zip", "b.RAR", "c.7z", "d.tar", "e.gz", "f.tar.gz", "g.iso", "h.bz2", "i.xz").forEach { assertTrue(it, com.workineh.zippeek.core.zip.ArchiveFormats.isArchiveName(it)) }
        listOf("a.pdf", "b.txt", "c.mp4").forEach { assertFalse(it, com.workineh.zippeek.core.zip.ArchiveFormats.isArchiveName(it)) }
    }
}
