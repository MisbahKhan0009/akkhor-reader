package dev.akkhor.reader.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.akkhor.reader.data.AkkhorData

/**
 * `akkhor.db`, version 2. Every version's schema is exported to
 * `data/schemas/` and committed, and each migration is tested against
 * the one before it. Version 2 adds what the reader keeps per book and
 * the saved PDF passwords.
 */
@Database(
    entities = [
        BookEntity::class,
        ShelfEntity::class,
        BookShelfEntity::class,
        FolderEntity::class,
        RecentSearchEntity::class,
        PasswordEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
abstract class AkkhorDatabase : RoomDatabase() {
    abstract fun books(): BookDao
    abstract fun shelves(): ShelfDao
    abstract fun folders(): FolderDao
    abstract fun recentSearches(): RecentSearchDao
    abstract fun passwords(): PasswordDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `book` ADD COLUMN `appearance` TEXT")
                db.execSQL("ALTER TABLE `book` ADD COLUMN `layout_key` TEXT")
                db.execSQL("ALTER TABLE `book` ADD COLUMN `screen_counts` TEXT")
                db.execSQL("CREATE TABLE IF NOT EXISTS `password` (`fingerprint` TEXT NOT NULL, `iv` BLOB NOT NULL, `data` BLOB NOT NULL, PRIMARY KEY(`fingerprint`))")
            }
        }

        @Volatile
        private var instance: AkkhorDatabase? = null

        /** The one database of the process. */
        fun get(context: Context): AkkhorDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(context.applicationContext, AkkhorDatabase::class.java, AkkhorData.DATABASE_NAME)
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
    }
}
