package dev.akkhor.reader.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import dev.akkhor.reader.data.db.BookStatus
import dev.akkhor.reader.data.library.LibraryLogic
import dev.akkhor.reader.data.settings.LibraryFilter
import dev.akkhor.reader.data.settings.LibraryLayout
import dev.akkhor.reader.data.settings.SortOrder
import dev.akkhor.reader.design.AkButton
import dev.akkhor.reader.design.AkChip
import dev.akkhor.reader.design.AkSprings
import dev.akkhor.reader.design.AkText
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.LocalReduceMotion

@Composable
internal fun sortName(sort: SortOrder): String = stringResource(
    when (sort) {
        SortOrder.RECENT -> R.string.sort_recent
        SortOrder.TITLE -> R.string.sort_title
        SortOrder.AUTHOR -> R.string.sort_author
        SortOrder.ADDED -> R.string.sort_added
        SortOrder.PROGRESS -> R.string.sort_progress
    },
)

/**
 * Sort and filter (L03): grows from the sort button at the top right
 * (a fade with Remove animations). Changes apply at once. Each section's
 * counts ignore that section's own choice ([LibraryLogic.counts]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SortFilterPanel(
    sort: SortOrder,
    filter: LibraryFilter,
    counts: LibraryLogic.FilterCounts,
    language: String,
    onSort: (SortOrder) -> Unit,
    onFilter: (LibraryFilter) -> Unit,
    onDismiss: () -> Unit,
    layout: LibraryLayout = LibraryLayout.GRID,
    onLayout: (LibraryLayout) -> Unit = {},
) {
    val c = AkTheme.colors
    val reduceMotion = LocalReduceMotion.current
    val shown = remember { MutableTransitionState(false).apply { targetState = true } }
    val title = stringResource(R.string.sort_and_filter)
    Popup(alignment = Alignment.TopEnd, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        val origin = TransformOrigin(1f, 0f)
        AnimatedVisibility(
            visibleState = shown,
            enter = if (reduceMotion) fadeIn() else scaleIn(AkSprings.Lens.spec(), initialScale = 0.6f, transformOrigin = origin) + fadeIn(),
            exit = if (reduceMotion) fadeOut() else scaleOut(targetScale = 0.6f, transformOrigin = origin) + fadeOut(),
        ) {
            val shape = RoundedCornerShape(22.dp)
            Column(
                Modifier
                    .padding(8.dp)
                    .width(300.dp)
                    .heightIn(max = 520.dp)
                    .clip(shape)
                    .background(c.glassSolid, shape)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
                    .semantics { paneTitle = title },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Header(stringResource(R.string.section_layout))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AkChip(stringResource(R.string.layout_grid), layout == LibraryLayout.GRID, { onLayout(LibraryLayout.GRID) })
                    AkChip(stringResource(R.string.layout_list), layout == LibraryLayout.LIST, { onLayout(LibraryLayout.LIST) })
                }
                Header(stringResource(R.string.section_sort))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SortOrder.entries.forEach { s -> AkChip(sortName(s), s == sort, { onSort(s) }) }
                }
                Header(stringResource(R.string.details_format))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    counts.formats.keys.sorted().forEach { f ->
                        val on = f in filter.formats
                        AkChip(
                            "${f.uppercase()} ${LibraryLogic.digits((counts.formats[f] ?: 0).toString(), language)}",
                            on,
                            { onFilter(filter.copy(formats = if (on) filter.formats - f else filter.formats + f)) },
                        )
                    }
                }
                Header(stringResource(R.string.section_status))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        BookStatus.NEW to R.string.label_new,
                        BookStatus.READING to R.string.status_reading,
                        BookStatus.FINISHED to R.string.label_finished,
                    ).forEach { (status, name) ->
                        val on = status in filter.statuses
                        AkChip(
                            "${stringResource(name)} ${LibraryLogic.digits((counts.statuses[status] ?: 0).toString(), language)}",
                            on,
                            { onFilter(filter.copy(statuses = if (on) filter.statuses - status else filter.statuses + status)) },
                        )
                    }
                }
                if (filter.formats.isNotEmpty() || filter.statuses.isNotEmpty()) {
                    AkButton(
                        stringResource(R.string.filter_reset),
                        { onFilter(filter.copy(formats = emptySet(), statuses = emptySet())) },
                        Modifier.padding(top = 8.dp),
                        primary = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun Header(text: String) {
    AkText(text, AkTheme.type.footnote, Modifier.padding(top = 8.dp).semantics { heading() }, color = AkTheme.colors.t2)
}
