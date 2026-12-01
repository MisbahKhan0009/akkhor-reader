package dev.akkhor.reader.settings

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.akkhor.reader.design.AkIcon
import dev.akkhor.reader.design.AkIcons
import dev.akkhor.reader.design.AkText
import dev.akkhor.reader.design.AkTheme
import dev.akkhor.reader.design.GlassGroup
import dev.akkhor.reader.design.GroupRow
import dev.akkhor.reader.design.Hairline
import dev.akkhor.reader.design.SectionHeader
import dev.akkhor.reader.design.TopLevelScreen
import dev.akkhor.reader.design.pressScale

/**
 * Settings (T01). A1 has the interface language (T02: applies at once,
 * each choice written in its own language) and the versions (T07).
 */
@Composable
fun SettingsScreen(
    title: String,
    contentPadding: PaddingValues,
    language: String,
    languages: List<String>,
    onLanguage: (String) -> Unit,
    appVersion: String,
    engineVersion: String?,
    engineChecked: Boolean,
) {
    TopLevelScreen(title, contentPadding) {
        SectionHeader(stringResource(R.string.settings_app_language))
        GlassGroup(Modifier.selectableGroup()) {
            languages.forEachIndexed { i, tag ->
                if (i > 0) Hairline()
                LanguageRow(tag, selected = tag == language, onClick = { onLanguage(tag) })
            }
        }
        AkText(
            stringResource(R.string.settings_language_note),
            AkTheme.type.footnote,
            Modifier.padding(start = 32.dp, end = 32.dp, top = 8.dp),
            color = AkTheme.colors.t2,
        )
        SectionHeader(stringResource(R.string.settings_about))
        GlassGroup {
            GroupRow(stringResource(R.string.about_app), end = { Value(appVersion) })
            Hairline()
            GroupRow(
                stringResource(R.string.about_engine),
                end = {
                    Value(
                        when {
                            engineVersion != null -> engineVersion
                            engineChecked -> stringResource(R.string.about_engine_unavailable)
                            else -> ""
                        },
                    )
                },
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun LanguageRow(tag: String, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    GroupRow(
        title = nativeName(tag),
        subtitle = englishName(tag),
        modifier = Modifier
            .pressScale(interaction, pressedScale = 0.98f)
            .selectable(selected, interaction, indication = null, role = Role.RadioButton, onClick = onClick),
        end = { if (selected) AkIcon(AkIcons.Check, AkTheme.colors.accentInk) },
    )
}

@Composable
private fun Value(text: String) {
    AkText(text, AkTheme.type.body, color = AkTheme.colors.t2, maxLines = 1)
}

/** Each language in its own script (T02), whatever the interface language. */
private fun nativeName(tag: String): String = when (tag) {
    "bn" -> "বাংলা"
    "hi" -> "हिन्दी"
    else -> "English"
}

/** The English name under it, as on T02. */
private fun englishName(tag: String): String? = when (tag) {
    "bn" -> "Bangla"
    "hi" -> "Hindi"
    else -> null
}
