package lemon.mtl.ui.start

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import lemon.mtl.ui.components.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import lemon.mtl.ui.components.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import lemon.mtl.data.ProjectRepository
import lemon.mtl.model.ModelLibrary
import lemon.mtl.model.Project
import lemon.mtl.model.ProjectGroup
import lemon.mtl.model.ProjectSort
import lemon.mtl.model.languages
import lemon.mtl.model.sortedGroups
import lemon.mtl.export.ExportFormat
import lemon.mtl.export.ExportImageFormat
import lemon.mtl.ui.components.CountPill
import lemon.mtl.ui.components.DeleteSelectedDialog
import lemon.mtl.ui.components.DialogContentMaxHeight
import lemon.mtl.ui.components.DropUpOrDownPosition
import lemon.mtl.ui.components.FieldLabel
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.RowTick
import lemon.mtl.ui.components.LemonTextField
import lemon.mtl.ui.components.OutlineButton
import lemon.mtl.ui.components.PrimaryButton
import lemon.mtl.ui.components.ReservedHeightBox
import lemon.mtl.ui.components.SelectRangeDialog
import lemon.mtl.ui.components.SortMenu
import lemon.mtl.ui.components.dragSelectItem
import lemon.mtl.ui.components.dragSelectSurface
import lemon.mtl.ui.components.rememberDragSelect
import lemon.mtl.ui.components.scrollIndicator
import lemon.mtl.ui.editor.InferenceSheet
import lemon.mtl.ui.components.Divider
import lemon.mtl.ui.editor.ProcessingPanel
import lemon.mtl.domain.ListSelection
import lemon.mtl.domain.RenameTarget
import lemon.mtl.domain.ReplaceScope
import lemon.mtl.domain.groupLanguageSummary
import lemon.mtl.domain.literalText
import lemon.mtl.domain.pluralize
import lemon.mtl.domain.selectionNoun
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon
import lemon.mtl.vm.LemonViewModel
import lemon.mtl.vm.RunStatus
import lemon.mtl.vm.SettingsState
import java.io.File
import lemon.mtl.vm.UiState

/**
 * `30-12-2026, 23:59`, the stamp under a project's details.
 *
 * One formatter for the list; it is only ever used from composition, on the
 * main thread, which is what makes a shared SimpleDateFormat safe here.
 */
internal val openStamp =
    java.text.SimpleDateFormat("dd-MM-yyyy, HH:mm", java.util.Locale.getDefault())

internal fun openLabel(at: Long): String = openStamp.format(java.util.Date(at))

/**
 * One archived or recycled project in the search results: tick, name, page
 * count, category and Translated mark, then the three-dot menu. A ticked row's
 * menu acts on every ticked entry of its category; an unticked row acts on
 * itself. Archived offers Restore only; recycled adds Delete forever.
 */
@Composable
internal fun SearchResultRow(
    name: String,
    pages: Int,
    language: String,
    indicator: String,
    translated: Boolean,
    ticked: Boolean,
    onToggle: () -> Unit,
    selectionCount: Int,
    onRestore: () -> Unit,
    onDelete: (() -> Unit)?,
    /** Opens a project read-only, or a group's window, from a search result (1.492, 1.493). */
    onOpen: (() -> Unit)? = null,
    isGroup: Boolean = false,
    projectCount: Int = 0,
) {
    val colors = LocalLemon.current
    var menuOpen by remember { mutableStateOf(false) }
    val several = ticked && selectionCount > 1
    val many = if (isGroup) {
        pluralize(selectionCount, "entry", "entries")
    } else {
        pluralize(selectionCount, "project", "projects")
    }
    // Archived reads blue and Recycle bin red, so the category is visible at a
    // glance even beside the Translated mark (1.444).
    val indicatorColor = if (indicator == "Archived") colors.info else colors.destructive
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(onOpen?.let { action -> Modifier.clickable(onClick = action) } ?: Modifier)
            .padding(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(30.dp))
        Box(
            Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.accent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Folder,
                contentDescription = null,
                tint = colors.accentForeground,
                modifier = Modifier.size(16.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                literalText(name),
                style = LemonType.label,
                color = colors.foreground,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
            Text(
                buildAnnotatedString {
                    if (isGroup) {
                        append(pluralize(projectCount, "project"))
                    } else {
                        append(pluralize(pages, "page"))
                    }
                    if (language.isNotBlank()) {
                        append(" · ")
                        append(language)
                    }
                    append(" \u00B7 ")
                    withStyle(SpanStyle(color = indicatorColor)) { append(indicator) }
                    if (translated) {
                        append(" \u00B7 ")
                        withStyle(SpanStyle(color = colors.primary)) { append("Translated") }
                    }
                },
                style = LemonType.tiny,
                color = colors.mutedForeground,
            )
        }
        RowTick(
            selected = ticked,
            contentDescription = if (ticked) "Deselect $name" else "Select $name",
            onToggle = onToggle,
        )
        Box {
            GhostIconButton(
                Icons.Filled.MoreVert,
                "Project actions",
                size = 32,
                tint = colors.mutedForeground,
            ) { menuOpen = true }
            if (menuOpen) {
                Popup(
                    popupPositionProvider = DropUpOrDownPosition,
                    onDismissRequest = { menuOpen = false },
                    properties = PopupProperties(focusable = true),
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colors.popover,
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .width(206.dp)
                            .border(1.dp, colors.border, RoundedCornerShape(8.dp)),
                    ) {
                        Column {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (several) "Restore $many" else "Restore",
                                        style = LemonType.body,
                                        color = colors.foreground,
                                    )
                                },
                                onClick = {
                                    menuOpen = false
                                    onRestore()
                                },
                            )
                            if (onDelete != null) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (several) "Delete $many forever" else "Delete forever",
                                            style = LemonType.body,
                                            color = colors.destructive,
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onDelete()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * One group row in the project list (1.480): groups sit first at the root,
 * show their contained project count and distinct target-language summary, and
 * keep their own Translated mark apart from the projects inside.
 */
@Composable
internal fun GroupRow(
    group: ProjectGroup,
    position: Int,
    ticked: Boolean,
    language: String,
    isLast: Boolean = false,
    dragModifier: Modifier = Modifier,
    /** True when this row is ticked, so its menu acts on the ticks. */
    selectionMode: Boolean = false,
    /** How many ticked entries the menu acts on, with its noun (`3 entries`, `2 groups`). */
    selectionMany: String = "1 group",
    /** The group-only subset for Disband (`2 groups`). */
    disbandMany: String = "1 group",
    /** Every target entry already carries the translated mark. */
    selectionTranslated: Boolean = false,
    clickMuted: Boolean = false,
    onOpen: () -> Unit,
    onTick: () -> Unit,
    onDelete: () -> Unit,
    onArchive: () -> Unit,
    onToggleTranslated: () -> Unit,
    onFindReplace: () -> Unit,
    onDuplicate: () -> Unit,
    onRename: () -> Unit,
    onDisband: () -> Unit,
) {
    val colors = LocalLemon.current
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(dragModifier)
                .background(if (ticked) colors.foreground.copy(alpha = 0.07f) else androidx.compose.ui.graphics.Color.Transparent)
                .clickable { onOpen() }
                .padding(
                    start = 12.dp,
                    top = 8.dp,
                    end = 12.dp,
                    bottom = if (isLast) 10.dp else 8.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "$position",
                style = LemonType.tiny,
                color = colors.mutedForeground,
                textAlign = TextAlign.End,
                modifier = Modifier.width(22.dp),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.accent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.FolderOpen,
                    contentDescription = null,
                    tint = colors.accentForeground,
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    literalText(group.name),
                    style = LemonType.label,
                    color = colors.foreground,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
                Text(
                    buildAnnotatedString {
                        append(pluralize(group.projectIds.size, "project"))
                        if (language.isNotBlank()) {
                            append(" · ")
                            append(language)
                        }
                        if (group.translated) {
                            withStyle(SpanStyle(color = colors.primary)) {
                                append(" · Translated")
                            }
                        }
                    },
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                )
            }
            RowTick(
                selected = ticked,
                contentDescription = if (ticked) "Deselect group" else "Select group",
                onToggle = onTick,
            )
            val several = selectionMode
            val many = selectionMany
            Box {
                GhostIconButton(
                    Icons.Filled.MoreVert,
                    "Group actions",
                    size = 32,
                    tint = colors.mutedForeground,
                ) { if (!clickMuted) menuOpen = true }
                if (menuOpen) {
                    Popup(
                        popupPositionProvider = DropUpOrDownPosition,
                        onDismissRequest = { menuOpen = false },
                        properties = PopupProperties(focusable = true),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colors.popover,
                            shadowElevation = 8.dp,
                            modifier = Modifier
                                .width(206.dp)
                                .border(1.dp, colors.border, RoundedCornerShape(8.dp)),
                        ) {
                            Column {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (several) "Delete $many" else "Delete",
                                            style = LemonType.body,
                                            color = colors.destructive,
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onDelete()
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (several) "Archive $many" else "Archive",
                                            style = LemonType.body,
                                            color = colors.foreground,
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onArchive()
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (several) "Disband $disbandMany" else "Disband",
                                            style = LemonType.body,
                                            color = colors.foreground,
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onDisband()
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            when {
                                                several && selectionTranslated -> "Set $many as not translated"
                                                several -> "Set $many as translated"
                                                group.translated -> "Set as not translated"
                                                else -> "Set as translated"
                                            },
                                            style = LemonType.body,
                                            color = colors.foreground,
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onToggleTranslated()
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (several) "Find & replace $many" else "Find & replace",
                                            style = LemonType.body,
                                            color = colors.foreground,
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onFindReplace()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (several) "Duplicate $many" else "Duplicate", style = LemonType.body, color = colors.foreground) },
                                    onClick = {
                                        menuOpen = false
                                        onDuplicate()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Rename", style = LemonType.body, color = colors.foreground) },
                                    onClick = {
                                        menuOpen = false
                                        onRename()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ProjectRow(
    project: Project,
    position: Int,
    ticked: Boolean,
    runStatus: RunStatus?,
    /** The language the chapter runs into now, as the sheet resolves it (1.199). */
    language: String,
    /** Show the "Last open" date only when that is the chosen sort (1.379). */
    showLastOpen: Boolean = false,
    /** The last row carries the card's extra 2 dp bottom air in its own wash (1.387). */
    isLast: Boolean = false,
    dragModifier: Modifier = Modifier,
    /** True when this row is ticked, so its menu acts on the ticks. */
    selectionMode: Boolean = false,
    /** How many ticked entries the menu acts on, with its noun (`3 entries`, `2 groups`). */
    selectionMany: String = "1 project",
    /** Every target project already carries the translated mark. */
    selectionTranslated: Boolean = false,
    /** A slide-select just ended; its release must not open the row menu. */
    clickMuted: Boolean = false,
    onOpen: () -> Unit,
    onTick: () -> Unit,
    onDelete: () -> Unit,
    onRename: () -> Unit,
    onToggleTranslated: () -> Unit,
    onArchive: () -> Unit,
    onFindReplace: () -> Unit = {},
    onDuplicate: () -> Unit = {},
    /** The group a searched project sits in, shown after its language (1.493). */
    groupLabel: String? = null,
    /** The project row's group action: `Move to a group`, or `Move N projects to a group` for a batch. */
    groupActionLabel: String? = null,
    onGroupAction: () -> Unit = {},
    readOnly: Boolean,
) {
    val colors = LocalLemon.current
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(dragModifier)
                .background(if (ticked) colors.foreground.copy(alpha = 0.07f) else androidx.compose.ui.graphics.Color.Transparent)
                // A long press is the drag-select now; the row menu lives on the
                // three-dot button at the end of the row.
                .clickable { onOpen() }
                // Slightly tighter than 1.365 (10 dp): 8 dp, except the last
                // row takes the extra 2 dp inside its own wash so a ticked last
                // row reaches the card's bottom edge with no unwashed strip.
                .padding(
                    start = 12.dp,
                    top = 8.dp,
                    end = 12.dp,
                    bottom = if (isLast) 10.dp else 8.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The same 1-based row number the Select… range counts with. A LazyRow
            // list of projects has no page labels to read a position from, and
            // counting rows by eye is what the range field asked of the user.
            Text(
                "$position",
                style = LemonType.tiny,
                color = colors.mutedForeground,
                textAlign = TextAlign.End,
                modifier = Modifier.width(22.dp),
            )
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.accent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Folder, contentDescription = null, tint = colors.accentForeground, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(10.dp))
            // One status, one place: the run's state sits with the date on
            // the second line, after the time, in the primary colour (1.182).
            val statusLabel = when {
                runStatus == RunStatus.PAUSED -> "Paused"
                runStatus == RunStatus.QUEUED -> "In queue"
                runStatus == RunStatus.RUNNING || readOnly -> "Running"
                else -> null
            }
            ReservedHeightBox(
                modifier = Modifier.weight(1f),
                reserve = {
                    Column {
                        Text("M", style = LemonType.label, maxLines = 1)
                        Text("M", style = LemonType.tiny, maxLines = 1)
                        Text("M", style = LemonType.tiny, maxLines = 1)
                    }
                },
            ) {
                Column(Modifier.fillMaxWidth()) {
                    // The chapter number is the end of the name and the part worth
                    // keeping: Backwater Dungeon: … becomes "Backwater Du…Me chapter 10".
                    Text(
                        literalText(project.name),
                        style = LemonType.label,
                        color = colors.foreground,
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                    )
                    val description = buildAnnotatedString {
                        append(pluralize(project.pages.size, "page"))
                        append(" · ")
                        append(language)
                        if (groupLabel != null) {
                            withStyle(SpanStyle(color = colors.info)) {
                                append(" · in ")
                                append(literalText(groupLabel))
                            }
                        }
                        if (project.translated) {
                            withStyle(SpanStyle(color = colors.primary)) {
                                append(" · Translated")
                            }
                        }
                    }
                    Text(
                        description,
                        style = LemonType.tiny,
                        color = colors.mutedForeground,
                    )
                    // When the project was last opened or written by a run; the
                    // creation date stands in for a scene saved before the stamp
                    // existed (1.179). The date is shown only under Last open sort
                    // (1.379); the box above reserves this line's height so the row
                    // stays one height and the visible lines centre under the row
                    // number when it is hidden (1.389, 1.393).
                    if (showLastOpen || statusLabel != null) {
                        Text(
                            buildAnnotatedString {
                                if (showLastOpen) {
                                    append("Last open: ${openLabel(project.lastUsedAt.takeIf { it > 0 } ?: project.createdAt)}")
                                    if (statusLabel != null) append(" · ")
                                }
                                if (statusLabel != null) {
                                    val statusColor = if (runStatus == RunStatus.QUEUED) {
                                        colors.primary.copy(alpha = 0.65f)
                                    } else {
                                        colors.primary
                                    }
                                    withStyle(SpanStyle(color = statusColor)) {
                                        append(statusLabel)
                                    }
                                }
                            },
                            style = LemonType.tiny,
                            color = colors.mutedForeground,
                        )
                    }
                }
            }
            RowTick(
                selected = ticked,
                contentDescription = if (ticked) "Deselect project" else "Select project",
                onToggle = onTick,
            )
            // Delete, Archive, Move to a group, Translated,
            // Find & replace, Duplicate and Rename live here: a row that is
            // read one-handed has no room for more buttons, and the menu is
            // also where the batch jobs live. The popup is anchored to this
            // button alone and opens upward from it - emitted beside the row, a
            // DropdownMenu took the row's start edge and appeared at the far
            // left of the screen.
            val several = selectionMode
            val many = selectionMany
            Box {
                GhostIconButton(
                    Icons.Filled.MoreVert,
                    "Project actions",
                    size = 32,
                    tint = colors.mutedForeground,
                ) { if (!clickMuted) menuOpen = true }
                if (menuOpen) {
                    Popup(
                        popupPositionProvider = DropUpOrDownPosition,
                        onDismissRequest = { menuOpen = false },
                        properties = PopupProperties(focusable = true),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colors.popover,
                            shadowElevation = 8.dp,
                            // A width, not just a minimum: inside a popup the
                            // constraints are the window's, so a minimum alone
                            // let the menu stretch across the screen.
                            modifier = Modifier
                                .width(206.dp)
                                .border(1.dp, colors.border, RoundedCornerShape(8.dp)),
                        ) {
                            Column {
                                // Top to bottom: the destructive action first,
                                // then the filing decisions, then the quiet
                                // Find & replace, Duplicate and Rename.
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (several) "Delete $many" else "Delete",
                                            style = LemonType.body,
                                            color = colors.destructive,
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onDelete()
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (several) "Archive $many" else "Archive",
                                            style = LemonType.body,
                                            color = colors.foreground,
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onArchive()
                                    },
                                )
                                if (groupActionLabel != null) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                groupActionLabel,
                                                style = LemonType.body,
                                                color = colors.foreground,
                                            )
                                        },
                                        onClick = {
                                            menuOpen = false
                                            onGroupAction()
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            when {
                                                several && selectionTranslated -> "Set $many as not translated"
                                                several -> "Set $many as translated"
                                                project.translated -> "Set as not translated"
                                                else -> "Set as translated"
                                            },
                                            style = LemonType.body,
                                            color = colors.foreground,
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onToggleTranslated()
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (several) "Find & replace $many" else "Find & replace",
                                            style = LemonType.body,
                                            color = colors.foreground,
                                        )
                                    },
                                    onClick = {
                                        menuOpen = false
                                        onFindReplace()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (several) "Duplicate $many" else "Duplicate", style = LemonType.body, color = colors.foreground) },
                                    onClick = {
                                        menuOpen = false
                                        onDuplicate()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Rename", style = LemonType.body, color = colors.foreground) },
                                    onClick = {
                                        menuOpen = false
                                        onRename()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
