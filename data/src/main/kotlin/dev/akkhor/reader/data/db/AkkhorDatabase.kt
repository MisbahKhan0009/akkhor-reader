package dev.akkhor.reader.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import dev.akkhor.reader.data.AkkhorData

/**
 * `akkhor.db`, version 1. The schema is exported to `data/schemas/` and
 * committed, so later migrations can be tested against it.
 */
@Database(
    entities = [
        BookEntity::class,
        ShelfEntity::class,
        BookShelfEntity::class,
        FolderEntity::class,
        RecentSearchEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AkkhorDatabase : RoomDatabase() {
    abstract fun books(): BookDao
    abstract fun shelves(): ShelfDao
    abstract fun folders(): FolderDao
    abstract fun recentSearches(): RecentSearchDao

    companion object {
        @Volatile
        private var instance: AkkhorDatabase? = null

        /** The one database of the process. */
        fun get(context: Context): AkkhorDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(context.applicationContext, AkkhorDatabase::class.java, AkkhorData.DATABASE_NAME)
                    .build()
                    .also { instance = it }
            }
    }
}
