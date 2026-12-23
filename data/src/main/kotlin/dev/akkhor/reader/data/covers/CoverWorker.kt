package dev.akkhor.reader.data.covers

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.akkhor.reader.data.db.AkkhorDatabase
import dev.akkhor.reader.data.db.BookEntity
import dev.akkhor.reader.engine.DrawnSize
import dev.akkhor.reader.engine.Engine
import dev.akkhor.reader.engine.EngineError
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileNotFoundException

/** Where covers live: `files/covers/<fingerprint>.webp`. */
object Covers {
    /** Twice the L01 grid card (167 x 250 dp), in pixels: sharp on most phones, still small. */
    const val WIDTH = 334
    const val HEIGHT = 501

    /** Stored in cover_file when the book has no cover: the card is drawn from the title. */
    const val NONE = ""

    fun dir(context: Context): File = File(context.filesDir, "covers").apply { mkdirs() }

    fun file(context: Context, name: String): File = File(dir(context), name)
}

/**
 * Renders covers after a scan, newest books first: the engine draws the
 * cover into a bitmap twice the card size, saved as WebP (quality 82),
 * with the tint from its lower third. Books without a cover get
 * [Covers.NONE] and a tint from their title. Pages and length are stored
 * on the way (the book is open anyway).
 */
class CoverWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val db = AkkhorDatabase.get(applicationContext)
        // Covers are not in the phone's backup: after a restore they are drawn again.
        db.books().coverFiles().filterNot { Covers.file(applicationContext, it).isFile }.forEach { db.books().forgetCover(it) }
        val books = db.books().needingCovers()
        val bitmap = Bitmap.createBitmap(Covers.WIDTH, Covers.HEIGHT, Bitmap.Config.ARGB_8888)
        try {
            for (id in books) {
                if (isStopped) break
                // Read one at a time: the list can be long, and a row may have changed by now.
                val book = db.books().get(id)?.takeIf { it.coverFile == null && !it.missing } ?: continue
                try {
                    makeCover(db, book, bitmap)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // A file that could not be read now is tried again after
                    // the next scan. A book that will not draw gets the title
                    // card; opening it shows the error.
                    if (!mayPass(e)) noCover(db, book)
                }
            }
            if (!isStopped) sweep(db)
        } finally {
            bitmap.recycle()
        }
        return Result.success()
    }

    /** Whether trying again later can help: the file or its provider did not answer, or memory was short. */
    private fun mayPass(e: Exception): Boolean = when (e) {
        is EngineError -> e is EngineError.Io || e is EngineError.NotFound || e is EngineError.Cancelled
        else -> true
    }

    private suspend fun noCover(db: AkkhorDatabase, book: BookEntity) =
        db.books().setCover(book.id, book.fingerprint, Covers.NONE, CoverTint.fromTitle(book.displayTitle))

    /** Deletes covers no book uses any more: left behind when a book's content changes. New files are left alone. */
    private suspend fun sweep(db: AkkhorDatabase) {
        val used = db.books().coverFiles().toSet()
        val old = System.currentTimeMillis() - 60 * 60 * 1000
        Covers.dir(applicationContext).listFiles()?.forEach { f ->
            if (f.name !in used && f.lastModified() < old) f.delete()
        }
    }

    private suspend fun makeCover(db: AkkhorDatabase, book: BookEntity, bitmap: Bitmap) {
        bitmap.eraseColor(0)
        val drawn: DrawnSize? = when {
            !book.supported -> null
            book.isProtected || book.passwordNeeded -> peekCover(book, bitmap)
            else -> try {
                openCover(db, book, bitmap)
            } catch (e: EngineError) {
                if (mayPass(e)) throw e
                peekCover(book, bitmap)
            }
        }
        if (drawn == null || drawn.width <= 0 || drawn.height <= 0) {
            noCover(db, book)
            return
        }
        val w = drawn.width.coerceAtMost(bitmap.width)
        val h = drawn.height.coerceAtMost(bitmap.height)
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val tint = CoverTint.fromPixels(pixels, w, h)
        val name = (book.fingerprint ?: "book-${book.id}") + ".webp"
        val cropped = Bitmap.createBitmap(bitmap, 0, 0, w, h)
        try {
            val target = Covers.file(applicationContext, name)
            val tmp = File(target.path + ".part")
            tmp.outputStream().use { out ->
                @Suppress("DEPRECATION")
                val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
                cropped.compress(format, 82, out)
            }
            if (!tmp.renameTo(target)) {
                tmp.delete()
                return
            }
        } finally {
            if (cropped !== bitmap) cropped.recycle()
        }
        db.books().setCover(book.id, book.fingerprint, name, tint)
    }

    private suspend fun openCover(db: AkkhorDatabase, book: BookEntity, bitmap: Bitmap): DrawnSize? {
        val draw: suspend (dev.akkhor.reader.engine.Book) -> DrawnSize? = { b ->
            runCatching {
                val info = b.info()
                val pages = if (info.reflowable) null else b.count()
                db.books().setLength(book.id, pages, info.length.takeIf { it > 0 })
            }
            b.renderCover(bitmap)
        }
        return if (!book.path.startsWith("content:")) {
            Engine.withBook(book.path, block = draw)
        } else {
            val pfd = applicationContext.contentResolver.openFileDescriptor(Uri.parse(book.path), "r") ?: throw FileNotFoundException(book.path)
            pfd.use { Engine.withBook(it, book.name, block = draw) }
        }
    }

    private suspend fun peekCover(book: BookEntity, bitmap: Bitmap): DrawnSize? =
        if (!book.path.startsWith("content:")) {
            Engine.renderPeekCover(book.path, bitmap)
        } else {
            val pfd = applicationContext.contentResolver.openFileDescriptor(Uri.parse(book.path), "r") ?: throw FileNotFoundException(book.path)
            pfd.use { Engine.renderPeekCover(it, book.name, bitmap) }
        }
}
