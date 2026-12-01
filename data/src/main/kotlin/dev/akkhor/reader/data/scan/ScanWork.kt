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
import dev.akkhor.reader.data.db.FolderEntity
import dev.akkhor.reader.data.db.ScanRow
import dev.akkhor.reader.data.settings.ScanScope
import dev.akkhor.reader.data.settings.Settings
import dev.akkhor.reader.engine.Engine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File

/** The scanner's Room side. */
class RoomScanStore(private val db: AkkhorDatabase) : ScanStore {
    override suspend fun rows(): List<ScanRow> = db.books().scanRows()
    override suspend fun get(id: Long): BookEntity? = db.books().get(id)
    override suspend fun missingTwin(fingerprint: String, size: Long): BookEntity? = db.books().missingTwin(fingerprint, size)
    override suspend fun write(inserts: List<BookEntity>, updates: List<BookEntity>) = db.books().writeBatch(inserts, updates)
    override suspend fun markMissing(ids: List<Long>) = db.books().markMissing(ids)
    override suspend fun saveFolders(folders: List<FolderEntity>) {
        db.folders().clearFound()
        db.folders().upsert(folders)
    }
}

/** Fingerprint and peek through the engine, for files and for documents in chosen folders. */
class EngineInspector(private val context: Context) : Inspector {
    override suspend fun inspect(file: FoundFile): Inspection {
        if (!file.path.startsWith("content:")) {
            val peek = Engine.peek(file.path)
            val fingerprint = runCatching { Engine.fingerprint(file.path) }.getOrNull()
            return Inspection(fingerprint, peek.formatId, peek.supported, peek.isProtected, peek.needsPassword, peek.title, peek.authors, peek.language, peek.hasCover)
        }
        val pfd = context.contentResolver.openFileDescriptor(Uri.parse(file.path), "r")
            ?: throw java.io.FileNotFoundException(file.path)
        return pfd.use {
            val peek = Engine.peek(it, file.name)
            // A pipe from a streaming provider has no fingerprint (kind 10).
            val fingerprint = runCatching { Engine.fingerprint(it) }.getOrNull()
            Inspection(fingerprint, peek.formatId, peek.supported, peek.isProtected, peek.needsPassword, peek.title, peek.authors, peek.language, peek.hasCover)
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

    /** The roots of the whole-device scan: the phone's storage and any card. */
    fun deviceRoots(context: Context): List<File> {
        val roots = LinkedHashSet<File>()
        @Suppress("DEPRECATION")
        roots += Environment.getExternalStorageDirectory()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.getSystemService(StorageManager::class.java)?.storageVolumes?.forEach { v ->
                v.directory?.let { roots += it }
            }
        }
        return roots.filter { it.isDirectory }
    }

    /** The chosen folders this app still holds a grant for. */
    fun grantedTrees(context: Context): Set<String> =
        context.contentResolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri.toString() }.toSet()
}

private class TreeChild(val id: String, val name: String, val dir: Boolean, val size: Long, val mtime: Long)

/** Walks a chosen folder (SAF tree) with DocumentsContract queries; same skip rules as files. */
class TreeWalker(private val context: Context) {
    fun walk(tree: Uri, formats: Set<String>): Sequence<FoundFile> = sequence {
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
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            val list = ArrayList<TreeChild>()
            runCatching {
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
                }
            }
            if (list.any { !it.dir && it.name == ".nomedia" } && relative.isNotEmpty()) continue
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
        val files: Sequence<FoundFile> = when {
            settings.scope == ScanScope.DEVICE && StorageAccess.hasDeviceAccess(context) ->
                StorageAccess.deviceRoots(context).asSequence().flatMap { ScanRules.walk(it, formats) }
            else -> {
                val granted = StorageAccess.grantedTrees(context)
                val trees = db.folders().chosen().map { it.path }.filter { it in granted }
                trees.asSequence().flatMap { TreeWalker(context).walk(Uri.parse(it), formats) }
            }
        }
        var last = 0L
        val result = Scanner(RoomScanStore(db), EngineInspector(context)).scan(files, full = true) { p ->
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
            val info = infos.lastOrNull() ?: return@map ScanState(running = false, finished = false, books = 0, folders = 0)
            val running = info.state == WorkInfo.State.RUNNING || info.state == WorkInfo.State.ENQUEUED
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
     * Keeps read access to [tree] across restarts, stores it as a chosen
     * folder and makes chosen folders the scan scope.
     */
    suspend fun add(context: Context, tree: Uri) {
        context.contentResolver.takePersistableUriPermission(tree, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val id = DocumentsContract.getTreeDocumentId(tree)
        val label = id.substringAfterLast(':').ifEmpty { id }
        AkkhorDatabase.get(context).folders().upsert(listOf(FolderEntity(path = tree.toString(), label = label, chosenByUser = true)))
        Settings(context).setScope(ScanScope.FOLDERS)
    }

    /**
     * A book opened from Files (L07 "+"): keeps read access, adds it to the
     * library, and returns its row id. Covers follow.
     */
    suspend fun addDocument(context: Context, uri: Uri): Long? {
        runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "book"
        var size = 0L
        var mtime = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { i -> c.getString(i)?.let { name = it } }
                c.getColumnIndex(android.provider.OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
                c.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED).takeIf { it >= 0 && !c.isNull(it) }?.let { mtime = c.getLong(it) }
            }
        }
        val format = ScanRules.formatOf(name) ?: "pdf"
        val file = FoundFile(path = uri.toString(), name = name, folder = "Files", folderKey = "files", extFormat = format, size = size, mtime = mtime)
        val db = AkkhorDatabase.get(context)
        db.books().byPath(file.path)?.let { return it.id }
        Scanner(RoomScanStore(db), EngineInspector(context)).scan(sequenceOf(file), full = false)
        startCoversAfter(context)
        return db.books().byPath(file.path)?.id
    }

    private fun startCoversAfter(context: Context) = Scans.startCovers(context)
}
