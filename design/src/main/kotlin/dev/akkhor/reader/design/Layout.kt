package dev.akkhor.reader.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * A top-level screen: the large title 8 dp under the status bar (L01),
 * then [content], scrolling, ending [contentPadding] above the bottom so
 * nothing hides under the tab bar.
 */
@Composable
fun TopLevelScreen(
    title: String,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(top = 8.dp)
            .padding(contentPadding),
    ) {
        LargeTitle(title)
        Spacer(Modifier.height(12.dp))
        content()
    }
}

/** A section header over a group (kit `.hdr`: 13/18 semibold, secondary). */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    AkText(
        text,
        AkTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
        modifier.padding(start = 32.dp, end = 32.dp, top = 20.dp, bottom = 8.dp).semantics { heading() },
        color = AkTheme.colors.t2,
    )
}

/** A group of rows on glass, 16 dp from the screen edges, 22 dp corners. */
@Composable
fun GlassGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .glass(RoundedCornerShape(22.dp), floating = false),
        content = content,
    )
}

/** One row of a group: a title, an optional line under it, and something at the end. */
@Composable
fun GroupRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    end: @Composable () -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f)) {
            AkText(title, AkTheme.type.body)
            if (subtitle != null) AkText(subtitle, AkTheme.type.subhead, color = AkTheme.colors.t2)
        }
        Box(Modifier.padding(start = 12.dp)) { end() }
    }
}

/** A plain paragraph of interface text, 20 dp from the edges. */
@Composable
fun BodyText(text: String, modifier: Modifier = Modifier) {
    AkText(text, AkTheme.type.body, modifier.padding(horizontal = 20.dp), color = AkTheme.colors.t2)
}

/** The 0.5 dp hairline between rows of a group, inset 16 dp on the leading side. */
@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(
        modifier
            .padding(start = 16.dp)
            .fillMaxWidth()
            .height(0.5.dp)
            .background(AkTheme.colors.separator),
    )
}
