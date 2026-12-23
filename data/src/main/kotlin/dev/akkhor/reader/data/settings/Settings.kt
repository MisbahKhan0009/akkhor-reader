package dev.akkhor.reader.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Library sort (L03). */
enum class SortOrder { RECENT, TITLE, AUTHOR, ADDED, PROGRESS }

/** Library layout: cover grid (L01) or list (L13). */
enum class LibraryLayout { GRID, LIST }

/** Where the scanner looks: the whole device (All files access) or folders the user chose. */
enum class ScanScope { DEVICE, FOLDERS }

/** Library filters (L03); empty sets mean "all". */
data class LibraryFilter(
    val formats: Set<String> = emptySet(),
    val statuses: Set<String> = emptySet(),
    val shelfId: Long? = null,
)

/** The settings the app keeps; later phases add theirs. */
data class AppSettings(
    val onboardingDone: Boolean = false,
    val sort: SortOrder = SortOrder.RECENT,
    val filter: LibraryFilter = LibraryFilter(),
    val layout: LibraryLayout = LibraryLayout.GRID,
    val formats: Set<String> = ScanFormats.DEFAULT,
    val scope: ScanScope = ScanScope.DEVICE,
    /** The reader's look for books without their own (JSON, written by :feature-reader). */
    val readerAppearance: String? = null,
    /** Whether the tap zones were explained once (R10). */
    val readerTipShown: Boolean = false,
)

/** The formats the scanner looks for by default. */
object ScanFormats {
    val DEFAULT: Set<String> = setOf("pdf", "epub", "txt", "mobi", "azw", "azw3", "fb2", "fb2.zip", "cbz", "kfx", "cbr", "cb7")
}

private val Context.store: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * Settings in DataStore. The interface language is not here: Android 13
 * and later keep it as the per-app language, older ones in the app's
 * own small store (AppLanguage in :app), read before any screen.
 */
class Settings(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.store)

    private object Keys {
        val onboardingDone = booleanPreferencesKey("onboarding_done")
        val sort = stringPreferencesKey("sort")
        val filterFormats = stringSetPreferencesKey("filter_formats")
        val filterStatuses = stringSetPreferencesKey("filter_statuses")
        val filterShelf = stringPreferencesKey("filter_shelf")
        val layout = stringPreferencesKey("layout")
        val formats = stringSetPreferencesKey("scan_formats")
        val scope = stringPreferencesKey("scan_scope")
        val readerAppearance = stringPreferencesKey("reader_appearance")
        val readerTipShown = booleanPreferencesKey("reader_tip_shown")
    }

    val flow: Flow<AppSettings> = store.data.map { p ->
        AppSettings(
            onboardingDone = p[Keys.onboardingDone] ?: false,
            sort = enumOr(p[Keys.sort], SortOrder.RECENT),
            filter = LibraryFilter(
                formats = p[Keys.filterFormats] ?: emptySet(),
                statuses = p[Keys.filterStatuses] ?: emptySet(),
                shelfId = p[Keys.filterShelf]?.toLongOrNull(),
            ),
            layout = enumOr(p[Keys.layout], LibraryLayout.GRID),
            formats = p[Keys.formats] ?: ScanFormats.DEFAULT,
            scope = enumOr(p[Keys.scope], ScanScope.DEVICE),
            readerAppearance = p[Keys.readerAppearance],
            readerTipShown = p[Keys.readerTipShown] ?: false,
        )
    }

    suspend fun current(): AppSettings = flow.first()

    suspend fun setOnboardingDone(done: Boolean) = store.edit { it[Keys.onboardingDone] = done }

    suspend fun setSort(sort: SortOrder) = store.edit { it[Keys.sort] = sort.name }

    suspend fun setLayout(layout: LibraryLayout) = store.edit { it[Keys.layout] = layout.name }

    suspend fun setScope(scope: ScanScope) = store.edit { it[Keys.scope] = scope.name }

    suspend fun setReaderAppearance(json: String) = store.edit { it[Keys.readerAppearance] = json }

    suspend fun setReaderTipShown(shown: Boolean) = store.edit { it[Keys.readerTipShown] = shown }

    suspend fun setFormats(formats: Set<String>) = store.edit { it[Keys.formats] = formats }

    suspend fun setFilter(filter: LibraryFilter) = store.edit {
        it[Keys.filterFormats] = filter.formats
        it[Keys.filterStatuses] = filter.statuses
        if (filter.shelfId == null) it.remove(Keys.filterShelf) else it[Keys.filterShelf] = filter.shelfId.toString()
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default
}
