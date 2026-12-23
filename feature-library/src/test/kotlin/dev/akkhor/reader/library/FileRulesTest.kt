package dev.akkhor.reader.library

import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.library.FileRules.Stamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FileRulesTest {
    @Test
    fun typesOtherAppsKnow() {
        assertEquals("application/pdf", FileRules.mime("Notes.PDF"))
        assertEquals("application/zip", FileRules.mime("war.fb2.zip"))
        assertEquals("application/octet-stream", FileRules.mime("noextension"))
        assertEquals("application/pdf", FileRules.commonType(listOf("application/pdf", "application/pdf")))
        assertEquals("application/*", FileRules.commonType(listOf("application/pdf", "application/epub+zip")))
        assertEquals("*/*", FileRules.commonType(listOf("application/pdf", "text/plain")))
    }

    @Test
    fun foldersInTheFilesApp() {
        assertEquals("primary:Books/বাংলা", FileRules.folderDocument("/storage/emulated/0/Books/বাংলা/a.pdf"))
        assertEquals("primary:", FileRules.folderDocument("/storage/emulated/0/a.pdf"))
        assertEquals("1A2B-3C4D:Comics 2024", FileRules.folderDocument("/storage/1A2B-3C4D/Comics 2024/a.cbz"))
        assertNull(FileRules.folderDocument("/data/local/a.pdf"))
        assertEquals("primary:Books", FileRules.parentDocument("primary:Books/a.pdf"))
        assertEquals("primary:", FileRules.parentDocument("primary:a.pdf"))
        assertNull(FileRules.parentDocument("42"))
    }

    @Test
    fun onlyTheFileThePersonWasAskedAboutIsDeleted() {
        val asked = BookEntity(id = 1, path = "/b/a.pdf", name = "a.pdf", folder = "b", format = "pdf", size = 10, mtime = 5, addedAt = 0)
        val same = Stamp(10, 5)
        assertEquals(DeleteResult.DELETED, FileRules.checkDelete(asked, asked, same))
        // A new cover or reading place is not another file.
        assertEquals(DeleteResult.DELETED, FileRules.checkDelete(asked, asked.copy(progress = 0.4, coverFile = "x"), same))
        // The scan moved the row, or read a new file at the old path.
        assertEquals(DeleteResult.CHANGED, FileRules.checkDelete(asked, asked.copy(path = "/c/a.pdf"), same))
        assertEquals(DeleteResult.CHANGED, FileRules.checkDelete(asked, asked.copy(size = 11), Stamp(11, 5)))
        // The file changed and no scan has seen it yet.
        assertEquals(DeleteResult.CHANGED, FileRules.checkDelete(asked, asked, Stamp(10, 6)))
        assertEquals(DeleteResult.CHANGED, FileRules.checkDelete(asked, null, null))
        assertEquals(DeleteResult.NOT_THERE, FileRules.checkDelete(asked, asked, null))
    }
}
