package dev.akkhor.reader.data.scan

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.akkhor.reader.data.covers.CoverWorker
import dev.akkhor.reader.data.db.AkkhorDatabase
import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.data.db.BookFileUpdate
import dev.akkhor.reader.data.db.FolderEntity
import dev.akkhor.reader.data.db.ScanRow
import dev.akkhor.reader.data.settings.ScanScope
import dev.akkhor.reader.data.settings.Settings
import dev.akkhor.reader.engine.Engine
import dev.akkhor.reader.engine.EngineError
import dev.akkhor.reader.engine.PeekInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File

/** The scanner's Room side. */
class RoomScanStore(private val db: AkkhorDatabase) : ScanStore {
    override suspend fun rows(): List<ScanRow> = db.books().scanRows()
    override suspend fun get(id: Long): BookEntity? = db.books().get(id)
    override suspend fun write(inserts: List<BookEntity>, updates: List<BookFileUpdate>, contentChanged: Collection<Long>) =
        db.books().writeBatch(inserts, updates, contentChanged)
    override suspend fun writeMoves(leaving: Collection<Long>, inserts: List<BookEntity>, updates: List<BookFileUpdate>, contentChanged: Collection<Long>) =
        db.books().writeMoves(leaving, inserts, updates, contentChanged)
    override suspend fun adopt(reader: Long, copy: Long, fingerprint: String) = db.books().adopt(reader, copy, fingerprint)
    override suspend fun setMissing(ids: List<Long>, missing: Boolean) = db.books().setMissing(ids, missing)
    override suspend fun bringBack(id: Long) = db.books().bringBack(id)
    override suspend fun byPath(path: String): Long? = db.books().byPath(path)?.id
    override suspend fun saveFolders(folders: List<FolderEntity>, all: Boolean) =
        if (all) db.folders().replaceFound(folders) else db.folders().upsert(folders)
}

/** Fingerprint and peek through the engine, for files and for documents in chosen folders. */
class EngineInspector(private val context: Context) : Inspector {
    override suspend fun inspect(file: FoundFile): Inspection {
        if (!file.path.startsWith("content:")) {
            return look({ Engine.fingerprint(file.path) }, { Engine.peek(file.path) })
        }
        val pfd = context.contentResolver.openFileDescriptor(Uri.parse(file.path), "r")
            ?: throw java.io.FileNotFoundException(file.path)
        return pfd.use { look({ Engine.fingerprint(it) }, { Engine.peek(it, file.name) }) }
    }

    /**
     * A damaged file has no peek but still has its content's name, and a
     * pipe from a streaming provider has a peek but no fingerprint (kind
     * 10). Only a file that gives neither counts as unreadable.
     */
    private suspend fun look(fingerprint: suspend () -> String, peek: suspend () -> PeekInfo): Inspection {
        val content = try {
            fingerprint()
        } catch (e: EngineError) {
            null
        }
        val p = try {
            peek()
        } catch (e: EngineError) {
            if (content == null) throw e
            return Inspection(content, null, true, false, false, null, emptyList(), null, false)
        }
        return Inspection(content, p.formatId, p.supported, p.isProtected, p.needsPassword, p.title, p.authors, p.language, p.hasCover)
    }
}

/** Whether a file or a document is still there. */
class DevicePresence(private val context: Context) : Presence {
    override suspend fun isThere(path: String): Boolean? {
        if (!path.startsWith("content:")) {
            // Without access the phone hides files from the app: not proof that one is gone.
            return if (File(path).exists()) true else if (StorageAccess.hasDeviceAccess(context)) false else null
        }
        return try {
            context.contentResolver.query(Uri.parse(path), arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)
                ?.use { it.moveToFirst() }
        } catch (e: java.io.FileNotFoundException) {
            false
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: IllegalArgumentException) {
            // How document providers report a document they no longer have.
            if (generateSequence(e as Throwable) { it.cause }.any { it is java.io.FileNotFoundException } || e.message?.contains("FileNotFound") == true) false else null
        } catch (e: Exception) {
            null
        }
    }
}

/** Storage access: what the scanner may read. */
object StorageAccess {
    /** All files access on 30+, the storage permission on 26 to 29. */
    fun hasDeviceAccess(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }

    /**
     * The roots of the whole-device scan: the phone's storage and any
     * card, each once, whatever path the phone gives it.
     */
    fun deviceRoots(context: Context): List<File> {
        val roots = ArrayList<File>()
        @Suppress("DEPRECATION")
        roots += Environment.getExternalStorageDirectory()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.getSystemService(StorageManager::class.java)?.storageVolumes?.forEach { v ->
                v.directory?.let { roots += it }
            }
        } else {
            // Before Android 11 a card is known by the app's own folder on it: <card>/Android/data/<app>/files.
            context.getExternalFilesDirs(null).filterNotNull().forEach { dir ->
                val root = dir.path.substringBefore("/Android/data/", "")
                if (root.isNotEmpty()) roots += File(root)
            }
        }
        return roots.filter { it.isDirectory }.distinctBy { runCatching { it.canonicalPath }.getOrDefault(it.path) }
    }

    /**
     * The plain folder behind a chosen one on the phone's storage or a
     * card, so that with device access its books keep one path. Null for
     * other providers (cloud storage, for example).
     */
    fun folderOf(context: Context, tree: Uri): File? {
        if (tree.authority != "com.android.externalstorage.documents") return null
        val id = DocumentsContract.getTreeDocumentId(tree)
        val volume = id.substringBefore(':')
        val relative = id.substringAfter(':', "")
        @Suppress("DEPRECATION")
        val root = when (volume) {
            "primary" -> Environment.getExternalStorageDirectory()
            "home" -> File(Environment.getExternalStorageDirectory(), "Documents")
            else -> File("/storage/$volume")
        }
        return (if (relative.isEmpty()) root else File(root, relative)).takeIf { it.isDirectory }
    }

    /** The chosen folders this app still holds a grant for. */
    fun grantedTrees(context: Context): Set<String> =
        context.contentResolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri.toString() }.toSet()
}

private class TreeChild(val id: String, val name: String, val dir: Boolean, val size: Long, val mtime: Long)

/** Walks a chosen folder (SAF tree) with DocumentsContract queries; same skip rules as files. */
class TreeWalker(private val context: Context) {
    /**
     * [walked] holds the folders already listed in this scan: a folder
     * chosen inside another chosen one is not listed twice. When any part
     * does not answer, the tree goes to [unlisted].
     */
    fun walk(tree: Uri, formats: Set<String>, unlisted: Unlisted = Unlisted(), walked: MutableSet<String> = HashSet()): Sequence<FoundFile> = sequence {
        val resolver = context.contentResolver
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val rootName = rootId.substringAfterLast(':').substringAfterLast('/').ifEmpty { rootId }
        val stack = ArrayDeque<Triple<String, String, String>>() // document id, label, relative path
        stack.addLast(Triple(rootId, rootName, ""))
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        while (stack.isNotEmpty()) {
            val (docId, label, relative) = stack.removeLast()
            if (!walked.add("${tree.authority}/$docId")) continue
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            val list = ArrayList<TreeChild>()
            val listed = runCatching {
                resolver.query(children, columns, null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val mime = c.getString(2) ?: ""
                        list += TreeChild(
                            id = c.getString(0),
                            name = c.getString(1) ?: "",
                            dir = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                            size = if (c.isNull(3)) 0L else c.getLong(3),
                            mtime = if (c.isNull(4)) 0L else c.getLong(4),
                        )
                    }
                    // A cloud provider may still be fetching the rest.
                    c.extras?.getBoolean(DocumentsContract.EXTRA_LOADING, false) != true
                } ?: false
            }.getOrDefault(false)
            if (!listed) unlisted.tree(tree.toString())
            if (list.any { !it.dir && it.name == ".nomedia" } && relative.isNotEmpty()) {
                // Skipped here, but not when the user chose this very folder.
                walked -= "${tree.authority}/$docId"
                continue
            }
            for (child in list.sortedBy { it.name }) {
                if (child.dir) {
                    val rel = if (relative.isEmpty()) child.name else "$relative/${child.name}"
                    if (!ScanRules.skipFolder(rel, child.name, hasNoMedia = false)) {
                        stack.addLast(Triple(child.id, "$label/${child.name}", rel))
                    }
                } else {
                    val format = ScanRules.formatOf(child.name, formats) ?: continue
                    yield(
                        FoundFile(
                            path = DocumentsContract.buildDocumentUriUsingTree(tree, child.id).toString(),
                            name = child.name,
                            folder = label,
                            folderKey = "$tree#$docId",
                            extFormat = format,
                            size = child.size,
                            mtime = child.mtime,
                            treeUri = tree.toString(),
                        ),
                    )
                }
            }
        }
    }
}

/**
 * The scan as a WorkManager job: the whole device with access, else the
 * chosen folders. Progress (books, folders) is published at most four
 * times a second. Covers follow in [CoverWorker].
 */
class ScanWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        val settings = Settings(context).current()
        val db = AkkhorDatabase.get(context)
        val formats = settings.formats
        val unlisted = Unlisted()
        val device = settings.scope == ScanScope.DEVICE && StorageAccess.hasDeviceAccess(context)
        // The device is the scope but the access is gone: its books stay as
        // they are, and one also found in a chosen folder moves there.
        if (settings.scope == ScanScope.DEVICE && !device) unlisted.allFiles()
        // The phone's own storage may not answer for a moment (starting up, plugged in as a drive).
        @Suppress("DEPRECATION")
        val main = Environment.getExternalStorageDirectory()
        if (!main.isDirectory) unlisted.folder(main.path)
        val granted = StorageAccess.grantedTrees(context)
        val (open, closed) = db.folders().chosen().map { it.path }.partition { it in granted }
        closed.forEach { unlisted.tree(it) }
        val roots = if (device) StorageAccess.deviceRoots(context).toMutableList() else mutableListOf()
        val trees = ArrayList<Uri>()
        // Outer folders first, so a folder chosen inside another adds only what the outer walk skipped.
        for (tree in open.map(Uri::parse).sortedBy { DocumentsContract.getTreeDocumentId(it).length }) {
            val folder = if (device) StorageAccess.folderOf(context, tree) else null
            if (folder != null) roots += folder else trees += tree
        }
        val walked = HashSet<String>()
        val files = roots.asSequence().flatMap { ScanRules.walk(it, formats, unlisted) } +
            trees.asSequence().flatMap { TreeWalker(context).walk(it, formats, unlisted, walked) }
        var last = 0L
        val result = Scanner(RoomScanStore(db), EngineInspector(context), DevicePresence(context)).scan(
            files,
            unlisted,
            canSweep = { !device || StorageAccess.hasDeviceAccess(context) },
        ) { p ->
            val t = System.currentTimeMillis()
            if (p.done || t - last >= 250) {
                last = t
                setProgressAsync(workDataOf(KEY_BOOKS to p.books, KEY_FOLDERS to p.folders))
            }
        }
        Scans.startCovers(context)
        return Result.success(
            workDataOf(
                KEY_BOOKS to result.books,
                KEY_FOLDERS to result.folders,
                KEY_TOP to result.topFolders.take(3).joinToString("\n") { it.first },
                KEY_TOP_COUNTS to result.topFolders.take(3).map { it.second }.toIntArray(),
            ),
        )
    }

    companion object {
        const val KEY_BOOKS = "books"
        const val KEY_FOLDERS = "folders"
        const val KEY_TOP = "top"
        const val KEY_TOP_COUNTS = "top_counts"
    }
}

/** A scan's state for O04 and the Library. */
data class ScanState(
    val running: Boolean,
    val finished: Boolean,
    val books: Int,
    val folders: Int,
    val topFolders: List<Pair<String, Int>> = emptyList(),
)

/** Starting and watching the scan and cover jobs. */
object Scans {
    const val SCAN = "scan"
    const val COVERS = "covers"

    /**
     * Starts a scan. Never more than one: when one is waiting or running,
     * this request is that one.
     */
    fun start(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            SCAN,
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<ScanWorker>().build(),
        )
    }

    /**
     * A scan that begins after this call, also when one is running now:
     * that one has read its list of folders already.
     */
    fun startAgain(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            SCAN,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<ScanWorker>().build(),
        )
    }

    /** Covers after a scan; a new request replaces a waiting one. */
    fun startCovers(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            COVERS,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<CoverWorker>().build(),
        )
    }

    /** The scan's state: counts while it runs, the result when it ends. */
    fun observe(context: Context): Flow<ScanState> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(SCAN).map { infos ->
            // One may run while another waits for it (startAgain).
            val info = infos.firstOrNull { it.state == WorkInfo.State.RUNNING }
                ?: infos.firstOrNull { !it.state.isFinished }
                ?: infos.lastOrNull()
                ?: return@map ScanState(running = false, finished = false, books = 0, folders = 0)
            val running = !info.state.isFinished
            val data = if (info.state.isFinished) info.outputData else info.progress
            val names = data.getString(ScanWorker.KEY_TOP)?.split('\n')?.filter { it.isNotEmpty() } ?: emptyList()
            val counts = data.getIntArray(ScanWorker.KEY_TOP_COUNTS) ?: IntArray(0)
            ScanState(
                running = running,
                finished = info.state == WorkInfo.State.SUCCEEDED,
                books = data.getInt(ScanWorker.KEY_BOOKS, 0),
                folders = data.getInt(ScanWorker.KEY_FOLDERS, 0),
                topFolders = names.mapIndexed { i, n -> n to (counts.getOrNull(i) ?: 0) },
            )
        }
}

/** Folders the user chose (SAF trees) and books opened from Files. */
object ChosenFolders {
    /**
     * Keeps access across restarts: read, and write when the provider
     * gives it. Writing is only for Delete file (L12); without it that one
     * action says it could not be done.
     */
    private fun keepAccess(context: Context, uri: Uri) {
        val read = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
        try {
            context.contentResolver.takePersistableUriPermission(uri, read or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        } catch (e: SecurityException) {
            context.contentResolver.takePersistableUriPermission(uri, read)
        }
    }

    /**
     * Keeps read access to [tree] across restarts and stores it as a
     * chosen folder, scanned together with the device. The scan scope
     * stays what it is: were it changed here, one added folder could hide
     * every book outside it.
     */
    suspend fun add(context: Context, tree: Uri) = withContext(Dispatchers.IO) {
        keepAccess(context, tree)
        val id = DocumentsContract.getTreeDocumentId(tree)
        val label = id.substringAfterLast(':').ifEmpty { id }
        AkkhorDatabase.get(context).folders().upsert(listOf(FolderEntity(path = tree.toString(), label = label, chosenByUser = true)))
    }

    /**
     * A book opened from Files (L07 "+"): keeps read access, adds it to the
     * library, or brings it back when the library has it already
     * ([Scanner.add]), and returns its row id. Covers follow.
     */
    suspend fun addDocument(context: Context, uri: Uri): Long? = withContext(Dispatchers.IO) {
        runCatching { keepAccess(context, uri) }
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "book"
        var size = 0L
        var mtime = 0L
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { i -> c.getString(i)?.let { name = it } }
                    c.getColumnIndex(android.provider.OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
                    c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED).takeIf { it >= 0 && !c.isNull(it) }?.let { mtime = c.getLong(it) }
                }
            }
        }
        val format = ScanRules.formatOf(name) ?: "pdf"
        val file = FoundFile(path = uri.toString(), name = name, folder = "Files", folderKey = "files", extFormat = format, size = size, mtime = mtime)
        val id = Scanner(RoomScanStore(AkkhorDatabase.get(context)), EngineInspector(context), DevicePresence(context)).add(file)
        Scans.startCovers(context)
        id
    }
}
