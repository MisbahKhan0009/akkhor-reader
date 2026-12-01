package dev.akkhor.reader.engine

/**
 * A failed engine call: the engine's error kind (docs/api/android.md in
 * the engine repo, "Rules for every call") and its message in words.
 * Each kind has its own type so screens can match on it: [PasswordNeeded]
 * and [WrongPassword] lead to X10, [Protected] to X01, [Damaged] and
 * [Internal] to X02, [Unsupported] and [UnknownFormat] to X03, [NotFound]
 * to X04, [Io] to X05. [InvalidArgument] is a bug in the app.
 */
sealed class EngineError(
    /** The engine's `lastErrorKind()` for this failure (1 to 12; 0 if none was set). */
    val kind: Int,
    message: String,
) : Exception(message) {
    class Damaged(message: String) : EngineError(DAMAGED, message)
    class Protected(message: String) : EngineError(PROTECTED, message)
    class PasswordNeeded(message: String) : EngineError(PASSWORD_NEEDED, message)
    class WrongPassword(message: String) : EngineError(WRONG_PASSWORD, message)
    class Unsupported(message: String) : EngineError(UNSUPPORTED, message)
    class NotFound(message: String) : EngineError(NOT_FOUND, message)
    class OutOfRange(message: String) : EngineError(OUT_OF_RANGE, message)
    class Cancelled(message: String) : EngineError(CANCELLED, message)
    class UnknownFormat(message: String) : EngineError(UNKNOWN_FORMAT, message)
    class Io(message: String) : EngineError(IO, message)
    class InvalidArgument(message: String) : EngineError(INVALID_ARGUMENT, message)
    class Internal(message: String) : EngineError(INTERNAL, message)

    /** A kind this app does not know (a newer engine), or none set. */
    class Other(kind: Int, message: String) : EngineError(kind, message)

    companion object {
        const val NONE = 0
        const val DAMAGED = 1
        const val PROTECTED = 2
        const val PASSWORD_NEEDED = 3
        const val WRONG_PASSWORD = 4
        const val UNSUPPORTED = 5
        const val NOT_FOUND = 6
        const val OUT_OF_RANGE = 7
        const val CANCELLED = 8
        const val UNKNOWN_FORMAT = 9
        const val IO = 10
        const val INVALID_ARGUMENT = 11
        const val INTERNAL = 12

        /**
         * The error for [kind] with the engine's [message]; [call] names the
         * failed call when the engine gave no message.
         */
        fun of(kind: Int, message: String?, call: String): EngineError {
            val text = message?.takeIf { it.isNotBlank() } ?: "$call failed"
            return when (kind) {
                DAMAGED -> Damaged(text)
                PROTECTED -> Protected(text)
                PASSWORD_NEEDED -> PasswordNeeded(text)
                WRONG_PASSWORD -> WrongPassword(text)
                UNSUPPORTED -> Unsupported(text)
                NOT_FOUND -> NotFound(text)
                OUT_OF_RANGE -> OutOfRange(text)
                CANCELLED -> Cancelled(text)
                UNKNOWN_FORMAT -> UnknownFormat(text)
                IO -> Io(text)
                INVALID_ARGUMENT -> InvalidArgument(text)
                INTERNAL -> Internal(text)
                else -> Other(kind, text)
            }
        }
    }
}
