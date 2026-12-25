package lemon.mtl.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import lemon.mtl.ui.components.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import lemon.mtl.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import lemon.mtl.ai.ModelChoice
import lemon.mtl.ai.StageModels
import lemon.mtl.model.GuidanceSource
import lemon.mtl.model.Languages
import lemon.mtl.model.ModelLibrary
import lemon.mtl.model.RunChoices
import lemon.mtl.ai.Providers
import lemon.mtl.domain.RunScope
import lemon.mtl.domain.Untitled
import lemon.mtl.model.Scope
import lemon.mtl.model.Stage
import lemon.mtl.ui.components.NoOverscroll
import lemon.mtl.ui.components.OutlineButton
import lemon.mtl.ui.components.Divider
import lemon.mtl.ui.components.DropUpStartOrDownPosition
import lemon.mtl.ui.components.DropUpPosition
import lemon.mtl.ui.components.DropdownField
import lemon.mtl.ui.components.FieldLabel
import lemon.mtl.ui.components.ModelPicker
import lemon.mtl.ui.components.PrimaryButton
import lemon.mtl.ui.components.RadioRow
import lemon.mtl.ui.components.scrollIndicator
import lemon.mtl.domain.literalText
import lemon.mtl.domain.pluralize
import lemon.mtl.ui.settings.InstructionProfilesDialog
import lemon.mtl.ui.settings.InstructionsEditor
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import lemon.mtl.vm.LemonViewModel
import lemon.mtl.vm.RunStatus
import lemon.mtl.vm.SettingsState
import lemon.mtl.vm.UiState

/**
 * The shared Provider + Provider model controls used by both the project's
 * run sheet and the project-list batch sheet. Provider is single-select: the
 * chosen primary is checked and picking another switches fallback off. The
 * model picker edits that primary provider's model.
 */
@Composable
internal fun ProviderAndModelFields(vm: LemonViewModel, settings: SettingsState) {
    val colors = LocalLemon.current
    val primary = settings.provider
    var open by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val label = if (primary.isBlank()) {
        "Translator is not selected"
    } else {
        Providers.labelOf(primary, settings.customEndpoints)
    }
    val translators = vm.providersWithKey()
    val labels = translators.map { Providers.labelOf(it, settings.customEndpoints) }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val windowWidth = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
    // Each row starts with 16 dp padding, a 22 dp number column and a 12 dp
    // gap; the menu keeps the same 50 dp clear on the right so it fits its
    // labels instead of keeping a fixed width. It opens from the field's left
    // edge (1.446).
    val menuWidth = remember(labels, measurer, density, windowWidth) {
        if (labels.isEmpty()) {
            220.dp
        } else {
            val widest = labels.maxOf { name ->
                measurer.measure(AnnotatedString(name), style = LemonType.body).size.width
            }
            val textWidth = with(density) { widest.toDp() }
            val max = (windowWidth - 24.dp).coerceAtLeast(120.dp)
            (textWidth + 100.dp).coerceIn(140.dp, max)
        }
    }
    FieldLabel("Provider")
    Spacer(Modifier.height(5.dp))
    Box(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.background)
                .border(1.dp, colors.input, RoundedCornerShape(8.dp))
                .clickable { open = true }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                literalText(label),
                style = LemonType.body,
                color = if (primary.isBlank()) colors.mutedForeground else colors.foreground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text("\u25BE", style = LemonType.small, color = colors.mutedForeground)
        }
        if (open) {
            Popup(
                popupPositionProvider = DropUpStartOrDownPosition,
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true),
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = colors.background,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .width(menuWidth)
                        .border(1.dp, colors.border, RoundedCornerShape(8.dp)),
                ) {
                    Column(
                        Modifier
                            .heightIn(max = 360.dp)
                            .scrollIndicator(scroll)
                            .verticalScroll(scroll),
                    ) {
                        if (translators.isEmpty()) {
                            Text(
                                "No API key yet. Add one in Settings \u2192 Provider.",
                                style = LemonType.tiny,
                                color = colors.mutedForeground,
                                modifier = Modifier.padding(12.dp),
                            )
                        } else {
                            translators.forEach { id ->
                                val selected = id == primary
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .clickable {
                                            vm.selectProvider(id)
                                            open = false
                                        }
                                        .padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(Modifier.size(16.dp)) {
                                        if (selected) {
                                            Icon(
                                                Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = colors.primary,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        literalText(Providers.labelOf(id, settings.customEndpoints)),
                                        style = LemonType.body,
                                        color = if (selected) colors.primary else colors.foreground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    FieldLabel("Provider model")
    Spacer(Modifier.height(5.dp))
    if (primary.isBlank()) {
        Text(
            "Select a provider first.",
            style = LemonType.tiny,
            color = colors.mutedForeground,
        )
    } else {
        ModelPicker(
            value = settings.geminiModel,
            models = settings.geminiModels,
            favorites = settings.favoriteModels,
            modifier = Modifier.fillMaxWidth(),
            onSelect = { model -> vm.updateSettings { s -> s.copy(geminiModel = model) } },
            onToggleFavorite = vm::toggleFavoriteModel,
            onRefresh = { vm.listModels { _, _ -> } },
        )
        Text(
            "The list comes from the provider selected above.",
            style = LemonType.tiny,
            color = colors.mutedForeground,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
    Spacer(Modifier.height(10.dp))
}

/**
 * A section title inside a model drop-up (`Detector`, `Bubble detector`).
 *
 * It is a disabled `DropdownMenuItem`, not a padded `Text`, so it takes the
 * same height and horizontal padding as a model row; a plain label made the
 * gaps above and below it visibly smaller than the rows' (1.225).
 */
@Composable
internal fun ModelSectionLabel(text: String) {
    val colors = LocalLemon.current
    DropdownMenuItem(
        text = {
            Text(
                text,
                style = LemonType.body,
                color = colors.mutedForeground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        onClick = {},
        enabled = false,
    )
}

/**
 * One row of a model drop-up: the name, its size when it has files, and a tick
 * when it is the selected one. Shared by the stage models and the bubble models
 * under the divider (1.225).
 */
@Composable
internal fun ModelMenuItem(
    choice: ModelChoice,
    selected: Boolean,
    onPick: () -> Unit,
) {
    val colors = LocalLemon.current
    val bytes = ModelLibrary.entriesNamed(choice.files).sumOf { it.bytes }
    DropdownMenuItem(
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    choice.name,
                    style = LemonType.body,
                    color = if (selected) colors.primary else colors.foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (bytes > 0) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        ModelLibrary.sizeLabel(bytes),
                        style = LemonType.small,
                        color = colors.mutedForeground,
                        maxLines = 1,
                    )
                }
            }
        },
        trailingIcon = {
            if (selected) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(15.dp),
                )
            } else {
                // Keep the name-and-size column the same width on every row.
                Spacer(Modifier.size(15.dp))
            }
        },
        onClick = onPick,
    )
}
