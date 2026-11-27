package lemon.mtl.ui.start

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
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
import lemon.mtl.model.ModelLibrary
import lemon.mtl.model.Project
import lemon.mtl.ui.components.CountPill
import lemon.mtl.ui.components.FieldLabel
import lemon.mtl.ui.components.GhostIconButton
import lemon.mtl.ui.components.LemonTextField
import lemon.mtl.ui.components.OutlineButton
import lemon.mtl.ui.components.PrimaryButton
import lemon.mtl.ui.theme.LemonType
import lemon.mtl.ui.theme.LocalLemon

@Composable
fun StartScreen(
    projects: List<Project>,
    onOpen: (Project) -> Unit,
    onCreate: (String) -> Unit,
    onImportProject: (List<Uri>) -> Unit,
    onDelete: (Project) -> Unit,
    onRename: (Project, String) -> Unit,
    onSettings: () -> Unit,
    onCloseApp: () -> Unit,
    onGrantAccess: () -> Unit,
    storageGranted: Boolean,
    version: String,
    /** Remote models this install still needs; the banner hides at zero. */
    missingModels: Int = 0,
    missingModelBytes: Long = 0,
    modelDownload: Float? = null,
    modelDownloadLabel: String = "",
    modelBannerDismissed: Boolean = false,
    onDownloadModels: () -> Unit = {},
    onCancelModelDownload: () -> Unit = {},
    onDismissModelBanner: () -> Unit = {},
) {
    val colors = LocalLemon.current
    var name by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<Project?>(null) }
    var pendingRename by remember { mutableStateOf<Project?>(null) }
    var renameText by remember { mutableStateOf("") }
    var confirmingClose by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) onImportProject(listOf(uri)) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
    ) {
        if (missingModels > 0 && !modelBannerDismissed) {
            ModelBanner(
                count = missingModels,
                bytes = missingModelBytes,
                progress = modelDownload,
                label = modelDownloadLabel,
                granted = storageGranted,
                onDownload = onDownloadModels,
                onCancel = onCancelModelDownload,
                onDismiss = onDismissModelBanner,
            )
            Spacer(Modifier.height(16.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Projects", style = LemonType.title, color = colors.foreground)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Open a workspace or start a new translation.",
                    style = LemonType.body,
                    color = colors.mutedForeground,
                )
            }
            GhostIconButton(Icons.Filled.Settings, "Settings", onClick = onSettings)
        }

        Spacer(Modifier.height(20.dp))

        if (!storageGranted) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.panel)
                    .border(1.dp, colors.primary.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                    .padding(18.dp),
            ) {
                Text("Keep projects after uninstalling", style = LemonType.heading, color = colors.foreground)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Lemon MTL stores each project in phone storage under Lemon MTL/Projects/<project name>, as plain files. " +
                        "Grant file access once so a reinstall does not take your projects with it. " +
                        "Until then they live in the app's private folder.",
                    style = LemonType.small,
                    color = colors.mutedForeground,
                )
                Spacer(Modifier.height(12.dp))
                PrimaryButton("Grant file access", icon = Icons.Filled.FolderOpen, onClick = onGrantAccess)
            }
            Spacer(Modifier.height(12.dp))
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.panel)
                .border(1.dp, colors.border.copy(alpha = 0.8f), RoundedCornerShape(16.dp)),
        ) {
            // New project
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(colors.titlebar.copy(alpha = 0.55f))
                    .padding(18.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = colors.accentForeground, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Text("New project", style = LemonType.heading, color = colors.foreground)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Create a clean workspace for your pages, translations, and exports.",
                    style = LemonType.small,
                    color = colors.mutedForeground,
                )
                Spacer(Modifier.height(14.dp))
                FieldLabel("Project name")
                Spacer(Modifier.height(6.dp))
                LemonTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = "My new project",
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                // Create and Import share one row: both start a workspace, so
                // they read as a pair. Import stays enabled with no name typed.
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrimaryButton(
                        text = "Create",
                        icon = Icons.Filled.Add,
                        enabled = name.isNotBlank(),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onCreate(name.trim())
                            name = ""
                        },
                    )
                    PrimaryButton(
                        text = "Import",
                        icon = Icons.Filled.Add,
                        modifier = Modifier.weight(1f),
                        onClick = { importLauncher.launch(arrayOf("*/*")) },
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    if (storageGranted) {
                        "Projects are stored in phone storage / Lemon MTL."
                    } else {
                        "Projects are stored inside the app's private storage for now."
                    },
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Detection, OCR and inpainting run on this phone and can take a while. Start a run " +
                        "and come back to it — the app keeps working in the background.",
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                )
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Your projects", style = LemonType.label, color = colors.foreground)
                Spacer(Modifier.width(8.dp))
                CountPill(projects.size.toString())
                Spacer(Modifier.weight(1f))
                Text("Lemon MTL $version", style = LemonType.tiny, color = colors.mutedForeground)
            }

            if (projects.isEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.muted),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Folder, contentDescription = null, tint = colors.mutedForeground, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("No projects yet", style = LemonType.body, color = colors.foreground)
                    Text(
                        "Create your first project to start importing pages.",
                        style = LemonType.small,
                        color = colors.mutedForeground,
                    )
                }
            } else {
                LazyColumn(Modifier.fillMaxWidth().height(projectListHeight(projects.size))) {
                    items(projects, key = { it.id }) { project ->
                        ProjectRow(
                            project = project,
                            onOpen = { onOpen(project) },
                            onDelete = { pendingDelete = project },
                            onRename = {
                                renameText = project.name
                                pendingRename = project
                            },
                        )
                    }
                }
            }
        }

        // Second way out, and the only one that ends the process: closing a
        // project returns to this list, closing the app stops everything.
        Spacer(Modifier.height(20.dp))
        OutlineButton(
            "Close Lemon MTL",
            modifier = Modifier.fillMaxWidth(),
            onClick = { confirmingClose = true },
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Closes the app completely. Any processing in progress stops.",
            style = LemonType.tiny,
            color = colors.mutedForeground,
        )
        Spacer(Modifier.height(32.dp))
    }

    if (confirmingClose) {
        AlertDialog(
            onDismissRequest = { confirmingClose = false },
            title = { Text("Close Lemon MTL?", style = LemonType.heading) },
            text = {
                Text(
                    "The app will be closed completely, including any background processing.",
                    style = LemonType.body,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmingClose = false
                    onCloseApp()
                }) { Text("Close Lemon MTL", color = colors.accentForeground) }
            },
            dismissButton = {
                TextButton(onClick = { confirmingClose = false }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }

    pendingDelete?.let { project ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete project?", style = LemonType.heading) },
            text = { Text("“${project.name}” and its pages will be removed from this device.", style = LemonType.body) },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(project)
                    pendingDelete = null
                }) { Text("Delete project", color = colors.accentForeground) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }

    pendingRename?.let { project ->
        AlertDialog(
            onDismissRequest = { pendingRename = null },
            title = { Text("Rename project", style = LemonType.heading) },
            text = {
                Column {
                    Text(
                        "The folder in phone storage is renamed with it.",
                        style = LemonType.small,
                        color = colors.mutedForeground,
                    )
                    Spacer(Modifier.height(10.dp))
                    LemonTextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        placeholder = "Project name",
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRename(project, renameText)
                        pendingRename = null
                    },
                    enabled = renameText.isNotBlank(),
                ) { Text("Rename", color = colors.primary) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRename = null }) { Text("Cancel") }
            },
            containerColor = colors.popover,
        )
    }
}

private fun projectListHeight(count: Int) = (count.coerceAtMost(6) * 60 + 8).dp

/**
 * The model notice at the top of the project page: what is missing, what it
 * costs, and that the app is still usable without it. Dismissing hides it for
 * this launch only, so someone who forgets why a run stops still sees it later.
 */
@Composable
private fun ModelBanner(
    count: Int,
    bytes: Long,
    progress: Float?,
    label: String,
    granted: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = LocalLemon.current
    val size = ModelLibrary.sizeLabel(bytes)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.panel)
            .border(1.dp, colors.border.copy(alpha = 0.8f), RoundedCornerShape(12.dp))
            .padding(14.dp),
    ) {
        Row {
            Column(Modifier.weight(1f)) {
                Text(
                    if (count == 1) "1 model is not downloaded" else "$count models are not downloaded",
                    style = LemonType.label,
                    color = colors.foreground,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    if (granted) {
                        "Detection and OCR need $size. They download the first time a run needs " +
                            "them. Pages, text boxes, fonts and exports work now."
                    } else {
                        // Without the grant the app cannot see Lemon MTL/Models, so a
                        // returning user would download 708 MB a second time.
                        "Detection and OCR need $size. If you have used Lemon MTL before, grant " +
                            "file access first — the models may already be in phone storage. " +
                            "Pages, text boxes, fonts and exports work now."
                    },
                    style = LemonType.small,
                    color = colors.mutedForeground,
                )
            }
            GhostIconButton(
                Icons.Filled.Close,
                "Dismiss",
                size = 26,
                tint = colors.mutedForeground,
                onClick = onDismiss,
            )
        }
        Spacer(Modifier.height(10.dp))
        if (progress != null) {
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = colors.primary,
                trackColor = colors.muted,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Downloading ${label.ifBlank { "models" }} · ${(progress * 100).toInt()}%",
                    style = LemonType.tiny,
                    color = colors.mutedForeground,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "Cancel",
                    style = LemonType.tiny,
                    color = colors.accentForeground,
                    modifier = Modifier
                        .clickable { onCancel() }
                        .padding(6.dp),
                )
            }
        } else {
            OutlineButton(
                text = "Download now · $size",
                onClick = onDownload,
            )
        }
    }
}

@Composable
private fun ProjectRow(project: Project, onOpen: () -> Unit, onDelete: () -> Unit, onRename: () -> Unit) {
    val colors = LocalLemon.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
        Column(Modifier.weight(1f)) {
            Text(project.name, style = LemonType.label, color = colors.foreground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${project.pages.size} page(s) · ${project.targetLanguage}",
                style = LemonType.tiny,
                color = colors.mutedForeground,
            )
        }
        GhostIconButton(Icons.Filled.Edit, "Rename project", size = 32, tint = colors.mutedForeground, onClick = onRename)
        GhostIconButton(Icons.Filled.Delete, "Delete project", size = 32, tint = colors.mutedForeground, onClick = onDelete)
    }
}
