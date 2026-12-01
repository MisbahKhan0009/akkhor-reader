package dev.akkhor.reader.notes

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.akkhor.reader.design.BodyText
import dev.akkhor.reader.design.TopLevelScreen

/** Notes (N01). A1 placeholder: the large title and one line. A4 fills it. */
@Composable
fun NotesScreen(title: String, contentPadding: PaddingValues) {
    TopLevelScreen(title, contentPadding) {
        BodyText(stringResource(R.string.notes_placeholder))
    }
}
