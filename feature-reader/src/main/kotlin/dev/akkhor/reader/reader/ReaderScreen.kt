package dev.akkhor.reader.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.akkhor.reader.design.AkIcons
import dev.akkhor.reader.design.BevelButton
import dev.akkhor.reader.design.GlassBackdrop

/**
 * The reader (R01 to R11) arrives in A3. A1 placeholder: the bottom row's
 * two 56 dp bevel arrows (decision 1: previous centred at x 44, next at
 * x 346, 34 dp above the bottom) over an empty page.
 */
@Composable
fun ReaderScreen(
    previousLabel: String,
    nextLabel: String,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassBackdrop(
        modifier = modifier.fillMaxSize(),
        overlay = {
            BevelButton(
                AkIcons.ChevronLeft,
                previousLabel,
                onPrevious,
                Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 16.dp, bottom = 10.dp),
            )
            BevelButton(
                AkIcons.ChevronRight,
                nextLabel,
                onNext,
                Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 16.dp, bottom = 10.dp),
            )
        },
    ) {
        Box(Modifier.fillMaxSize())
    }
}
