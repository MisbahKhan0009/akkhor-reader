package dev.akkhor.reader.data

/**
 * The data layer: Room (books, shelves, positions, highlights, notes,
 * sessions), DataStore (settings), the scanner and file access. A1 only
 * declares the module; A2 fills it.
 */
object AkkhorData {
    /** The Room database file, from A2. */
    const val DATABASE_NAME: String = "akkhor.db"
}
