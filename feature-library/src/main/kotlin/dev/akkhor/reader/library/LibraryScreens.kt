package dev.akkhor.reader.library

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.akkhor.reader.design.BodyText
import dev.akkhor.reader.design.TopLevelScreen

/** Library (L01). A1 placeholder: the large title and one line. A2 fills it. */
@Composable
fun LibraryScreen(title: String, contentPadding: PaddingValues) {
    TopLevelScreen(title, contentPadding) {
        BodyText(stringResource(R.string.library_placeholder))
    }
}

/** Archive (A01). A1 placeholder. */
@Composable
fun ArchiveScreen(title: String, contentPadding: PaddingValues) {
    TopLevelScreen(title, contentPadding) {
        BodyText(stringResource(R.string.archive_placeholder))
    }
}
