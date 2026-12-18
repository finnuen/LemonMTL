package lemon.mtl.ui.settings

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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lemon.mtl.ai.CustomEndpoint
import lemon.mtl.ai.Provider
import lemon.mtl.ai.ProviderChoice
import lemon.mtl.domain.literalText
import lemon.mtl.ui.components.AlertDialog
import lemon.mtl.ui.components.DialogContentMaxHeight
import lemon.mtl.ui.components.Text
import lemon.mtl.ui.components.scrollIndicator
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * The first step of Add provider from the fallback window: every provider can
 * be picked, including the main one and one already in the fallback list,
 * because the same provider may run with a different model (Gemini 3.5 main,
 * Gemini 3.1 fallback). The config window sets the model for the new entry;
 * Cancel closes the whole provider flow to Settings, Back returns to the
 * fallback window.
 */
@Composable
internal fun ProviderAddDialog(
    customEndpoints: List<CustomEndpoint>,
    favoriteProviders: Set<String>,
    baseUrlOf: (String) -> String,
    onPick: (String) -> Unit,
    /** Cancel closes the whole provider modal flow back to Settings. */
    onCancel: () -> Unit,
    /** System Back/swipe steps back to the Provider fallback window. */
    onBack: () -> Unit,
) {
    val colors = LocalLemon.current
    val scroll = rememberScrollState()
    val groups = remember(customEndpoints, favoriteProviders) {
        val localIds = customEndpoints.filter { it.local }.map { it.id }.toSet()
        val all = Provider.entries.filter { it != Provider.CUSTOM }.map {
            ProviderChoice(id = it.id, label = it.label, preset = it)
        } + customEndpoints.map {
            ProviderChoice(id = it.id, label = it.name, custom = true)
        }
        // Every provider stays listed: the main provider and one already in
        // the fallback list can be picked again with another model.
        val available = all
        listOf(
            "Favourites" to available.filter { it.id in favoriteProviders },
            "Custom endpoints" to available.filter {
                it.custom && it.id !in favoriteProviders && it.id !in localIds
            },
            "Local endpoints" to available.filter {
                it.custom && it.id !in favoriteProviders && it.id in localIds
            },
            "Presets" to available.filter {
                !it.custom && it.id !in favoriteProviders
            },
        )
    }

    AlertDialog(
        onDismissRequest = onBack,
        title = { Text("Add provider", style = LemonType.heading) },
        text = {
            Column(Modifier.heightIn(max = DialogContentMaxHeight)) {
                Text(
                    "Choose a provider to set its API key and model.",
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                    modifier = Modifier.padding(start = 14.dp),
                )
                Spacer(Modifier.height(6.dp))
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .scrollIndicator(scroll)
                        .padding(start = 14.dp)
                        .verticalScroll(scroll),
                ) {
                    if (groups.all { it.second.isEmpty() }) {
                        Text(
                            "No other providers available.",
                            style = LemonType.small,
                            color = colors.mutedForeground,
                            modifier = Modifier.padding(vertical = 6.dp),
                        )
                    }
                    groups.forEach { (title, rows) ->
                        if (rows.isEmpty()) return@forEach
                        Spacer(Modifier.height(6.dp))
                        Text(title, style = LemonType.tiny, color = colors.mutedForeground)
                        Spacer(Modifier.height(2.dp))
                        rows.forEach { choice ->
                            val custom = choice.custom
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onPick(choice.id) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        literalText(choice.label),
                                        style = LemonType.body,
                                        color = colors.foreground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (custom) {
                                        Text(
                                            literalText(
                                                baseUrlOf(choice.id).ifBlank { "No base URL set" },
                                            ),
                                            style = LemonType.tiny,
                                            color = colors.mutedForeground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onCancel) { Text("Cancel", color = colors.primary) }
        },
        containerColor = colors.popover,
    )
}
