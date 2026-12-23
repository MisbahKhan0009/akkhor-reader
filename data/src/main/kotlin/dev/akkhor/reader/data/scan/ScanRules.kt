package dev.akkhor.reader.data.scan

import java.io.File

/**
 * The scanner's rules (docs/phases/A2.md, "Scanner"), kept free of
 * Android so they run in JVM tests.
 */
object ScanRules {
    /** Formats the engine reads. */
    val READ: Set<String> = setOf("pdf", "epub", "txt", "mobi", "azw", "azw3", "fb2", "fb2.zip", "cbz")

    /** Formats the engine names but does not read: stored with supported = false (X03). */
    val NAMED_ONLY: Set<String> = setOf("kfx", "cbr", "cb7")

    val ALL: Set<String> = READ + NAMED_ONLY

    /** The book format of a file name by its extension, or null when it is not a book. */
    fun formatOf(name: String, formats: Set<String> = ALL): String? {
        val lower = name.lowercase()
        if (lower.startsWith('.')) return null
        val ext = when {
            lower.endsWith(".fb2.zip") -> "fb2.zip"
            '.' in lower -> lower.substringAfterLast('.')
            else -> return null
        }
        return ext.takeIf { it in formats }
    }

    /** The stored format: the engine's id when it named one, else the extension's. */
    fun storedFormat(extFormat: String, engineFormat: String?): String = when {
        engineFormat != null -> engineFormat
        extFormat == "fb2.zip" -> "fb2"
        extFormat == "azw" || extFormat == "azw3" -> "mobi"
        else -> extFormat
    }

    /**
     * Whether to skip folder [name] at [relative] (its path under the
     * storage root, "/" separated): `Android/data` and `Android/obb`,
     * hidden folders, and folders with a `.nomedia` file ([hasNoMedia]).
     */
    fun skipFolder(relative: String, name: String, hasNoMedia: Boolean): Boolean {
        if (name.startsWith('.')) return true
        if (hasNoMedia) return true
        val r = relative.trim('/').lowercase()
        return r == "android/data" || r == "android/obb"
    }

    /**
     * Folder walker for File trees with All files access or the old storage
     * permission. A folder that cannot be listed goes to [unlisted].
     */
    fun walk(root: File, formats: Set<String> = ALL, unlisted: Unlisted = Unlisted()): Sequence<FoundFile> = sequence {
        val stack = ArrayDeque<File>()
        stack.addLast(root)
        while (stack.isNotEmpty()) {
            val dir = stack.removeLast()
            val children = dir.listFiles()
            if (children == null) {
                unlisted.folder(dir.path)
                continue
            }
            val relative = dir.relativeTo(root).invariantSeparatorsPath
            val label = relative.ifEmpty { root.name }
            for (child in children.sortedBy { it.name }) {
                if (child.isDirectory) {
                    val childRel = if (relative.isEmpty()) child.name else "$relative/${child.name}"
                    val noMedia = File(child, ".nomedia").exists()
                    if (!skipFolder(childRel, child.name, noMedia)) stack.addLast(child)
                } else if (child.isFile) {
                    val format = formatOf(child.name, formats) ?: continue
                    yield(
                        FoundFile(
                            path = child.path,
                            name = child.name,
                            folder = label,
                            folderKey = dir.path,
                            extFormat = format,
                            size = child.length(),
                            mtime = child.lastModified(),
                        ),
                    )
                }
            }
        }
    }
}

/** A book file the walk found. */
data class FoundFile(
    /** A file path, or a document URI for a chosen folder. */
    val path: String,
    val name: String,
    /** The folder shown to people. */
    val folder: String,
    /** The folder's own key (its path or URI): counts per folder. */
    val folderKey: String,
    /** The format by extension ([ScanRules.formatOf]). */
    val extFormat: String,
    val size: Long,
    val mtime: Long,
    /** The chosen folder (SAF tree) the file is in, if any. */
    val treeUri: String? = null,
) {
    /**
     * Whether size and date can tell a changed file. Some providers give
     * neither (stored as 0); such a file is compared by its fingerprint.
     */
    val isDated: Boolean get() = size > 0 && mtime > 0
}
