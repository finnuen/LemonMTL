package lemon.mtl.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import lemon.mtl.ui.components.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lemon.mtl.model.FontCatalog
import lemon.mtl.model.FontLibrary
import lemon.mtl.model.Fonts
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/** A face as a Compose family, for drawing a row in it once it is on disk. */
@Composable
fun rememberFontFamily(id: String): FontFamily {
    val context = LocalContext.current
    return remember(id) {
        runCatching {
            when {
                FontCatalog.isLocal(id) -> {
                    val stored = FontCatalog.fileFor(id) ?: return@remember FontFamily.Default
                    val file = java.io.File(stored)
                        .let { if (it.isAbsolute) it else java.io.File(context.filesDir, "fonts/$stored") }
                    FontFamily(Font(file))
                }

                FontLibrary.isLibrary(id) -> {
                    val file = FontLibrary.fileFor(id) ?: return@remember FontFamily.Default
                    FontFamily(Font(file))
                }

                else -> FontFamily.Default
            }
        }.getOrDefault(FontFamily.Default)
    }
}

/**
 * Font select where each name is drawn in its own face, a star marks a
 * favourite, and favourites sort to the top of the list (A-Z inside each
 * group). The library holds a thousand faces, so it is searched rather than
 * scrolled.
 */
@Composable
fun FontPicker(
    value: String,
    fonts: List<String>,
    favorites: Set<String>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onSelect: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
) {
    val colors = LocalLemon.current
    val listState = rememberLazyListState()
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    // A disabled field closes its picker and stays closed if re-enabled (1.388).
    LaunchedEffect(enabled) { if (!enabled) open = false }
    val ordered = remember(fonts, favorites, query, value) {
        val text = query.trim()
        // The current face stays selectable even when it came from the old
        // Hugging Face library rather than from the custom list.
        val choices = if (value.isNotBlank() && value !in fonts) listOf(value) + fonts else fonts
        val matched = if (text.isEmpty()) {
            choices
        } else {
            choices.filter { FontCatalog.label(it).contains(text, ignoreCase = true) }
        }
        matched.sortedWith(
            // Favourites first, then the user's own faces, then the library;
            // A-Z inside each group.
            compareBy(
                { if (it in favorites) 0 else 1 },
                { if (FontCatalog.isLocal(it)) 0 else 1 },
                { FontCatalog.label(it).lowercase() },
            ),
        )
    }

    Box(modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.background)
                .border(1.dp, colors.input, RoundedCornerShape(8.dp))
                .clickable(enabled = enabled) {
                    query = ""
                    open = true
                }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FontName(
                value,
                // The white chip keeps a gap before the chevron; a strip that
                // runs into it reads as a text field that lost its end.
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 24.dp),
                height = 18.dp,
                style = LemonType.body,
                color = colors.foreground,
            )
            Text("▾", style = LemonType.small, color = colors.mutedForeground)
        }
    }

    if (!open || !enabled) return

    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Font", style = LemonType.heading) },
        text = {
            Column(Modifier.heightIn(max = DialogContentMaxHeight)) {
                LemonTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Search ${fonts.size} fonts",
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(
                    Modifier.weight(1f, fill = false).scrollIndicator(listState),
                    state = listState,
                    contentPadding = PaddingValues(start = 14.dp),
                ) {
                    items(ordered, key = { it }) { id ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    open = false
                                    onSelect(id)
                                }
                                .padding(vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(16.dp)) {
                                if (id == value) {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = null,
                                        tint = colors.primary,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            FontName(
                                id,
                                modifier = Modifier.weight(1f),
                                height = 20.dp,
                                color = if (id == value) colors.primary else colors.foreground,
                            )
                            GhostIconButton(
                                icon = if (id in favorites) Icons.Filled.Star else Icons.Filled.StarBorder,
                                contentDescription = if (id in favorites) "Remove font from favourites" else "Add font to favourites",
                                size = 30,
                                tint = if (id in favorites) colors.primary else colors.mutedForeground,
                                onClick = { onToggleFavorite(id) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { open = false }) {
                Text("Close", color = colors.primary)
            }
        },
    )
}
