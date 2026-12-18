package lemon.mtl.ui.components

import lemon.mtl.domain.literalText
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import lemon.mtl.ui.components.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

/**
 * Model select with a search box and stars: providers such as OpenRouter offer
 * hundreds of models, so the list filters as you type and favourites stay on
 * top (A-Z inside each group).
 */
@Composable
fun ModelPicker(
    value: String,
    models: List<String>,
    favorites: Set<String>,
    modifier: Modifier = Modifier,
    placeholder: String = "Select a model",
    onSelect: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onRefresh: () -> Unit = {},
) {
    val colors = LocalLemon.current
    val listState = rememberLazyListState()
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    Box(modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.background)
                .border(1.dp, colors.input, RoundedCornerShape(8.dp))
                .clickable {
                    query = ""
                    open = true
                }
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                literalText(value.ifBlank { placeholder }),
                style = LemonType.body,
                color = if (value.isBlank()) colors.mutedForeground else colors.foreground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text("▾", style = LemonType.small, color = colors.mutedForeground)
        }
    }

    if (!open) return

    val filtered = remember(models, favorites, query) {
        val needle = query.trim().lowercase()
        models
            .filter { needle.isEmpty() || it.lowercase().contains(needle) }
            .sortedWith(compareBy({ if (it in favorites) 0 else 1 }, { it.lowercase() }))
    }

    AlertDialog(
        onDismissRequest = {
            open = false
            query = ""
        },
        title = { Text("Model", style = LemonType.heading) },
        text = {
            androidx.compose.foundation.layout.Column(Modifier.heightIn(max = DialogContentMaxHeight)) {
                LemonTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Search models",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                // A custom endpoint may have no list to fetch, and a provider
                // may serve a model its /models does not name: what is typed in
                // the search field can be taken as the answer.
                val typed = query.trim()
                if (typed.isNotEmpty() && models.none { it.equals(typed, ignoreCase = true) }) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                open = false
                                query = ""
                                onSelect(typed)
                            }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Use **${literalText(typed)}**",
                            style = LemonType.body,
                            color = colors.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (models.isEmpty()) {
                    Text(
                        "No models listed yet. Type a model name above, or tap **Refresh** to fetch the list.",
                        style = LemonType.small,
                        color = colors.mutedForeground,
                    )
                } else {
                    LazyColumn(
                        Modifier.weight(1f, fill = false).scrollIndicator(listState),
                        state = listState,
                        contentPadding = PaddingValues(start = 14.dp),
                    ) {
                        items(filtered, key = { it }) { model ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        open = false
                                        query = ""
                                        onSelect(model)
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.size(16.dp)) {
                                    if (model == value) {
                                        Icon(
                                            Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = colors.primary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    literalText(model),
                                    style = LemonType.body,
                                    color = if (model == value) colors.primary else colors.foreground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                GhostIconButton(
                                    icon = if (model in favorites) Icons.Filled.Star else Icons.Filled.StarBorder,
                                    contentDescription = if (model in favorites) "Remove model from favourites" else "Add model to favourites",
                                    size = 30,
                                    tint = if (model in favorites) colors.primary else colors.mutedForeground,
                                    onClick = { onToggleFavorite(model) },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = onRefresh) {
                    Text("Refresh", color = colors.primary)
                }
                TextButton(onClick = {
                    open = false
                    query = ""
                }) {
                    Text("Close", color = colors.primary)
                }
            }
        },
    )
}
