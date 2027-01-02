package lemon.mtl.vm

import android.app.Application
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.widget.Toast
import kotlin.math.roundToInt
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import lemon.mtl.BuildConfig
import lemon.mtl.ai.Pipeline
import lemon.mtl.ai.Provider
import lemon.mtl.ai.ProviderCandidate
import lemon.mtl.ai.ProviderFallback
import lemon.mtl.ai.ProviderSetup
import lemon.mtl.ai.Providers
import lemon.mtl.ai.CustomEndpoint
import lemon.mtl.ai.ModelChoice
import lemon.mtl.ai.StageModels
import lemon.mtl.ai.Translation
import lemon.mtl.ai.Translator
import lemon.mtl.ai.PipelineLog
import lemon.mtl.ai.cleanCredential
import lemon.mtl.data.ColorHistory
import lemon.mtl.data.HistoryStore
import lemon.mtl.data.ImportRepository
import lemon.mtl.data.ProjectRepository
import lemon.mtl.data.ProjectRepository.InstructionWrite
import lemon.mtl.data.RunLog
import lemon.mtl.data.SavedPlan
import lemon.mtl.data.SavedRun
import lemon.mtl.data.SettingsRepository
import lemon.mtl.data.MaskPainter
import lemon.mtl.data.StrokePainter
import lemon.mtl.data.ApkInstaller
import lemon.mtl.data.UpdateChecker
import lemon.mtl.data.UpdateDownloader
import lemon.mtl.data.UpdateResult
import lemon.mtl.data.UpdateState
import lemon.mtl.domain.BubbleFit
import lemon.mtl.domain.clearPageTranslations
import lemon.mtl.domain.CleanupAreas
import lemon.mtl.domain.clearIfSame
import lemon.mtl.domain.CompletionChime
import lemon.mtl.domain.hasAnyTranslation
import lemon.mtl.domain.Notice
import lemon.mtl.domain.FontSteps
import lemon.mtl.domain.FOLDER_LOCK_PREFIX
import lemon.mtl.domain.Frames
import lemon.mtl.domain.History
import lemon.mtl.domain.HistoryEntry
import lemon.mtl.domain.HistorySnapshot
import lemon.mtl.domain.LayerEdits
import lemon.mtl.domain.folderLockDisplayName
import lemon.mtl.domain.folderLockKeysFor
import lemon.mtl.domain.literalText
import lemon.mtl.domain.lockKeysOverlap
import lemon.mtl.domain.matchingSecondaryProfile
import lemon.mtl.domain.NaturalOrder
import lemon.mtl.domain.PageImageMapping
import lemon.mtl.domain.PageOrder
import lemon.mtl.domain.PageScale
import lemon.mtl.domain.PageSort
import lemon.mtl.domain.RunScope
import lemon.mtl.domain.Untitled
import lemon.mtl.domain.ReplaceScope
import lemon.mtl.domain.RenameTarget
import lemon.mtl.domain.pluralize
import lemon.mtl.domain.selectionNoun
import lemon.mtl.domain.replaceOccurrences
import lemon.mtl.domain.replaceProjectText
import lemon.mtl.domain.wordCount
import lemon.mtl.export.CsvImportMode
import lemon.mtl.export.csvNameMatchesProject
import lemon.mtl.export.csvProjectBaseName
import lemon.mtl.export.ExportFormat
import lemon.mtl.export.ExportScope
import lemon.mtl.export.ExportSelection
import lemon.mtl.export.ExportManager
import lemon.mtl.export.ExportSummary
import lemon.mtl.export.TranslationCsv
import lemon.mtl.model.ActivityEntry
import lemon.mtl.model.ActivityState
import lemon.mtl.model.Box
import lemon.mtl.model.EffectiveRun
import lemon.mtl.model.FontCatalog
import lemon.mtl.model.FontLibrary
import lemon.mtl.model.Fonts
import lemon.mtl.model.GuidanceSource
import lemon.mtl.model.ModelLibrary
import lemon.mtl.model.LocalFont
import lemon.mtl.model.Page
import lemon.mtl.model.PageStatus
import lemon.mtl.model.Project
import lemon.mtl.model.ProjectGroup
import lemon.mtl.model.ProjectSort
import lemon.mtl.model.sortedGroups
import lemon.mtl.model.RegionKind
import lemon.mtl.model.RunChoices
import lemon.mtl.model.Scope
import lemon.mtl.model.Stage
import lemon.mtl.model.effectiveRun
import lemon.mtl.model.TextDefaults
import lemon.mtl.model.TextLayer
import lemon.mtl.model.TextRole
import lemon.mtl.model.Typography
import lemon.mtl.model.newId
import lemon.mtl.model.pinLegacyProfile
import lemon.mtl.model.withDefaults
import lemon.mtl.model.withoutProfiles
import lemon.mtl.render.FontProvider
import lemon.mtl.render.PageRenderer
import lemon.mtl.render.TextFit
import lemon.mtl.service.AppVisibility
import lemon.mtl.service.CompletionSound
import lemon.mtl.service.ProcessingService

/**
 * The editor's single source of truth.
 *
 * Rules of thumb kept here so the UI stays dumb:
 *  - every edit goes through [mutatePage] / [mutateProject], which records undo
 *    and debounces the disk write;
 *  - the pipeline, import and export run as activities and report progress;
 *  - geometry and page transforms live in `domain/`, not in this class.
 */
class LemonViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        /**
         * The stop prompt that is not a session: a run left behind by a swiped
         * task belongs to BackgroundRuns, so its Stop cannot go through
         * [stopRun]. The dialog reads it to word its second sentence (1.278).
         */
        const val STOP_PROMPT_BACKGROUND = "background"

        /** How far a pasted text-box copy sits up and left, in page pixels (1.422, 1.423). */
        private const val COPY_PASTE_OFFSET = 32f

        /** Estimated work above this puts Find & replace in the activity bar (1.464). */
        private const val FIND_REPLACE_ACTIVITY_MS = 5_000L

        /** Banner shown while a second Find & replace is refused (1.468, 1.469). */
        private const val FIND_REPLACE_BUSY_MESSAGE = "Find & replace is already running."

        /** Activity lock key prefixes (1.536, 1.539, 1.540): project id, group name, profile name or folder path. */
        const val PROJECT_LOCK_PREFIX = "project:"
        const val GROUP_LOCK_PREFIX = "group:"
        const val PROFILE_LOCK_PREFIX = "profile:"
    }

    private val settings = SettingsRepository(application)
    private val projects = ProjectRepository(application)
    private val imports = ImportRepository(application, projects)
    private val exports = ExportManager(application, projects, settings) { name, fallback ->
        exportGuidance(name, fallback)
    }
    private val pipeline = Pipeline(application, projects, settings)

    private val history = History<HistoryEntry>(limit = 100)

    /**
     * The persisted copy of those stacks: `<project>/history/`, written when the
     * project closes (and when the app is backgrounded), read back on open.
     */
    private val historyStore = HistoryStore(projects)

    /**
     * A project left earlier in this session, with the project object the folder
     * write needs. Leaving a project is not closing the app; only a full close
     * drops these (unless persistence is on, in which case the folder has them).
     * Newest 20 steps per stack, the same depth the folder keeps. Concurrent
     * because the project-list export reads it off the main thread.
     */
    private data class KeptHistory(val project: Project, val snapshot: HistorySnapshot)

    private val sessionHistory = java.util.concurrent.ConcurrentHashMap<String, KeptHistory>()

    /** Something changed since the last write; a clean app close writes nothing. */
    @Volatile
    private var historyDirty = false

    private val _state = MutableStateFlow(
        // The list's stage ticks are remembered; a project's own and its scope
        // arrive with `openProject` (1.212/1.218). A launch starts on Current
        // page.
        UiState(stages = settings.runStages ?: UiState().stages),
    )
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _settings = MutableStateFlow(readSettings())
    val settingsState: StateFlow<SettingsState> = _settings.asStateFlow()

    private val _update = MutableStateFlow(UpdateState())
    val update: StateFlow<UpdateState> = _update.asStateFlow()
    /** One update download/install at a time. */
    private var updateInstallJob: Job? = null

    private var saveJob: Job? = null
    /** The newest history-folder write, so a background stop can wait for it. */
    private var historyWriteJob: Job? = null
    /** The async history read launched by [openProject], joined before replacement (1.551). */
    private var historyLoadJob: Job? = null
    /** True while "Clear all undo history files" is deleting, so no write races it (1.388). */
    @Volatile
    private var clearingHistory = false
    /** The clear job itself, so a background stop can wait for it. */
    private var historyClearJob: Job? = null
    /** Bumped on each clear so a history read started before it cannot restore afterwards. */
    @Volatile
    private var historyClearGeneration = 0L
    private val sessions = mutableListOf<RunSession>()
    /** Identifies this view model's entry in BackgroundRuns's watcher slot. */
    private val runWatch = Any()
    /**
     * The latest run-log snapshot waiting for disk. Conflated on purpose: a run
     * checkpoints after every page, and only the newest state matters.
     */
    private val runLogWrites = Channel<List<SavedRun>>(Channel.CONFLATED)
    private var runLogWriter: Job? = null
    @Volatile
    private var activeSessionId: String? = null
    /** Projects whose running read-only view is being reloaded before it unlocks (1.560). */
    private val releasingRunReadOnly = HashSet<String>()
    /** Serialises starting and resuming, so two runs cannot begin together. */
    private val runGate = kotlinx.coroutines.sync.Mutex()
    private var pageJob: Job? = null
    private var pageActivityId: String? = null
    private var exportJob: Job? = null
    /**
     * True while an export body is still writing, even when its job was
     * cancelled. Cancellation is only seen at a suspension point, and the
     * archive writer has none, so a cancelled export can still finish its file;
     * a second export must not start over it.
     */
    @Volatile private var exportWriting = false
    private var exportActivityId: String? = null
    private var cancelled = false
    /** An import is writing whole scenes; a run or page job must not start. */
    private var importing = false

    /** One confirmed page-image replacement, with its cached pick file (1.547, 1.550). */
    private data class ReplacePair(
        val pageId: String,
        val position: Int,
        val fileName: String,
        val source: File,
    )

    /** The mapping waiting for confirmation in the Replace images dialog (1.547). */
    private data class PendingReplace(val projectId: String, val pairs: List<ReplacePair>)
    private var pendingReplace: PendingReplace? = null

    /** Drops a pending replacement and removes its cached pick files (1.550). */
    private fun clearPendingReplace() {
        pendingReplace?.pairs?.forEach { pair -> runCatching { pair.source.delete() } }
        pendingReplace = null
    }

    /** Counts from one Adopt/Recover pass (1.551). */
    private data class AdoptCounts(
        val projects: Int = 0,
        val groups: Int = 0,
        val stranded: Int = 0,
        val scenes: Int = 0,
        val pagesOnly: Int = 0,
        val failed: Int = 0,
    )

    /** New metadata for one replaced page, used to rebase live scene and history (1.549). */
    private data class ReplaceInfo(
        val newWidth: Int,
        val newHeight: Int,
        val imageFile: String,
        val imageRevision: Long,
    )

    private data class PrepareOutcome(
        val infos: Map<String, ReplaceInfo>,
        val failed: List<String>,
        val items: List<ImportRepository.ReplacedPageImage>,
    )

    private enum class ReplaceKind { FILE_FAILED, SAVE_FAILED, HISTORY_FAILED, SUCCESS }

    private data class ReplaceOutcome(
        val kind: ReplaceKind,
        val infos: Map<String, ReplaceInfo>,
        val failed: List<String>,
        val saved: Project? = null,
        val historyWritten: Boolean = false,
        val rolledBack: Boolean = true,
    )

    /** True while a confirmed replacement is writing files and saving the scene (1.549). */
    private var replacingImages = false
    /** The process is going away: leave runs paused in the log, never stopped. */
    private var closing = false

    init {
        // Keep the renderer able to resolve imported fonts by id, and the
        // colour rows able to show their recent colours.
        FontCatalog.update(_settings.value.localFonts)
        // The library index ships inside the APK; the faces themselves are
        // fetched the first time one is used.
        val app = getApplication<Application>()
        FontLibrary.init(app, projects.fontsDir())
        // Same for the three big models: the index is in the APK, the graphs are
        // fetched the first time a stage needs them.
        ModelLibrary.init(app, projects.modelsDir(), BuildConfig.MODEL_BASE_URL)
        // Models fetched before the storage grant sit in the private folder; move
        // them out rather than ask for the same 708 MB again, and sweep the old
        // model folders, off the main thread: a copy of hundreds of megabytes
        // here froze the first screen after the grant.
        val migrateModels = projects.hasPublicAccess()
        viewModelScope.launch(Dispatchers.IO) {
            imports.pruneReplacementCache()
            if (migrateModels) ModelLibrary.migrateFrom(File(app.filesDir, "models"))
            ModelLibrary.sweepNow()
            withContext(Dispatchers.Main) { refreshModelState() }
        }
        // The log file exists for the run nobody watched: 'logs/run-...log' under
        // the app's own tree, the ten newest kept.
        PipelineLog.attach(File(projects.storageRoot(), "logs"))
        // One writer for the run log; the conflated channel keeps only the
        // newest snapshot, so checkpoints cannot land out of order. It lives on
        // BackgroundRuns, not the view model: a run that outlives a swiped task keeps
        // writing its checkpoints.
        runLogWriter = BackgroundRuns.launch(Dispatchers.IO) {
            for (runs in runLogWrites) RunLog.write(projects.storageRoot(), runs)
        }
        // A run left behind by a swiped task is still writing its projects. The
        // reopened app may be used normally, but those projects open read-only
        // until the run finishes; this view model has no session to attach to.
        if (BackgroundRuns.keepAlive) {
            _state.value = _state.value.copy(
                backgroundRun = true,
                backgroundRunLabel = BackgroundRuns.label,
                readOnlyProjects = BackgroundRuns.projectIds(),
            )
        } else {
            registerProcessingControls()
        }
        BackgroundRuns.watch(runWatch) {
            viewModelScope.launch {
                val finishedReadOnly = _state.value.readOnlyProjects
                _state.update {
                    it.copy(
                        backgroundRun = false,
                        backgroundRunLabel = "",
                        readOnlyProjects = emptySet(),
                        readOnlyPrompt = false,
                    )
                }
                if (!BackgroundRuns.keepAlive) registerProcessingControls()
                reloadFinishedReadOnly(finishedReadOnly)
                withContext(Dispatchers.IO) {
                    // The last run-log write is queued behind the conflated
                    // channel; give it a moment, or a finished run comes back
                    // as a paused session.
                    delay(600)
                    restoreRuns()
                }
                refreshProjects()
            }
        }
        refreshModelState()
        ColorHistory.attach(settings)
        // Keep Lemon MTL/settings.json current from the first frame, and create
        // it on an install that has not changed a setting yet.
        viewModelScope.launch(Dispatchers.IO) { settings.mirrorToPhoneStorage() }
        // Every launch asks GitHub for the newest release; only a newer tag is
        // ever shown, and a failure stays silent.
        checkForUpdate()
        refreshProjects()
        // The recycle bin's entry point is always shown, dimmed while the bin
        // is empty, so its state has to be known from the first frame.
        refreshTrash()
        refreshArchived()
        // Restores Lemon MTL/Fonts/fonts.txt from a previous install, if any.
        migrateLocalFonts()
        // Nothing is bundled, so the two faces a fresh install typesets with
        // fetch themselves: the default and the lower-case variant (about
        // 90 KB each). Anything else waits until it is chosen.
        viewModelScope.launch(Dispatchers.IO) {
            FontLibrary.ensure(app, Fonts.CCWILDWORDS)
            FontLibrary.ensure(app, Fonts.CCWILDWORDS_LOWER)
        }
        // The translation guidance lives in Lemon MTL/Instructions/<profile>.txt
        // so it survives the app and can be edited from any text editor. The old
        // single Instructions.txt is moved into the folder on the first launch.
        // Once the profiles are read, legacy follow-Settings projects are pinned
        // to the active profile (or None) before restored runs are planned
        // (1.573).
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val read = loadInstructions()
                projects.pinLegacyProfiles(read.active)
                read
            }
            applyInstructions(loaded)
            refreshProjects()
            // A run the process died in becomes a paused session, so the project
            // row says Paused and it can resume from the first unfinished page.
            withContext(Dispatchers.IO) { restoreRuns() }
        }
    }

    /**
     * Every profile's text, keyed by name (1.189): a project can point at a
     * profile of its own - an imported chapter's guidance lives in one - and the
     * run needs that text without opening the file on the main thread. Filled
     * whenever the folder is read; the files are a few hundred bytes each.
     */
    private val profileTexts = HashMap<String, String>()

    /**
     * Profiles whose last read failed, guarded by [profileTexts]'s monitor. A
     * failed read keeps any cached text and is never written back as an empty
     * or stale profile; only a successful reload or an explicit edit clears it.
     */
    private val profileReadFailures = HashSet<String>()

    private fun profileFailed(name: String): Boolean =
        synchronized(profileTexts) { name in profileReadFailures }

    private fun profileKnown(name: String): Boolean =
        synchronized(profileTexts) { name in profileTexts || name in profileReadFailures }

    /** Profile names available for the automatic secondary-profile match. */
    private fun profileNamesForAuto(): List<String> =
        if (_settings.value.instructionProfilesLoaded) {
            _settings.value.instructionProfiles
        } else {
            projects.instructionProfiles()
        }

    /**
     * Applies the automatic secondary profile when the setting is on and the
     * project's secondary slot is empty. The primary profile is never picked
     * again; the longest profile whose name starts the project name wins
     * (domain/matchingSecondaryProfile). Returns the scene as saved.
     */
    private fun applyAutoSecondaryProfile(project: Project, profiles: List<String>): Project {
        if (!_settings.value.autoSecondaryProfile) return project
        if (project.run.autoSecondaryDeclined) return project
        if (project.run.instructionsProfile2.isNotBlank()) return project
        val match = matchingSecondaryProfile(
            project.name,
            profiles,
            project.run.instructionsProfile,
        ) ?: return project
        return projects.updateScene(project.id) { current ->
            if (current.run.instructionsProfile2.isBlank() && !current.run.autoSecondaryDeclined) {
                current.copy(run = current.run.copy(instructionsProfile2 = match))
            } else {
                current
            }
        } ?: project.copy(run = project.run.copy(instructionsProfile2 = match))
    }

    private fun clearProfileFailure(name: String) {
        synchronized(profileTexts) { profileReadFailures.remove(name) }
    }

    /**
     * Copies a project's missing named profiles back from its own literal
     * backups into `Instructions/` (1.540). The reload that follows makes the
     * restored profile a normal live profile: the sheet names it, editing
     * works, and effectiveRun resolves it as PROFILE.
     */
    private fun restoreProfilesNow(project: Project) {
        val result = projects.restoreProfileBackups(project)
        if (result.restored.isNotEmpty()) {
            applyInstructions(loadInstructions())
        }
    }

    /** The suspend form used before a run or a resumed run builds its plans (1.540). */
    private suspend fun restoreProfilesFor(projectsToCheck: List<Project>) {
        val restored = withContext(Dispatchers.IO) {
            var count = 0
            for (project in projectsToCheck) count += projects.restoreProfileBackups(project).restored.size
            count
        }
        if (restored > 0) {
            val loaded = withContext(Dispatchers.IO) { loadInstructions() }
            withContext(Dispatchers.Main) { applyInstructions(loaded) }
        }
    }

    /** Reloads the profile cache after an export restored a missing profile (1.543). */
    private suspend fun refreshProfilesAfterExport() {
        if (exports.takeRestoredProfiles().isEmpty()) return
        val loaded = withContext(Dispatchers.IO) { loadInstructions() }
        withContext(Dispatchers.Main) { applyInstructions(loaded) }
    }

    /**
     * A profile's text for an export. The file is read fresh so an external
     * edit is picked up; an existing file that cannot be read uses the cached
     * text or [fallback], exactly as a run does (1.400). Null means missing.
     */
    private fun exportGuidance(name: String, fallback: String): String? =
        when (val read = projects.readInstruction(name)) {
            is ProjectRepository.InstructionRead.Text -> read.text
            ProjectRepository.InstructionRead.Missing -> null
            ProjectRepository.InstructionRead.Unreadable ->
                synchronized(profileTexts) { profileTexts[name] } ?: fallback
        }

    /**
     * Reads [profiles], keeping cached text for a file that exists but could
     * not be read. A missing file is dropped; an unreadable one stays in
     * [profileReadFailures] so no automatic write can overwrite it.
     */
    private fun readProfiles(profiles: List<String>): Pair<LinkedHashMap<String, String>, Set<String>> {
        val cached = synchronized(profileTexts) { HashMap(profileTexts) }
        val fresh = LinkedHashMap<String, String>(profiles.size)
        val failed = HashSet<String>()
        for (profile in profiles) {
            when (val read = projects.readInstruction(profile)) {
                is ProjectRepository.InstructionRead.Text -> fresh[profile] = read.text
                ProjectRepository.InstructionRead.Missing -> Unit
                ProjectRepository.InstructionRead.Unreadable -> {
                    failed += profile
                    cached[profile]?.let { fresh[profile] = it }
                }
            }
        }
        return fresh to failed
    }

    /**
     * Keeps the in-memory text and read-failure mark attached to a profile when
     * its file is renamed, so an unreadable active profile does not lose its
     * cached text or blank Settings guidance (1.400).
     */
    private fun renameProfileCache(from: String, to: String) {
        if (from == to) return
        synchronized(profileTexts) {
            profileTexts.remove(from)?.let { profileTexts[to] = it }
            if (profileReadFailures.remove(from)) profileReadFailures.add(to)
        }
    }

    private fun replaceProfileCache(fresh: Map<String, String>, failed: Set<String>): Boolean =
        synchronized(profileTexts) {
            // Whether any profile's text moved, not only the active one: a
            // chapter can point at a profile of its own, and its file may be the
            // one edited outside the app (1.235).
            val different = fresh != profileTexts || failed != profileReadFailures
            profileTexts.clear()
            profileTexts.putAll(fresh)
            profileReadFailures.clear()
            profileReadFailures.addAll(failed)
            different
        }

    /**
     * Reads the profiles folder and the active profile's text. Seeds a Default
     * profile from the stored preference when the folder is empty and the saved
     * active profile is the default one (the fresh-install migration). A blank
     * saved profile is the explicit `None` choice, and a saved profile that is
     * gone also becomes `None` instead of selecting another profile or creating
     * a replacement (1.573, 1.574).
     */
    private fun loadInstructions(preserveTextFrom: String? = null): Instructions {
        val pending = projects.migrateInstructions()
        var profiles = projects.instructionProfiles()
        val saved = settings.instructionProfile
        if (profiles.isEmpty() && saved == ProjectRepository.DEFAULT_INSTRUCTION_PROFILE) {
            projects.writeInstructions(ProjectRepository.DEFAULT_INSTRUCTION_PROFILE, settings.instructions)
            profiles = projects.instructionProfiles()
        }
        val active = when {
            saved.isBlank() -> ""
            saved in profiles -> saved
            else -> ""
        }
        if (active != saved) settings.instructionProfile = active
        val (fresh, failed) = readProfiles(profiles)
        val changed = replaceProfileCache(fresh, failed)
        val created = readProfileCreated(profiles)
        val activeText = when {
            active.isBlank() -> ""
            else -> fresh[active] ?: if (active in failed) {
                // Nothing cached for this active profile and its file could not be
                // read: keep what this install last held rather than showing blank.
                val state = _settings.value
                state.instructions.takeIf {
                    state.instructionProfile == active ||
                        (preserveTextFrom != null && state.instructionProfile == preserveTextFrom)
                } ?: ""
            } else {
                ""
            }
        }
        return Instructions(active, activeText, profiles, pending, changed, created)
    }

    /**
     * Words in each profile, from the texts already in memory. Recomputed when
     * the folder is read or a profile is added, so the window's counts match the
     * files without the UI reading them (1.247).
     */
    private fun profileWordCounts(): Map<String, Int> =
        synchronized(profileTexts) { profileTexts.mapValues { (_, text) -> wordCount(text) } }

    /**
     * Creation times for [profiles], persisted so editing or renaming a file
     * cannot move it in the Newest/Oldest created sort (1.415). Profiles seen
     * for the first time seed from the filesystem time, then stay there.
     */
    private fun readProfileCreated(profiles: List<String>): Map<String, Long> {
        val persisted = settings.instructionCreatedMap()
        val observed = projects.instructionCreatedTimes()
        val created = LinkedHashMap<String, Long>(profiles.size)
        for (name in profiles) {
            created[name] = persisted[name] ?: observed[name] ?: System.currentTimeMillis()
        }
        if (created != persisted) settings.saveInstructionCreated(created)
        return created
    }

    private fun addInstructionProfileMeta(name: String, text: String, bumpRevision: Boolean = false) {
        val state = _settings.value
        val created = if (name in state.instructionCreated) {
            state.instructionCreated
        } else {
            state.instructionCreated + (name to System.currentTimeMillis())
        }
        settings.saveInstructionCreated(created)
        _settings.value = state.copy(
            instructionProfiles = if (name in state.instructionProfiles) {
                state.instructionProfiles
            } else {
                (state.instructionProfiles + name).sortedBy { it.lowercase() }
            },
            instructionWords = state.instructionWords + (name to wordCount(text)),
            instructionCreated = created,
            instructionProfilesLoaded = true,
            instructionRevision = state.instructionRevision + if (bumpRevision) 1 else 0,
        )
    }

    private fun renameInstructionCreated(from: String, to: String) {
        val times = settings.instructionCreatedMap()
        val at = times[from] ?: return
        settings.saveInstructionCreated(times - from + (to to at))
    }

    private fun reportProfileSaveFailure() {
        _state.update {
            it.copy(
                error = Notice("Could not save the profile. Check that phone storage is writable and try again."),
            )
        }
    }

    private fun reportProfileMissing() {
        _state.update {
            it.copy(
                error = Notice("That instructions profile is no longer available. Choose or create another profile and try again."),
            )
        }
    }

    private fun reportProfileWriteFailure(result: InstructionWrite) {
        if (result == InstructionWrite.MISSING) reportProfileMissing() else reportProfileSaveFailure()
    }

    /**
     * Gives this view model the foreground notification's Pause / Resume /
     * Stop actions. A reopened app does not own a run it is only watching; it
     * takes the controls back when that detached run finishes (or before it
     * starts any work of its own).
     */
    private fun registerProcessingControls() {
        lemon.mtl.service.ProcessingControls.register(
            this,
            object : lemon.mtl.service.ProcessingControls.Handler {
                override fun pauseRun(): Boolean {
                    val entry = _state.value.activity.firstOrNull {
                        it.pausable && it.state == ActivityState.RUNNING
                    } ?: return false
                    this@LemonViewModel.pauseRun(entry.id)
                    return true
                }

                override fun resumeRun(): Boolean {
                    val entry = _state.value.activity.firstOrNull {
                        it.pausable && it.state == ActivityState.PAUSED
                    } ?: return false
                    this@LemonViewModel.resumeRun(entry.id)
                    return true
                }

                override fun stopWork(): Boolean {
                    if (BackgroundRuns.keepAlive) {
                        if (!BackgroundRuns.stopAll()) {
                            _state.update {
                                it.copy(backgroundRun = false, backgroundRunLabel = "")
                            }
                            ProcessingService.stop(getApplication())
                        }
                        return true
                    }
                    val entry = _state.value.activity.firstOrNull {
                        it.state == ActivityState.RUNNING ||
                            it.state == ActivityState.PAUSED ||
                            it.state == ActivityState.QUEUED
                    } ?: return false
                    if (entry.pausable) {
                        this@LemonViewModel.stopRun(entry.id)
                    } else {
                        this@LemonViewModel.stopActivity(entry.id)
                    }
                    return true
                }
            },
        )
    }

    private fun readSettings(): SettingsState {
        val provider = settings.primaryProvider()
        val hasProvider = provider.isNotBlank()
        return SettingsState(
            theme = settings.theme,
            palette = settings.palette,
            settingsTab = settings.settingsTab,
            projectSort = settings.projectSort(),
            archiveSort = settings.archiveSort(),
            adoptSort = settings.adoptSort(),
            trashSort = settings.trashSort(),
            instructionTrashSort = settings.instructionTrashSort(),
            instructionSort = settings.instructionSort(),
            fontSort = settings.fontSort(),
            sourceLanguage = settings.sourceLanguage,
            targetLanguage = settings.targetLanguage,
            instructions = settings.instructions,
            instructionProfile = settings.instructionProfile,
            untitledProfileCounter = settings.untitledProfileCounter,
            geminiKey = if (hasProvider) settings.key(provider) else "",
            geminiModel = if (hasProvider) settings.model(provider) else "",
            geminiModels = if (hasProvider) settings.models(provider) else emptyList(),
            reasoning = if (hasProvider) settings.reasoning(provider) else "off",
            provider = provider,
            fallbackEntries = settings.fallbackEntries(),
            fallbackEnabled = settings.fallbackEnabled,
            customEndpoints = settings.customEndpoints(),
            favoriteProviders = settings.favoriteProviders
                .split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
            providerBaseUrl = if (hasProvider) settings.base(provider) else "",
            allowInsecureSsl = if (hasProvider) settings.insecureSsl(provider) else false,
            favoriteModels = if (hasProvider) settings.favoriteModels(provider) else emptySet(),
            notificationSound = settings.notificationSound,
            notificationVolume = settings.notificationVolume,
            sendPageImage = settings.sendPageImage,
            showSourceIfEmpty = settings.showSourceIfEmpty,
            textThreshold = settings.textThreshold,
            bubbleThreshold = settings.bubbleThreshold,
            panelThreshold = settings.panelThreshold,
            detectorModel = settings.detectorModel,
            ocrModel = settings.ocrModel,
            inpaintModel = settings.inpaintModel,
            maskModel = settings.maskModel,
            maskDilation = settings.maskDilation,
            maskDilationOneRun = settings.maskDilationOneRun,
            maskDilationPending = settings.maskDilationPending,
            arrowStep = settings.arrowStep,
            rotateStep = settings.rotateStep,
            fontSizeStep = settings.fontSizeStep,
            fontSizePivot = settings.fontSizePivot,
            borderWidthStep = settings.borderWidthStep,
            autoSecondaryProfile = settings.autoSecondaryProfile,
            bubbleModel = settings.bubbleModel,
            autoFitToBubble = settings.autoFitToBubble,
            bubbleFitPercent = settings.bubbleFitPercent,
            threadMode = settings.threadMode(),
            fontStack = settings.fonts(),
            brushSize = settings.brushSize,
            eraserSize = settings.eraserSize,
            removeSize = settings.removeSize,
            brushColor = settings.brushColor,
            exportTreeUri = settings.exportTreeUri,
            exportFormat = settings.exportFormat,
            exportImageFormat = settings.exportImageFormat,
            exportQuality = settings.exportQuality,
            exportArchiveAsZip = settings.exportArchiveAsZip,
            removeOriginalName = settings.removeOriginalName,
            exportNameDigits = settings.exportNameDigits,
            forceTextStyle = settings.forceTextStyle,
            defaultFont = settings.defaultFont,
            defaultTextColor = settings.defaultTextColor,
            defaultBorderColor = settings.defaultBorderColor,
            defaultBorderWidth = settings.defaultBorderWidth,
            minFontSize = settings.minFontSize,
            showTextBorders = settings.showTextBorders,
            removeCombinedBoxes = settings.removeCombinedBoxes,
            combinedBoxCoverage = settings.combinedBoxCoverage,
            keepScreenOn = settings.keepScreenOn,
            skipFailedPages = settings.skipFailedPages,
            cleanupOpacityView = settings.cleanupOpacityView,
            maskOpacityView = settings.maskOpacityView,
            cleanupOpacityEraser = settings.cleanupOpacityEraser,
            cleanupOpacityRemove = settings.cleanupOpacityRemove,
            maskOpacityEraser = settings.maskOpacityEraser,
            maskOpacityRemove = settings.maskOpacityRemove,
            persistHistory = settings.persistHistory,
            exportHistory = settings.exportHistory,
            favoriteFonts = settings.favoriteFontList(),
            localFonts = settings.localFontList(),
            runSummaries = settings.runSummaries(),
        )
    }

    // ---- projects ----------------------------------------------------------

    fun refreshProjects() {
        refreshProjects(also = emptyList())
    }

    /**
     * Re-reads the project list, with [also] merged in.
     *
     * A folder written a moment ago can be missing from a listing of shared
     * storage (`/storage/emulated/0` is FUSE, and a `listFiles()` right after
     * the write sometimes does not see the new directory yet). A project the
     * caller has just created or imported is therefore put in by hand as well,
     * so the row is there at once instead of on the next refresh (1.187).
     */
    private fun refreshProjects(also: List<Project>) {
        viewModelScope.launch {
            val loaded = runCatching {
                withContext(Dispatchers.IO) {
                    // Pin any legacy follow-Settings project once (1.573), so a
                    // restored or adopted old project never keeps following Settings.
                    // Auto-select is not applied here: refreshing the list must
                    // not rewrite scenes (1.579).
                    val list = if (_settings.value.instructionProfilesLoaded) {
                        projects.pinLegacyProfiles(_settings.value.instructionProfile)
                    } else {
                        projects.list()
                    }
                    val groups = projects.groups()
                    val strays = projects.strays()
                    // FUSE can also miss a just-imported child folder in the
                    // group listing; merge `also` into its group so the row is
                    // visible at once instead of after another refresh (1.485).
                    val adjustedGroups = if (also.isEmpty()) {
                        groups
                    } else {
                        val uniqueAlso = also.distinctBy { it.id }
                        val membership = uniqueAlso.associate { it.id to projects.groupOf(it.id) }
                        groups.map { group ->
                            val additions = uniqueAlso.filter {
                                membership[it.id] == group.name && it.id !in group.projectIds
                            }
                            if (additions.isEmpty()) {
                                group
                            } else {
                                group.copy(
                                    projectIds = group.projectIds + additions.map { it.id },
                                    pages = group.pages + additions.sumOf { it.pages.size },
                                )
                            }
                        }
                    }
                    Triple(list, adjustedGroups, strays)
                }
            }
            _state.update { state ->
                val outcome = loaded.getOrNull()
                val base = outcome?.first ?: state.projects
                val knownGroups = outcome?.second ?: state.groups
                val knownStrays = outcome?.third ?: state.strays
                val sort = _settings.value.projectSort
                val merged = if (also.isEmpty()) {
                    base
                } else {
                    val ids = also.mapTo(HashSet()) { it.id }
                    base.filterNot { it.id in ids } + also
                }
                state.copy(
                    projects = sort.sorted(merged),
                    groups = sort.sortedGroups(knownGroups),
                    strays = knownStrays,
                    openGroup = state.openGroup?.takeIf { name -> knownGroups.any { it.name == name } },
                    loading = false,
                    error = loaded.exceptionOrNull()?.let { Notice("Could not read the project list: ${it.message}. Check that **All files access** is granted.") }
                        ?: state.error,
                )
            }
        }
    }

    /** Opens a group's row list in the project list. */
    fun openGroup(name: String) {
        val now = System.currentTimeMillis()
        val group = _state.value.groups.firstOrNull { it.name == name } ?: return
        _state.update { state ->
            val groups = state.groups.map {
                if (it.name == group.name) it.copy(lastUsedAt = now) else it
            }
            val sort = _settings.value.projectSort
            state.copy(
                openGroup = group.name,
                groups = sort.sortedGroups(groups),
                projects = sort.sorted(state.projects),
            )
        }
        viewModelScope.launch(Dispatchers.IO) { runCatching { projects.touchGroup(group.name, now) } }
    }

    /** Returns from a group to the root project list. */
    fun closeGroup() {
        if (_state.value.openGroup != null) _state.value = _state.value.copy(openGroup = null)
    }

    /** The list has scrolled to the project it was asked to reveal. */
    fun revealHandled() {
        if (_state.value.revealProjectId != null) {
            _state.value = _state.value.copy(revealProjectId = null)
        }
    }

    fun createProject(name: String) {
        val groupName = _state.value.openGroup
        val locks = lockKeys(emptyList(), listOfNotNull(groupName))
        if (blockLocked("creating a project", locks)) return
        viewModelScope.launch {
            val note = startNote("Creating ${quoted(name)}", locks)
            val project = runCatching {
                withContext(Dispatchers.IO) {
                    val created = projects.create(
                        name,
                        settings.targetLanguage,
                        groupName,
                        settings.instructionProfile,
                    ) { f -> noteProgress(note, f) }
                    applyAutoSecondaryProfile(created, profileNamesForAuto())
                }
            }
            val created = project.getOrElse {
                failNote(note, "Could not create ${quoted(name)}")
                _state.update { state ->
                    state.copy(error = Notice("Could not create the project: ${it.message}. Check that phone storage is writable and try again."))
                }
                return@launch
            }
            // Creating stays on the list, exactly as importing does: a new
            // project is one row to name, fill and run, and being pulled into
            // an empty canvas makes a batch of chapters a trip in and out of
            // each one. The row is put in from the project itself rather than
            // from a re-read: a listing of shared storage right after the write
            // can still miss the new folder (1.187).
            _state.update { state ->
                val nextGroups = if (groupName == null) {
                    state.groups
                } else {
                    state.groups.map { group ->
                        if (group.name == groupName) {
                            group.copy(
                                projectIds = (group.projectIds + created.id).distinct(),
                                pages = group.pages + created.pages.size,
                            )
                        } else {
                            group
                        }
                    }
                }
                state.copy(
                    projects = _settings.value.projectSort.sorted(
                        state.projects.filterNot { it.id == created.id } + created,
                    ),
                    groups = nextGroups,
                    revealProjectId = created.id,
                )
            }
            finishNote(note, "Created ${quoted(created.name)}")
        }
    }

    /**
     * Lock keys for an activity row's [ActivityEntry.locks] (1.536): project
     * ids and group names; profile and folder keys are added by their callers.
     */
    private fun lockKeys(
        projectIds: Collection<String>,
        groupNames: Collection<String> = emptyList(),
    ): Set<String> {
        val keys = HashSet<String>(projectIds.size + groupNames.size)
        for (id in projectIds) keys += PROJECT_LOCK_PREFIX + id
        for (name in groupNames) keys += GROUP_LOCK_PREFIX + name
        return keys
    }

    /** Keys of a group as a whole: the group folder plus every child project folder. */
    private fun groupLockKeys(groups: Collection<ProjectGroup>): Set<String> =
        lockKeys(groups.flatMap { it.projectIds }, groups.map { it.name })

    /**
     * True and shows a notice when a RUNNING or QUEUED job holds one of [keys]
     * (1.536), naming the locked project, group, profile or folder. [exceptIds]
     * are entries the caller is about to stop itself (delete and archive stop
     * the target's own local run before moving it), so those do not block.
     * Actions on unrelated folders go ahead and run alongside the job.
     */
    private fun blockLocked(
        action: String,
        keys: Set<String>,
        exceptIds: Set<String> = emptySet(),
    ): Boolean {
        if (keys.isEmpty()) return false
        val entry = _state.value.activity.firstOrNull { entry ->
            entry.id !in exceptIds &&
                (entry.state == ActivityState.RUNNING || entry.state == ActivityState.QUEUED) &&
                entry.locks.any { lock -> keys.any { target -> locksOverlap(lock, target) } }
        } ?: return false
        val locked = entry.locks.firstOrNull { lock -> keys.any { target -> locksOverlap(lock, target) } }
            ?: return false
        val name = lockDisplayName(locked)
        val label = when {
            locked.startsWith(GROUP_LOCK_PREFIX) -> "group **${literalText(name)}**"
            locked.startsWith(PROFILE_LOCK_PREFIX) -> "profile **${literalText(name)}**"
            locked.startsWith(FOLDER_LOCK_PREFIX) -> "folder **${literalText(name)}**"
            else -> "**${literalText(name)}**"
        }
        _state.value = _state.value.copy(
            error = Notice("A process is still running on $label. Wait for it to finish before $action."),
        )
        return true
    }

    private fun lockDisplayName(key: String): String = when {
        key.startsWith(PROJECT_LOCK_PREFIX) -> {
            val id = key.removePrefix(PROJECT_LOCK_PREFIX)
            _state.value.projects.firstOrNull { it.id == id }?.name ?: id
        }
        key.startsWith(PROFILE_LOCK_PREFIX) -> key.removePrefix(PROFILE_LOCK_PREFIX)
        key.startsWith(FOLDER_LOCK_PREFIX) -> folderLockDisplayName(key)
        else -> key.removePrefix(GROUP_LOCK_PREFIX)
    }

    /** Instruction profile locks for the named profiles (1.539). */
    private fun profileLockKeys(names: Collection<String>): Set<String> {
        val keys = HashSet<String>(names.size)
        for (name in names) if (name.isNotBlank()) keys += PROFILE_LOCK_PREFIX + name
        return keys
    }

    /**
     * Profiles a project's guidance will use: its named primary, Settings'
     * active profile when it follows Settings, and its second slot (1.539).
     */
    private fun profileLocksFor(project: Project): Set<String> {
        val names = HashSet<String>()
        val primary = project.run.instructionsProfile
        if (primary.isNotBlank()) {
            names += primary
        } else if (!project.run.instructionsChosen) {
            _settings.value.instructionProfile.takeIf { it.isNotBlank() }?.let { names += it }
        }
        project.run.instructionsProfile2.takeIf { it.isNotBlank() }?.let { names += it }
        return profileLockKeys(names)
    }

    /** Folder path locks for rows that move or delete folders (1.540). */
    private fun folderLockKeys(files: Collection<File>): Set<String> = folderLockKeysFor(files)

    private fun locksOverlap(a: String, b: String): Boolean = lockKeysOverlap(a, b)

    /** Lock keys of the plans still waiting for their turn (completed plans release theirs, 1.561). */
    private fun sessionLockKeys(session: RunSession): Set<String> {
        val active = session.plans.filter { it.projectId !in session.completedPlans }
        return lockKeys(active.map { it.projectId }) + active.flatMap { it.profileLocks }
    }

    /** Settings → Project list: creates a group at Projects/ root (1.480). */
    fun createGroupAndMoveProjects(ids: Set<String>, name: String) {
        val clean = name.trim()
        if (ids.isEmpty() || clean.isEmpty()) return
        if (blockReadOnly(*ids.toTypedArray())) return
        val locks = lockKeys(ids, listOf(clean))
        if (blockLocked("creating a group", locks)) return
        viewModelScope.launch {
            val note = startNote("Moving ${pluralize(ids.size, "project")} to ${quoted(clean)}", locks)
            val targets = _state.value.projects.filter { it.id in ids }
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val group = projects.createGroup(clean) ?: return@withContext null
                    val moved = ArrayList<String>()
                    val failed = ArrayList<String>()
                    for ((index, project) in targets.withIndex()) {
                        if (projects.moveToGroup(project, group.name) { f ->
                                noteProgress(note, (index + f) / targets.size.coerceAtLeast(1))
                            } != null
                        ) {
                            moved += project.name
                        } else {
                            failed += project.name
                        }
                        noteProgress(note, (index + 1f) / targets.size.coerceAtLeast(1))
                    }
                    group.name to (moved to failed)
                }
            }.getOrNull()
            if (result == null) {
                failNote(note, "Could not create the group")
                _state.value = _state.value.copy(error = Notice("Could not create the group. Check free space and try again."))
                return@launch
            }
            val (groupName, outcome) = result
            val (moved, failed) = outcome
            refreshProjects()
            if (failed.isNotEmpty()) {
                finishNote(
                    note,
                    "Created **${literalText(groupName)}**, ${pluralize(failed.size, "project")} not moved",
                    failed = true,
                )
                _state.value = _state.value.copy(
                    error = Notice(
                        "Created **${literalText(groupName)}**, but ${pluralize(failed.size, "project")} could not be moved: " +
                            failed.joinToString(", ") { "**${literalText(it)}**" },
                    ),
                )
            } else {
                finishNote(note, "Moved ${pluralize(moved.size, "project")} to ${quoted(groupName)}")
            }
        }
    }

    /** Moves selected projects into an existing group (1.480). */
    fun moveProjectsToGroup(ids: Set<String>, groupName: String) {
        if (ids.isEmpty()) return
        if (blockReadOnly(*ids.toTypedArray())) return
        // A folder cannot move while a job is reading or writing it - an
        // export, an import or a run (1.526). Only the folders being moved and
        // the destination group are checked (1.536).
        val locks = lockKeys(ids, listOfNotNull(groupName))
        if (blockLocked("moving them", locks)) return
        viewModelScope.launch {
            val note = startNote("Moving ${pluralize(ids.size, "project")} to ${quoted(groupName)}", locks)
            val targets = _state.value.projects.filter { it.id in ids }
            val failed = withContext(Dispatchers.IO) {
                var count = 0
                for ((index, project) in targets.withIndex()) {
                    if (projects.moveToGroup(project, groupName) { f ->
                            noteProgress(note, (index + f) / targets.size.coerceAtLeast(1))
                        } == null
                    ) {
                        count++
                    }
                    noteProgress(note, (index + 1f) / targets.size.coerceAtLeast(1))
                }
                count
            }
            refreshProjects()
            if (failed > 0) {
                finishNote(
                    note,
                    "${pluralize(failed, "project")} could not be moved into **${literalText(groupName)}**",
                    failed = true,
                )
                _state.value = _state.value.copy(
                    error = Notice("${pluralize(failed, "project")} could not be moved into **${literalText(groupName)}**."),
                )
            } else {
                // One tap moves them back out (1.530) through the same
                // `ungroupProjects` the picker's `Ungroup` calls, so the guards
                // and the note on that path are reused rather than re-derived.
                finishNote(
                    note,
                    "Moved ${pluralize(ids.size, "project")} to ${quoted(groupName)}",
                    undo = { ungroupProjects(ids) },
                )
            }
        }
    }

    /**
     * Moves selected projects into an archived group (1.489). The project
     * becomes part of that archived group and leaves the active list.
     */
    fun moveProjectsToArchivedGroup(ids: Set<String>, group: ProjectRepository.Archived) {
        if (ids.isEmpty() || !group.isGroup) return
        if (blockReadOnly(*ids.toTypedArray())) return
        val sourceFolders = _state.value.projects.filter { it.id in ids }.map { projects.directory(it.id) }
        val locks = lockKeys(ids, listOf(group.name)) +
            folderLockKeys(listOf(group.folder) + sourceFolders)
        if (blockLocked("moving them", locks)) return
        viewModelScope.launch {
            val note = startNote(
                "Moving ${pluralize(ids.size, "project")} to archived group ${quoted(group.name)}",
                locks,
            )
            val targets = _state.value.projects.filter { it.id in ids }
            val failed = withContext(Dispatchers.IO) {
                var count = 0
                for ((index, project) in targets.withIndex()) {
                    if (projects.moveToArchivedGroup(project, group) { f ->
                            noteProgress(note, (index + f) / targets.size.coerceAtLeast(1))
                        } == null
                    ) {
                        count++
                    }
                    noteProgress(note, (index + 1f) / targets.size.coerceAtLeast(1))
                }
                count
            }
            refreshProjects()
            refreshArchived()
            if (failed > 0) {
                finishNote(
                    note,
                    "${pluralize(failed, "project")} could not be moved to archived group ${quoted(group.name)}",
                    failed = true,
                )
                _state.value = _state.value.copy(
                    error = Notice(
                        "${pluralize(failed, "project")} could not be moved into archived group " +
                            "**${literalText(group.name)}**.",
                    ),
                )
            } else {
                finishNote(
                    note,
                    "Moved ${pluralize(ids.size, "project")} to archived group " +
                        quoted(group.name),
                )
            }
        }
    }

    /** Moves selected projects out of their group back into Projects/ (1.480). */
    fun ungroupProjects(ids: Set<String>) {
        if (ids.isEmpty()) return
        if (blockReadOnly(*ids.toTypedArray())) return
        val locks = lockKeys(ids)
        if (blockLocked("ungrouping them", locks)) return
        // Remember the group each project leaves so the result row's Undo can
        // put it back there (1.564).
        val origins = HashMap<String, String>()
        for (group in _state.value.groups) {
            for (id in group.projectIds) if (id in ids) origins[id] = group.name
        }
        viewModelScope.launch {
            val note = startNote("Moving ${pluralize(ids.size, "project")} back to **Projects**", locks)
            val targets = _state.value.projects.filter { it.id in ids }
            val moved = ArrayList<String>()
            val failed = withContext(Dispatchers.IO) {
                var count = 0
                for ((index, project) in targets.withIndex()) {
                    if (projects.ungroupProject(project) { f ->
                            noteProgress(note, (index + f) / targets.size.coerceAtLeast(1))
                        } == null
                    ) {
                        count++
                    } else {
                        moved += project.id
                    }
                    noteProgress(note, (index + 1f) / targets.size.coerceAtLeast(1))
                }
                count
            }
            refreshProjects()
            if (failed > 0) {
                finishNote(note, "${pluralize(failed, "project")} could not be moved out of the group", failed = true)
                _state.value = _state.value.copy(
                    error = Notice("${pluralize(failed, "project")} could not be moved out of the group."),
                )
            } else {
                val restore = origins.filterKeys { it in moved }
                finishNote(
                    note,
                    "Moved ${pluralize(ids.size, "project")} back to **Projects**",
                    undo = if (restore.isEmpty()) null else {
                        { restoreUngroupedProjects(restore) }
                    },
                )
            }
        }
    }

    /**
     * Undoes an ungroup: moves the projects back into the group(s) they came
     * from, grouped so a normal one-group undo makes one result row (1.564).
     */
    private fun restoreUngroupedProjects(origins: Map<String, String>) {
        for ((group, ids) in origins.entries.groupBy({ it.value }, { it.key })) {
            moveProjectsToGroup(ids.toSet(), group)
        }
    }

    /**
     * Renames the advanced renamer's targets in one pass (1.513): a project
     * through its folder, a group through renameGroup. A clash dedupes as
     * usual, and only the rows the preview listed are touched.
     */
    fun renameTargets(plan: List<Pair<RenameTarget, String>>) {
        if (plan.isEmpty()) return
        val readOnly = _state.value.readOnlyProjects
        val groupsByName = _state.value.groups.associateBy { it.name }
        val groupTargets = plan.filter { it.first.projectId == null }.map { it.first.name }
        val locks = lockKeys(
            plan.mapNotNull { it.first.projectId } + groupTargets.flatMap { groupsByName[it]?.projectIds.orEmpty() },
            groupTargets,
        )
        if (blockLocked("renaming them", locks)) return
        viewModelScope.launch {
            val note = startNote("Renaming ${pluralize(plan.size, "entry", "entries")}", locks)
            var done = 0
            var failed = 0
            withContext(Dispatchers.IO) {
                for ((index, pair) in plan.withIndex()) {
                    noteProgress(note, index.toFloat() / plan.size)
                    val (target, newName) = pair
                    val clean = newName.trim()
                    if (clean.isEmpty() || clean == target.name) continue
                    if (target.projectId != null) {
                        if (target.projectId in readOnly) {
                            failed++
                            continue
                        }
                        val project = projects.read(target.projectId)
                        if (project == null) {
                            failed++
                            continue
                        }
                        runCatching {
                            projects.save(project.copy(name = clean)) { f ->
                                noteProgress(note, (index + f) / plan.size)
                            }
                        }
                            .onSuccess { done++ }
                            .onFailure { failed++ }
                    } else if (groupsByName[target.name]?.projectIds.orEmpty().any { it in readOnly }) {
                        failed++
                    } else if (projects.renameGroup(target.name, clean) { f ->
                            noteProgress(note, (index + f) / plan.size)
                        } != null
                    ) {
                        done++
                    } else {
                        failed++
                    }
                }
            }
            refreshProjects()
            val groups = plan.count { it.first.projectId == null }
            val noun = selectionNoun(groups, plan.size - groups)
            finishNote(
                note,
                if (failed > 0) {
                    "Renamed $done, $failed could not be renamed"
                } else {
                    "Renamed ${pluralize(done, noun.first, noun.second)}"
                },
                failed = failed > 0,
            )
        }
    }

    /**
     * A CSV handed to the app by "Open with Lemon MTL" (1.513): a returned
     * translation sheet goes through the normal import; any other two-column
     * sheet is read as old name -> new name and the advanced renamer opens
     * with it.
     */
    fun openCsv(uri: Uri) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use {
                        it.bufferedReader().readText()
                    }
                }.getOrNull()
            }
            if (text == null) {
                _state.value = _state.value.copy(
                    error = Notice("Could not read that CSV. Check the file and try again."),
                )
                return@launch
            }
            // The sheet's own reader, so a quoted name holding a comma is one
            // cell here too (1.520).
            val rows = TranslationCsv.records(text)
            // A returned translation sheet starts with the quoted `#` prompt
            // rows, so the header is found anywhere, by its cells - the same
            // rule `TranslationCsv.parse` uses.
            val isTranslationSheet = rows.any { row ->
                val cells = row.map { it.trim().lowercase() }
                "source" in cells && "translation" in cells
            }
            if (isTranslationSheet) {
                importProject(listOf(uri), matchAcrossGroups = true)
                return@launch
            }
            val pairs = rows
                .filter {
                    it.size >= 2 && !it[0].trim().startsWith("#") &&
                        it[0].isNotBlank() && it[1].isNotBlank()
                }
                .associate { it[0].trim() to it[1].trim() }
                .filterKeys { it.lowercase() !in setOf("old", "name", "from") }
            if (pairs.isEmpty()) {
                _state.value = _state.value.copy(
                    error = Notice("That CSV holds no names to use."),
                )
                return@launch
            }
            // The list decides what matches: it may still be loading here.
            _state.value = _state.value.copy(renameCsv = pairs)
        }
    }

    /** The renamer took the CSV opened with the app. */
    fun clearRenameCsv() {
        _state.update { it.copy(renameCsv = null) }
    }

    /** Nothing in the list carries a name from the CSV. */
    fun rejectRenameCsv() {
        _state.update {
            it.copy(
                renameCsv = null,
                error = Notice("No project or group is named in that CSV."),
            )
        }
    }

    fun renameGroup(name: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        val childIds = _state.value.groups.firstOrNull { it.name == name }?.projectIds.orEmpty()
        if (blockReadOnly(*childIds.toTypedArray())) return
        val locks = lockKeys(childIds, listOf(name))
        if (blockLocked("renaming the group", locks)) return
        viewModelScope.launch {
            val note = startNote("Renaming group ${quoted(name)}", locks)
            val actual = withContext(Dispatchers.IO) {
                projects.renameGroup(name, clean) { f -> noteProgress(note, f) }
            }
            if (actual == null) {
                failNote(note, "Could not rename group to ${quoted(clean)}")
                _state.value = _state.value.copy(
                    error = Notice("Could not rename the group to **${literalText(clean)}**."),
                )
                return@launch
            }
            if (_state.value.openGroup == name) {
                _state.value = _state.value.copy(openGroup = actual)
            }
            refreshProjects()
            finishNote(note, "Renamed group to ${quoted(actual)}")
        }
    }

    fun setGroupsTranslated(names: Set<String>, translated: Boolean) {
        if (names.isEmpty()) return
        val locks = lockKeys(
            _state.value.groups.filter { it.name in names }.flatMap { it.projectIds },
            names,
        )
        viewModelScope.launch {
            val note = startNote(
                if (translated) "Marking groups as translated" else "Marking groups as not translated",
                locks,
            )
            val targets = names.toList()
            var failed = 0
            withContext(Dispatchers.IO) {
                for ((index, name) in targets.withIndex()) {
                    if (!projects.setGroupTranslated(name, translated)) failed++
                    noteFraction(note, index + 1, targets.size)
                }
            }
            refreshProjects()
            finishNote(
                note,
                if (failed > 0) "Could not change ${pluralize(failed, "group")} translated mark"
                else if (translated) "Marked ${pluralize(names.size, "group")} as translated"
                else "Marked ${pluralize(names.size, "group")} as not translated",
                failed = failed > 0,
            )
        }
    }

    fun duplicateGroup(group: ProjectGroup) {
        if (blockReadOnly(*group.projectIds.toTypedArray())) return
        val locks = lockKeys(group.projectIds, listOf(group.name))
        if (blockLocked("duplicating the group", locks)) return
        viewModelScope.launch {
            // A group is a folder of chapters: one tracked row shows progress
            // and becomes its own result line (1.534).
            val note = startNote("Duplicating group ${quoted(group.name)}", locks)
            val copy = runCatching {
                withContext(Dispatchers.IO) {
                    projects.duplicateGroup(group.name) { f -> noteProgress(note, f) }
                }
            }.getOrNull()
            if (copy == null) {
                finishNote(note, "Could not duplicate ${quoted(group.name)}", failed = true)
                _state.value = _state.value.copy(
                    error = Notice("Could not duplicate **${literalText(group.name)}**."),
                )
                return@launch
            }
            finishNote(note, "Duplicated group ${quoted(group.name)} as ${quoted(copy.name)}")
            refreshProjects()
        }
    }

    fun archiveGroups(groups: List<ProjectGroup>) {
        if (groups.isEmpty()) return
        val childIds = groups.flatMap { it.projectIds }.toSet()
        if (blockReadOnly(*childIds.toTypedArray())) return
        val locks = lockKeys(childIds, groups.map { it.name })
        val ownRunIds = childIds.mapNotNull { sessionFor(it)?.id }.toSet()
        if (blockLocked("moving them", locks, exceptIds = ownRunIds)) return
        viewModelScope.launch {
            val note = startNote("Archiving ${pluralize(groups.size, "group")}", locks)
            for (id in childIds) sessionFor(id)?.let { stopRun(it.id) }
            val movedPaths = HashSet<String>()
            val failed = withContext(Dispatchers.IO) {
                var count = 0
                for ((index, group) in groups.withIndex()) {
                    val result = runCatching {
                        projects.archiveGroup(group) { f ->
                            noteProgress(note, (index + f) / groups.size)
                        }
                    }
                    val moved = result.getOrNull()
                    if (result.isFailure || moved == null) {
                        count++
                    } else {
                        movedPaths += moved.absolutePath
                    }
                    noteProgress(note, (index + 1f) / groups.size)
                }
                count
            }
            refreshProjects()
            refreshArchived()
            if (_state.value.project?.id in childIds) closeProject()
            finishNote(
                note,
                if (failed == 0) "Archived ${pluralize(groups.size, "group")}"
                else "Archived ${groups.size - failed} of ${groups.size} groups; $failed could not be moved",
                failed = failed > 0,
                undo = undoForArchivedFolders(movedPaths),
            )
        }
    }

    fun deleteGroups(groups: List<ProjectGroup>) {
        if (groups.isEmpty()) return
        val childIds = groups.flatMap { it.projectIds }.toSet()
        if (blockReadOnly(*childIds.toTypedArray())) return
        val locks = lockKeys(childIds, groups.map { it.name })
        val ownRunIds = childIds.mapNotNull { sessionFor(it)?.id }.toSet()
        if (blockLocked("moving them", locks, exceptIds = ownRunIds)) return
        viewModelScope.launch {
            val note = startNote("Moving ${pluralize(groups.size, "group")} to the **Recycle bin**", locks)
            for (id in childIds) sessionFor(id)?.let { stopRun(it.id) }
            val failed = withContext(Dispatchers.IO) {
                var count = 0
                for ((index, group) in groups.withIndex()) {
                    if (runCatching {
                            projects.deleteGroup(group) { f ->
                                noteProgress(note, (index + f) / groups.size)
                            }
                        }.isFailure
                    ) {
                        count++
                    }
                    noteProgress(note, (index + 1f) / groups.size)
                }
                count
            }
            refreshProjects()
            refreshTrash()
            if (_state.value.project?.id in childIds) closeProject()
            finishNote(
                note,
                if (failed == 0) "Moved ${pluralize(groups.size, "group")} to the **Recycle bin**"
                else "Moved ${groups.size - failed} of ${groups.size} groups to the **Recycle bin**; $failed could not be moved",
                failed = failed > 0,
            )
        }
    }

    /**
     * Moves a mixed ticked selection of groups and projects to the Recycle bin
     * (1.481): one refresh and one note, with groups keeping their contents as
     * whole entries and projects becoming ordinary project entries.
     */
    fun deleteEntries(groups: List<ProjectGroup>, projectIds: Set<String>) {
        if (groups.isEmpty() && projectIds.isEmpty()) return
        val groupChildIds = groups.flatMap { it.projectIds }.toSet()
        val allIds = groupChildIds + projectIds
        if (blockReadOnly(*allIds.toTypedArray())) return
        val chosenProjects = _state.value.projects.filter { it.id in projectIds }
        val total = groups.size + chosenProjects.size
        if (total == 0) return
        val unit = selectionNoun(groups.size, chosenProjects.size)
        val locks = lockKeys(allIds, groups.map { it.name })
        val ownRunIds = allIds.mapNotNull { sessionFor(it)?.id }.toSet()
        if (blockLocked("moving them", locks, exceptIds = ownRunIds)) return
        viewModelScope.launch {
            val note = startNote("Moving ${pluralize(total, unit.first, unit.second)} to the **Recycle bin**", locks)
            for (id in allIds) sessionFor(id)?.let { stopRun(it.id) }
            var failed = 0
            withContext(Dispatchers.IO) {
                var step = 0
                for (group in groups) {
                    if (runCatching {
                            projects.deleteGroup(group) { f ->
                                noteProgress(note, (step + f) / total)
                            }
                        }.isFailure
                    ) {
                        failed++
                    }
                    step++
                    noteProgress(note, step.toFloat() / total)
                }
                for (project in chosenProjects) {
                    val result = runCatching {
                        projects.delete(project) { f ->
                            noteProgress(note, (step + f) / total)
                        }
                    }
                    if (result.isFailure) {
                        failed++
                        PipelineLog.line("delete: ${project.name} failed (${result.exceptionOrNull()?.message})")
                    }
                    step++
                    noteProgress(note, step.toFloat() / total)
                }
            }
            if (_state.value.project?.id in allIds) closeProject()
            refreshProjects()
            refreshTrash()
            finishNote(
                note,
                if (failed == 0) {
                    "Moved ${pluralize(total, unit.first, unit.second)} to the **Recycle bin**"
                } else {
                    "Moved ${total - failed} of $total ${unit.second} to the **Recycle bin**; " +
                        "$failed could not be moved"
                },
                failed = failed > 0,
            )
        }
    }

    /** Archives a mixed ticked selection of groups and projects in one pass (1.481). */
    fun archiveEntries(groups: List<ProjectGroup>, projectIds: Set<String>) {
        if (groups.isEmpty() && projectIds.isEmpty()) return
        val groupChildIds = groups.flatMap { it.projectIds }.toSet()
        val allIds = groupChildIds + projectIds
        if (blockReadOnly(*allIds.toTypedArray())) return
        val chosenProjects = _state.value.projects.filter { it.id in projectIds }
        val total = groups.size + chosenProjects.size
        if (total == 0) return
        val unit = selectionNoun(groups.size, chosenProjects.size)
        val locks = lockKeys(allIds, groups.map { it.name })
        val ownRunIds = allIds.mapNotNull { sessionFor(it)?.id }.toSet()
        if (blockLocked("moving them", locks, exceptIds = ownRunIds)) return
        viewModelScope.launch {
            val note = startNote("Archiving ${pluralize(total, unit.first, unit.second)}", locks)
            for (id in allIds) sessionFor(id)?.let { stopRun(it.id) }
            var failed = 0
            val movedPaths = HashSet<String>()
            withContext(Dispatchers.IO) {
                var step = 0
                for (group in groups) {
                    val result = runCatching {
                        projects.archiveGroup(group) { f ->
                            noteProgress(note, (step + f) / total)
                        }
                    }
                    val moved = result.getOrNull()
                    if (result.isFailure || moved == null) {
                        failed++
                    } else {
                        movedPaths += moved.absolutePath
                    }
                    step++
                    noteProgress(note, step.toFloat() / total)
                }
                for (project in chosenProjects) {
                    val result = runCatching {
                        projects.archive(project) { f ->
                            noteProgress(note, (step + f) / total)
                        }
                    }
                    val moved = result.getOrNull()
                    if (result.isFailure || moved == null) {
                        failed++
                        PipelineLog.line("archive: ${project.name} failed (${result.exceptionOrNull()?.message})")
                    } else {
                        movedPaths += moved.absolutePath
                    }
                    step++
                    noteProgress(note, step.toFloat() / total)
                }
            }
            if (_state.value.project?.id in allIds) closeProject()
            refreshProjects()
            refreshArchived()
            finishNote(
                note,
                if (failed == 0) {
                    "Archived ${pluralize(total, unit.first, unit.second)}"
                } else {
                    "Archived ${total - failed} of $total ${unit.second}; $failed could not be moved"
                },
                failed = failed > 0,
                undo = undoForArchivedFolders(movedPaths),
            )
        }
    }

    /** Marks a mixed ticked selection of groups and projects translated (or not) in one pass (1.481). */
    fun setEntriesTranslated(
        groups: List<ProjectGroup>,
        projectIds: Set<String>,
        translated: Boolean,
    ) {
        if (groups.isEmpty() && projectIds.isEmpty()) return
        if (blockReadOnly(*projectIds.toTypedArray())) return
        val chosenProjects = _state.value.projects.filter { it.id in projectIds }
        val groupNames = groups.mapTo(HashSet()) { it.name }
        val total = groupNames.size + chosenProjects.size
        if (total == 0) return
        val unit = selectionNoun(groupNames.size, chosenProjects.size)
        val locks = lockKeys(projectIds + groups.flatMap { it.projectIds }, groupNames)
        viewModelScope.launch {
            val note = startNote(
                if (translated) "Marking ${pluralize(total, unit.first, unit.second)} as translated"
                else "Marking ${pluralize(total, unit.first, unit.second)} as not translated",
                locks,
            )
            var failed = 0
            withContext(Dispatchers.IO) {
                var step = 0
                for (name in groupNames) {
                    val ok = runCatching { projects.setGroupTranslated(name, translated) }
                        .getOrDefault(false)
                    if (!ok) failed++
                    step++
                    noteProgress(note, step.toFloat() / total)
                }
                for (project in chosenProjects) {
                    val ok = runCatching {
                        projects.setTranslated(project.id, translated) { f ->
                            noteProgress(note, (step + f) / total)
                        }
                    }.getOrDefault(false)
                    if (!ok) failed++
                    step++
                    noteProgress(note, step.toFloat() / total)
                }
            }
            refreshProjects()
            finishNote(
                note,
                when {
                    failed > 0 && translated ->
                        "Marked ${total - failed} of $total ${unit.second} as translated; " +
                            "$failed could not be updated"
                    failed > 0 ->
                        "Marked ${total - failed} of $total ${unit.second} as not translated; " +
                            "$failed could not be updated"
                    translated ->
                        "Marked ${pluralize(total, unit.first, unit.second)} as translated"
                    else ->
                        "Marked ${pluralize(total, unit.first, unit.second)} as not translated"
                },
                failed = failed > 0,
            )
        }
    }

    fun disbandGroups(groups: List<ProjectGroup>) {
        if (groups.isEmpty()) return
        val childIds = groups.flatMap { it.projectIds }.toSet()
        if (blockReadOnly(*childIds.toTypedArray())) return
        val locks = lockKeys(childIds, groups.map { it.name })
        if (blockLocked("disbanding the group", locks)) return
        // Snapshot each group and its projects' original names before the
        // folders move, so Undo can put back exactly what was there (1.564).
        val namesById = _state.value.projects.associate { it.id to it.name }
        val snapshots = groups.map { group ->
            group to group.projectIds.mapNotNull { id ->
                namesById[id]?.let { id to it }
            }.toMap()
        }
        viewModelScope.launch {
            val note = startNote(
                if (groups.size == 1) "Disbanding ${quoted(groups.single().name)}"
                else "Disbanding ${pluralize(groups.size, "group")}",
                locks,
            )
            val failed = withContext(Dispatchers.IO) {
                var count = 0
                for ((index, group) in groups.withIndex()) {
                    if (!projects.disbandGroup(group.name) { f ->
                            noteProgress(note, (index + f) / groups.size)
                        }
                    ) {
                        count++
                    }
                    noteProgress(note, (index + 1f) / groups.size)
                }
                count
            }
            refreshProjects()
            if (failed > 0) {
                finishNote(
                    note,
                    "Could not disband ${pluralize(failed, "group")}; projects still inside were kept",
                    failed = true,
                )
                _state.value = _state.value.copy(
                    error = Notice("Could not disband ${pluralize(failed, "group")}; projects still inside were kept."),
                )
            } else if (groups.size == 1) {
                finishNote(
                    note,
                    "Disbanded ${quoted(groups.single().name)}",
                    undo = { restoreDisbandedGroups(snapshots) },
                )
            } else {
                finishNote(
                    note,
                    "Disbanded ${pluralize(groups.size, "group")}",
                    undo = { restoreDisbandedGroups(snapshots) },
                )
            }
        }
    }

    /**
     * Undoes a disband: recreates each group with its original name and
     * metadata and moves its projects back under their original names
     * (1.564). A taken group name falls back to a numbered name; a missing
     * project is reported and the rest still comes back.
     */
    private fun restoreDisbandedGroups(snapshots: List<Pair<ProjectGroup, Map<String, String>>>) {
        if (snapshots.isEmpty()) return
        val childIds = snapshots.flatMap { it.first.projectIds }.toSet()
        if (blockReadOnly(*childIds.toTypedArray())) return
        val locks = lockKeys(childIds, snapshots.map { it.first.name })
        if (blockLocked("restoring the group", locks)) return
        viewModelScope.launch {
            val note = startNote(
                if (snapshots.size == 1) "Restoring ${quoted(snapshots.single().first.name)}"
                else "Restoring ${pluralize(snapshots.size, "group")}",
                locks,
            )
            val failed = withContext(Dispatchers.IO) {
                var count = 0
                for ((index, snapshot) in snapshots.withIndex()) {
                    val (group, names) = snapshot
                    if (!projects.restoreDisbandedGroup(group, names) { f ->
                            noteProgress(note, (index + f) / snapshots.size)
                        }
                    ) {
                        count++
                    }
                    noteProgress(note, (index + 1f) / snapshots.size)
                }
                count
            }
            refreshProjects()
            if (failed > 0) {
                finishNote(note, "Could not restore ${pluralize(failed, "group")}", failed = true)
                _state.value = _state.value.copy(
                    error = Notice("Could not restore ${pluralize(failed, "group")}."),
                )
            } else if (snapshots.size == 1) {
                finishNote(note, "Restored ${quoted(snapshots.single().first.name)}")
            } else {
                finishNote(note, "Restored ${pluralize(snapshots.size, "group")}")
            }
        }
    }

    /**
     * Imports from the project list, one file or a whole batch.
     *
     * A CSV is not a project: its file name (`<project> translated.csv`, the
     * older `<project>_translated.csv`, or `<project>.csv`, or the grouped
     * `<group> -- <project>` form) picks the project it belongs to within the
     * open list level. Its guidance rows are ignored: a returned sheet carries
     * old guidance, and importing it must not change a profile. A single image
     * or archive opens as before; a batch imports everything and stays on the
     * list, which is what makes “import ch1, ch2, ch3, then select them” work.
     *
     * [matchAcrossGroups] is for a sheet the app was opened on (`Open with`):
     * there is no list level to be scoped to, so a project inside a group is
     * matched by its group-prefixed name too (1.516).
     */
    fun importProject(uris: List<Uri>, matchAcrossGroups: Boolean = false) {
        if (uris.isEmpty()) return
        val groupName = _state.value.openGroup
        // A run saves a whole project after each page; importing into one while
        // it is being written would lose the import or the page.
        if (pipelineBusy()) {
            _state.value = _state.value.copy(
                error = Notice("A run or export is still active; wait for it to finish."),
            )
            return
        }
        val knownProjects = _state.value.projects
        val knownGroups = _state.value.groups
        viewModelScope.launch {
            // Ask before the activity entry or any write exists: cancelling the
            // choice must leave no import running.
            val (promptNames, importLocks) = runCatching {
                withContext(Dispatchers.IO) {
                    val names = csvTargetsWithTranslations(uris, groupName)
                    val targetIds = csvTargetIds(uris, groupName, matchAcrossGroups, knownProjects, knownGroups)
                    names to lockKeys(targetIds, listOfNotNull(groupName))
                }
            }.getOrDefault(emptyList<String>() to lockKeys(emptyList(), listOfNotNull(groupName)))
            if (blockLocked("importing into them", importLocks)) return@launch
            val csvMode = if (promptNames.isNotEmpty()) {
                askCsvImportMode(promptNames) ?: return@launch
            } else {
                CsvImportMode.FILL_EMPTY
            }
            // The list's import reads every file before anything shows, which read
            // as a button that did nothing on a multi-image batch. The strip is the
            // progress UI, exactly as it is for an import inside a project.
            val entry = ActivityEntry(
                newId("a"),
                "Importing…",
                state = ActivityState.RUNNING,
                // Reading files has no handle to cancel from here.
                stoppable = false,
                locks = importLocks,
            )
            addActivity(entry)
            importing = true
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    // Imports are scoped to the list level being viewed: a root
                    // import cannot pick a project hidden inside a group
                    // (1.480) - unless the sheet was opened from another app,
                    // where there is no level to be scoped to (matchAcrossGroups,
                    // 1.516).
                    val known = (if (groupName == null) {
                        projects.rootProjects()
                    } else {
                        projects.projectsInGroup(groupName)
                    }).toMutableList()
                    val outsideProjects: List<Pair<String?, Project>> = if (groupName == null) {
                        emptyList()
                    } else {
                        projects.rootProjects().map { null to it } +
                            projects.groups()
                                .filter { it.name != groupName }
                                .flatMap { group ->
                                    projects.projectsInGroup(group.name).map { group.name to it }
                                }
                    }
                    // What this batch created, for the refresh: a listing right
                    // after the write can miss the new folders (1.187).
                    val added = mutableListOf<Project>()
                    var imported = 0
                    var applied = 0
                    var translated = 0
                    val images = ArrayList<Uri>()
                    var skipped = 0
                    var sheetSkipped = 0
                    var sheetHint: String? = null
                    val fontStack = settings.fonts()
                    val textDefaults = settings.textDefaults()
                    for ((index, uri) in uris.withIndex()) {
                        updateActivity(entry.id) {
                            it.copy(progress = index.toFloat() / uris.size.coerceAtLeast(1))
                        }
                        if (imports.isCsv(uri)) {
                            val name = TranslationCsv.projectNameOf(imports.displayName(uri))
                            // Compare in file-safe form, with the current
                            // group's prefixed name or the legacy bare name.
                            val across = if (matchAcrossGroups && groupName == null) {
                                // No level to be scoped to (a sheet opened from
                                // another app): a grouped project matches by
                                // its own group's prefixed name (1.516).
                                projects.groups().flatMap { group ->
                                    projects.projectsInGroup(group.name)
                                        .filter { csvNameMatchesProject(name, it.name, group.name) }
                                        .map { group.name to it }
                                }
                            } else {
                                emptyList()
                            }
                            val target = known.firstOrNull {
                                csvNameMatchesProject(name, it.name, groupName)
                            } ?: across.singleOrNull()?.second
                            // A sheet that names no project here has nowhere to
                            // go. If the name exists at another level, say it
                            // may be inside a group instead of guessing (1.480).
                            if (target == null) {
                                val anywhere = if (groupName == null) {
                                    projects.groups().any { group ->
                                        projects.projectsInGroup(group.name).any { project ->
                                            csvNameMatchesProject(name, project.name, group.name)
                                        }
                                    }
                                } else {
                                    outsideProjects.any { (scopeGroup, project) ->
                                        csvNameMatchesProject(name, project.name, scopeGroup)
                                    }
                                }
                                if (across.map { it.first }.distinct().size > 1) {
                                    // Guessing here would put one group's answers
                                    // into another's project (1.520).
                                    sheetHint = "That name is in more than one group (" +
                                        across.map { it.first }.distinct().sorted().joinToString(", ") +
                                        "). Open the project and import the sheet there."
                                } else if (anywhere && groupName == null) {
                                    sheetHint = "Can't find the project. It might be inside a group; " +
                                        "open the project and import the sheet there."
                                } else if (anywhere) {
                                    sheetHint = "Can't find the project in this group. It might be in the " +
                                        "project list or another group; open the project and import the sheet there."
                                } else if (groupName == null) {
                                    sheetHint = "Can't find the project. Open the project and import the sheet there."
                                } else {
                                    sheetHint = "Can't find the project in this group. Open the project and " +
                                        "import the sheet there."
                                }
                                skipped++
                                sheetSkipped++
                                continue
                            }
                            if (blockReadOnly(target.id)) {
                                skipped++
                                sheetSkipped++
                                continue
                            }
                            val outcome = imports.importCsv(target, uri, fontStack, textDefaults, csvMode)
                            if (outcome == null) {
                                skipped++
                            } else {
                                applied++
                                translated += outcome.applied
                                // The next sheet for this project must apply to
                                // the rows this one just wrote, not to the
                                // snapshot the batch started with.
                                val at = known.indexOfFirst { it.id == target.id }
                                if (at >= 0) known[at] = outcome.project
                                // `outcome.skipped` counts rows left blank by the
                                // chatbot, not files: they are not failures and
                                // must not be reported as skipped files.
                            }
                            continue
                        }
                        val archive = imports.importProject(uri, groupName, settings.instructionProfile)
                        if (archive != null) {
                            imported++
                            // A failed profile write keeps the guidance in the
                            // scene rather than naming a file that is not there.
                            val filed = fileImportedGuidance(archive) ?: archive
                            val withSecondary = applyAutoSecondaryProfile(filed, profileNamesForAuto())
                            known += withSecondary
                            added += withSecondary
                            continue
                        }
                        images += uri
                    }
                    // Pages of one chapter are picked together and belong in
                    // one project: a batch of images is many pages, not many
                    // projects. The import sorts them by name, so the order is
                    // the chapter's rather than the picker's (1.337).
                    //
                    // The name is `untitled N` from a stored counter, not the
                    // first file's: every later chapter used to want the same
                    // name. The counter only moves forward, so a rename or a
                    // delete never reuses a number.
                    if (images.isNotEmpty()) {
                        val label = "untitled ${settings.nextUntitled(Untitled.highest(known.map { it.name }))}"
                        val project = projects.create(
                            label,
                            settings.targetLanguage,
                            groupName,
                            settings.instructionProfile,
                        )
                        val pageResult = imports.import(project, images)
                        if (pageResult.added == 0) {
                            // Not readable images at all: do not leave an empty
                            // project behind.
                            projects.delete(project)
                            skipped += images.size
                        } else {
                            imported++
                            val withSecondary = applyAutoSecondaryProfile(
                                pageResult.project,
                                profileNamesForAuto(),
                            )
                            known += withSecondary
                            added += withSecondary
                        }
                    }
                    ProjectImport(
                        imported = imported,
                        applied = applied,
                        translated = translated,
                        skipped = skipped,
                        sheetSkipped = sheetSkipped,
                        added = added,
                        sheetHint = sheetHint,
                    )
                }
            }
            val failure = result.exceptionOrNull()?.message.orEmpty()
            val outcome = result.getOrNull()
            val parts = buildList {
                if (outcome != null) {
                    if (outcome.imported > 0) add("Imported ${pluralize(outcome.imported, "project")}")
                    if (outcome.applied > 0) {
                        add(
                            "Applied ${pluralize(outcome.applied, "translation sheet")}" +
                                if (outcome.translated > 0) {
                                    " (${pluralize(outcome.translated, "line")})"
                                } else {
                                    ""
                                },
                        )
                    }
                    if (outcome.skipped > outcome.sheetSkipped) {
                        add("${pluralize(outcome.skipped - outcome.sheetSkipped, "file")} skipped")
                    }
                    if (outcome.sheetSkipped > 0) {
                        add("${pluralize(outcome.sheetSkipped, "sheet")} skipped")
                    }
                }
            }
            val empty = outcome != null && parts.isEmpty()
            // Nothing imported and no sheet applied is a failure however it was
            // counted: a file that was "skipped" did not become a project.
            val nothing = outcome != null && outcome.imported == 0 && outcome.applied == 0
            val failed = result.isFailure || nothing
            // The result belongs in the activity bar, not a banner over the
            // list: Importing… becomes Imported or Import failed (1.264), and
            // the reason a file did not land is the row's second line (1.267).
            finishActivity(
                entry.id,
                if (failed) ActivityState.FAILED else ActivityState.DONE,
                when {
                    result.isFailure -> failure
                    nothing && outcome != null && outcome.sheetSkipped > 0 ->
                        outcome.sheetHint ?: (
                            "${pluralize(outcome.sheetSkipped, "sheet")} skipped: no project " +
                                "with that name."
                            )
                    nothing && outcome != null && outcome.skipped > 0 ->
                        "${pluralize(outcome.skipped, "file")} skipped: not a project, " +
                            "readable page or translation sheet."
                    nothing || empty ->
                        "Those files are not Lemon MTL projects, readable pages or translation sheets."
                    else -> ""
                },
                title = if (failed) "Import failed" else parts.joinToString(" · "),
            )
            if (failed) playChime()
            if (outcome != null && !nothing) {
                // Always the list, even for a single file: what was imported
                // is a row to open when the user says so.
                refreshProjects(also = outcome.added)
                _state.value = _state.value.copy(
                    revealProjectId = outcome.added.firstOrNull()?.id
                        ?: _state.value.revealProjectId,
                )
            }
            importing = false
        }
    }

    /**
     * An imported project's guidance gets a profile of its own, named after the
     * project (1.189).
     *
     * A project archive carries the guidance the chapter was translated with,
     * and the scene pins it to the project. Filed here as
     * `Instructions/<project name>.txt`, it is a profile like any other: the
     * sheet names it, the folder holds an editable copy, and the user's own
     * profiles are untouched. A name already in use becomes " (2)".
     *
     * Runs on the import's IO block; returns the project to show, or null when
     * the profile file could not be written (the chapter then keeps the guidance
     * in its scene, and no name points at a missing file - 1.243).
     */
    private data class FiledProfile(val name: String, val created: Boolean)

    /**
     * Files [text] as a profile named after [projectName], or reuses that
     * profile when it already holds the same text (1.573): the first profile
     * with the project's name is shared instead of creating `Name (2).txt`.
     * A different, missing or unreadable file still gets the next free name.
     * Must be called off the main thread and, where the caller writes profiles
     * under it, inside `instructionWrites`.
     */
    private fun fileOwnGuidance(projectName: String, text: String): FiledProfile? {
        val preferred = projects.instructionProfileName(projectName)
        if (projects.readInstructions(preferred) == text) {
            synchronized(profileTexts) { profileTexts[preferred] = text }
            clearProfileFailure(preferred)
            return FiledProfile(preferred, created = false)
        }
        val unique = projects.uniqueProfileName(projectName)
        if (!projects.writeInstructions(unique, text)) return null
        synchronized(profileTexts) { profileTexts[unique] = text }
        clearProfileFailure(unique)
        return FiledProfile(unique, created = true)
    }

    /** Drops a profile this filing created; a reused existing profile stays. */
    private fun discardFiledProfile(profile: FiledProfile, text: String) {
        if (!profile.created) return
        projects.discardInstructionProfile(profile.name)
        synchronized(profileTexts) {
            if (profileTexts[profile.name] == text) profileTexts.remove(profile.name)
        }
    }

    private fun fileImportedGuidance(project: Project, clearSecond: Boolean = true): Project? {
        if (!project.run.instructionsChosen) return project
        val text = project.instructions
        if (text.isBlank()) return project
        val filed = fileOwnGuidance(project.name, text) ?: return null
        val name = filed.name
        // The scene may have gained a page since [project] was read; applying
        // the filed profile to the project as it stands on disk keeps it
        // (1.339).
        val updated = projects.updateScene(project.id) { latest ->
            latest.copy(
                run = latest.run.copy(
                    instructionsProfile = name,
                    // An imported chapter's second name may not exist on this
                    // phone (1.329); a local one does, and keeps it (1.339).
                    instructionsProfile2 = if (clearSecond) "" else latest.run.instructionsProfile2,
                ),
            )
        }
        if (updated == null) {
            // The scene was not saved, so only a newly created file is
            // unreferenced; a reused profile stays where it was.
            discardFiledProfile(filed, text)
            return null
        }
        viewModelScope.launch { addInstructionProfileMeta(name, text) }
        return updated
    }

    private data class ProjectImport(
        val imported: Int,
        /** The projects this batch wrote, shown without waiting for a re-read. */
        val added: List<Project> = emptyList(),
        val applied: Int,
        val translated: Int,
        val skipped: Int,
        /** Part of [skipped] that is sheets with no project, not files (1.270). */
        val sheetSkipped: Int = 0,
        /** Hint when a skipped sheet's project exists at another list level (1.480). */
        val sheetHint: String? = null,
    )

    /**
     * Replaces the open scene after a run finished or paused: a detached
     * background run's project, or one opened read-only while this session's
     * run was writing it (1.560). The snapshot held in memory predates the
     * run's page writes, so keeping it would let a later save overwrite them;
     * the undo stack is stale for the same reason.
     */
    private suspend fun reloadFinishedReadOnly(ids: Set<String>): Boolean {
        if (ids.isEmpty()) return false
        val open = _state.value.project ?: return false
        if (open.id !in ids) return false
        // While a run-opened project is still marked RUNNING it cannot be
        // edited, so any scene with the same id is this read-only view (the
        // open-time refresh may have swapped its object). The detached-run
        // caller clears readOnlyProjects before reloading, so there the exact
        // opened object is the guard against overwriting a user edit.
        val releaseReadOnly = _state.value.openedReadOnly == ReadOnlySource.RUNNING
        // A save scheduled before the run finished would carry the stale scene,
        // and the read-only flag is already cleared here.
        saveJob?.cancel()
        saveJob = null
        // An older stored-history read must not land after this reload's stack.
        historyLoadJob?.cancel()
        historyLoadJob = null
        val current = withContext(Dispatchers.IO) { projects.read(open.id) } ?: return false
        // The batch run saved one undo step per project before writing it, so
        // reload that saved history instead of dropping every step (1.449).
        val clearGeneration = historyClearGeneration
        val stored = withContext(Dispatchers.IO) {
            if (clearingHistory) null
            else runCatching { historyStore.read(current)?.snapshot }.getOrNull()
        }
        val stateNow = _state.value
        if (stateNow.project?.id != open.id) return false
        if (!releaseReadOnly && stateNow.project !== open) return false
        var applied = false
        _state.update { state ->
            if (state.project?.id != open.id ||
                (!releaseReadOnly && state.project !== open)
            ) {
                applied = false
                return@update state
            }
            applied = true
            val pageIds = current.pages.mapTo(HashSet()) { it.id }
            val textIds = current.pages.flatMapTo(HashSet()) { page -> page.text.map { it.id } }
            state.copy(
                project = current,
                activePageId = state.activePageId?.takeIf { it in pageIds }
                    ?: current.pages.firstOrNull()?.id,
                selectedPages = state.selectedPages.filterTo(HashSet()) { it in pageIds },
                selectedTexts = state.selectedTexts.filterTo(HashSet()) { it in textIds },
                sizeEditing = false,
            )
        }
        if (!applied) return false
        history.clear()
        historyDirty = false
        sessionHistory.remove(open.id)
        if (
            !clearingHistory &&
            clearGeneration == historyClearGeneration &&
            stored != null && !stored.isEmpty
        ) {
            history.restore(stored.undo, stored.redo)
        }
        syncHistory()
        ensurePageFonts(current)
        return true
    }

    /**
     * True when [projectId] is the background run's project, a project opened
     * read-only while this session's run was writing it (1.560), or an
     * archived/trash preview (1.490). Exports may run on a preview but never on
     * a project a run is writing (1.522); every edit entry point blocks all of
     * them.
     */
    private fun isReadOnly(projectId: String?): Boolean {
        if (projectId == null) return false
        val state = _state.value
        return projectId in state.readOnlyProjects ||
            (state.openedReadOnly != null && state.project?.id == projectId)
    }

    /**
     * Refuses an edit to a read-only project and asks for the warning. Returns
     * true when it did (the caller must stop).
     */
    private fun blockReadOnly(vararg projectIds: String?): Boolean {
        val hit = projectIds.any(::isReadOnly)
        if (hit) _state.update { it.copy(readOnlyPrompt = true) }
        return hit
    }

    /** A UI-level edit entry point (the inline editor) asks the same guard. */
    fun warnReadOnlyEdit() {
        _state.value.project?.id?.let(::warnReadOnly)
    }

    /** A UI-level action on a list row asks the guard without opening it. */
    fun warnReadOnly(projectId: String) {
        if (isReadOnly(projectId)) _state.update { it.copy(readOnlyPrompt = true) }
    }

    fun dismissReadOnlyPrompt() {
        if (_state.value.readOnlyPrompt) _state.update { it.copy(readOnlyPrompt = false) }
    }

    /** Opens an archived project in the editor without restoring it (1.490). */
    fun openArchivedReadOnly(entry: ProjectRepository.Archived) {
        openReadOnlyFolder(entry.folder, ReadOnlySource.ARCHIVED, entry.name)
    }

    /** Opens a project in the Recycle bin in the editor without restoring it (1.490). */
    fun openTrashedReadOnly(entry: ProjectRepository.Trashed) {
        openReadOnlyFolder(entry.folder, ReadOnlySource.RECYCLE_BIN, entry.name)
    }

    private fun openReadOnlyFolder(folder: java.io.File, source: ReadOnlySource, name: String) {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { projects.openReadOnly(folder) }
            if (loaded == null) {
                projects.closeReadOnly()
                _state.value = _state.value.copy(
                    error = Notice(
                        "Could not open **${literalText(name)}**. It may have been moved or deleted.",
                    ),
                )
                return@launch
            }
            openProject(loaded, readOnlySource = source)
        }
    }

    fun openProject(project: Project, readOnlySource: ReadOnlySource? = null) {
        if (replacingImages) return
        // Opening another project straight from one (not through the list)
        // must not lose the one that was on screen. Opening the one already
        // there is a no-op, not a reason to clear its stacks.
        val previous = _state.value.project
        if (previous != null) {
            if (previous.id == project.id && readOnlySource == _state.value.openedReadOnly) return
            // A read-only project's stack belongs to the background run; do
            // not keep a stale copy for a later reopen.
            if (!isReadOnly(previous.id)) keepSessionHistory(previous)
            if (previous.id != project.id && _state.value.openedReadOnly != null) {
                projects.closeReadOnly(previous.id)
            }
        }
        // A background run owns this project's scene, and an archived/trash
        // preview must stay read-only: opening either is a read, and stamping
        // `lastUsedAt` or restoring a missing profile would write. On a normal
        // open, a named profile missing from Instructions/ is copied back from
        // this project's own backup before anything resolves its guidance
        // (1.540, 1.545).
        // A run in this session that is still writing the project owns its
        // scene; opening it gives the same read-only view as a reopened app
        // after a swipe (1.560). A paused run is not writing and stays
        // editable, as before. A plan that has finished still has a session in
        // the list; its fresh disk scene must be read too, because the row is
        // a snapshot from before the run wrote it (1.561).
        val liveSession = synchronized(sessions) {
            sessions.any { session ->
                !session.stopped && session.plans.any { it.projectId == project.id }
            }
        } || (BackgroundRuns.keepAlive && project.id in BackgroundRuns.projectIds())
        val source = readOnlySource
            ?: if (liveRunLocked(project.id)) ReadOnlySource.RUNNING else null
        val readOnlyOpen = source != null || isReadOnly(project.id)
        if (!readOnlyOpen) restoreProfilesNow(project)
        val openedAt = System.currentTimeMillis()
        var opened = (if (liveSession) projects.read(project.id) ?: project else project)
            .copy(lastUsedAt = openedAt)
        if (!readOnlyOpen && _settings.value.instructionProfilesLoaded) {
            val active = _settings.value.instructionProfile
            // A legacy follow-Settings project is pinned once on open (1.573);
            // the startup pass and refresh normally did this already.
            val pinned = opened.pinLegacyProfile(active)
            if (pinned != opened) {
                opened = (projects.updateScene(opened.id) { current ->
                    current.pinLegacyProfile(active)
                } ?: pinned).copy(lastUsedAt = openedAt)
            }
            // A named primary whose file is gone (deleted outside the app, or a
            // profile deleted while this project was closed) becomes an explicit
            // `None`; it never pulls Settings' active profile (1.573). The
            // backup restore above already had its chance.
            val ref = opened.run.instructionsProfile
            if (ref.isNotBlank() && !profileKnown(ref)) {
                opened = (projects.updateScene(opened.id) { current ->
                    if (current.run.instructionsProfile == ref) {
                        current.withoutProfiles(setOf(ref))
                    } else {
                        current
                    }
                } ?: opened.withoutProfiles(setOf(ref))).copy(lastUsedAt = openedAt)
            }
            if (_settings.value.autoSecondaryProfile) {
                opened = applyAutoSecondaryProfile(
                    opened,
                    _settings.value.instructionProfiles,
                ).copy(lastUsedAt = openedAt)
            }
        }
        if (!readOnlyOpen) {
            runCatching { projects.touch(project.id, openedAt) }
                .onFailure {
                    PipelineLog.line("project: could not record last use of ${project.name}: ${it.message}")
                }
        }
        historyLoadJob?.cancel()
        historyLoadJob = null
        history.clear()
        historyDirty = false
        if (readOnlyOpen) sessionHistory.remove(opened.id)
        // A run for this project may still be writing pages and overlays. The
        // project object from the list is a snapshot from before those writes;
        // do not sweep with it (that deleted the live run's new overlays).
        val pageIds = opened.pages.mapTo(HashSet()) { it.id }
        _state.value = _state.value.copy(
            project = opened,
            openedReadOnly = source,
            // A preview's export lands under the group it came from; the card
            // has no active group to read it from (1.524). A running project
            // is in the active tree, so its group is found normally.
            openedReadOnlyGroup = if (source == ReadOnlySource.ARCHIVED || source == ReadOnlySource.RECYCLE_BIN) {
                projects.groupOfPreview(opened.id)
            } else {
                null
            },
            switchProfilePrompt = null,
            // Back on the page this project was left on, so a 30-page chapter
            // resumes where the reading stopped. A page deleted since then
            // falls back to the first.
            activePageId = opened.pages.firstOrNull { it.id == settings.lastPage(opened.id) }?.id
                ?: opened.pages.firstOrNull()?.id,
            // The chapter's own stage ticks, scope and ticks; the models are
            // the app's (1.212/1.218/1.221).
            stages = effectiveRun(opened).stages,
            scope = opened.run.scopeOrDefault(),
            selectedPages = opened.run.selectedPages.filterTo(HashSet()) { it in pageIds },
            selectedTexts = emptySet(),
            sizeEditing = false,
            readOnlyPrompt = false,
            error = null,
            replaceImagePrompt = null,
        )
        clearPendingReplace()
        // A run for another project keeps going; starting a run pauses it and
        // resumes it when the new one finishes. Merely opening a project does
        // not disturb anything.
        publishRuns()
        // A legacy or import-fallback `This project` is filed under the
        // project's name as soon as this open has a chance to write it (1.412).
        if (!readOnlyOpen) {
            adoptGuidanceJob = viewModelScope.launch { adoptOwnGuidance(opened) }
        }
        // The banner counts the app's models (1.210).
        refreshModelState()
        syncHistory()
        // A project left earlier in this session comes back with its undo and
        // redo. Leaving a project is not closing the app, and the session's
        // stack is newer than the folder, so the folder is not read for it.
        val kept = sessionHistory.remove(opened.id)
        if (readOnlyOpen) {
            // A background run owns this project's pages; a pre-run undo stack
            // would let Undo overwrite them, so none is restored.
        } else if (kept != null) {
            history.restore(kept.snapshot.undo, kept.snapshot.redo)
            // If persistence is on, the folder may be a write behind (the
            // stack was kept in memory while the setting was off).
            historyDirty = _settings.value.persistHistory
            syncHistory()
            val refs = historyStore.references(kept.snapshot)
            if (!liveSession) {
                viewModelScope.launch(Dispatchers.IO) {
                    val current = projects.read(opened.id) ?: opened
                    projects.sweep(current, refs.cleanup, refs.masks, refs.images)
                }
            }
            PipelineLog.line(
                "history: ${opened.name} restored ${kept.snapshot.undo.size} undo and " +
                    "${kept.snapshot.redo.size} redo step(s) from this session",
            )
        } else {
            // The stored history is read before the sweep, because it names the
            // overlays that are no longer any page's current state and the sweep
            // must not take them away. Reading is unconditional: a project that
            // carries a history - imported, copied back by hand, or kept from when
            // the setting was on - gets its arrows, and nothing is deleted on the
            // way in.
            val clearGeneration = historyClearGeneration
            historyLoadJob = viewModelScope.launch(Dispatchers.IO) {
                // A clear is deleting these folders; skip the read and sweep
                // rather than restoring a stack that is being removed (1.400).
                if (clearingHistory) return@launch
                val stored = historyStore.read(opened)
                if (clearingHistory || clearGeneration != historyClearGeneration) return@launch
                if (!liveSession) {
                    // Read the scene as it is on disk, not the stale list object:
                    // a run may have saved pages since the list was built.
                    val current = projects.read(opened.id) ?: opened
                    projects.sweep(
                        current,
                        stored?.cleanup.orEmpty(),
                        stored?.masks.orEmpty(),
                        stored?.images.orEmpty(),
                    )
                }
                val snapshot = stored?.snapshot
                if (snapshot != null && !snapshot.isEmpty) {
                    withContext(Dispatchers.Main) {
                        // Only if nothing was edited while the folder was read.
                        val stillOpen = _state.value.project?.id == opened.id
                        if (
                            stillOpen &&
                            !clearingHistory &&
                            clearGeneration == historyClearGeneration &&
                            history.undoDepth == 0 &&
                            !historyDirty
                        ) {
                            history.restore(snapshot.undo, snapshot.redo)
                            syncHistory()
                            PipelineLog.line(
                                "history: ${opened.name} restored " +
                                    "${snapshot.undo.size} undo and ${snapshot.redo.size} redo step(s)",
                            )
                        }
                    }
                }
            }
        }
        // A live run's pages are on disk while the list row is stale; show them
        // once it settles, but only if the user has not edited the open scene in
        // the meantime (the state still points at the object just opened). A
        // running project is read-only, so the run's own page patches may have
        // replaced the object without any user edit; reloading from disk is
        // still safe and is what keeps the first pages from staying stale.
        if (liveSession) {
            viewModelScope.launch(Dispatchers.IO) {
                val current = projects.read(opened.id) ?: return@launch
                withContext(Dispatchers.Main) {
                    val state = _state.value
                    val sameScene = state.project === opened ||
                        (source == ReadOnlySource.RUNNING && state.project?.id == opened.id)
                    if (sameScene) {
                        val active = state.activePageId
                            ?.takeIf { id -> current.pages.any { it.id == id } }
                            ?: current.pages.firstOrNull()?.id
                        _state.value = state.copy(project = current, activePageId = active)
                        ensurePageFonts(current)
                    }
                }
            }
        }
        // Faces the project uses but this install has not fetched yet.
        ensurePageFonts(opened)
    }

    /**
     * Keeps the open project's stacks for the rest of the session: walking back
     * to the project list must not throw them away. A full app close is what
     * drops them (unless persistence is on); the newest steps are kept, the
     * same depth a folder stores.
     */
    private fun keepSessionHistory(project: Project) {
        val snapshot = HistorySnapshot(
            undo = history.undoEntries().takeLast(PERSISTED_STEPS),
            redo = history.redoEntries().takeLast(PERSISTED_STEPS),
        )
        if (snapshot.isEmpty) {
            sessionHistory.remove(project.id)
        } else {
            sessionHistory[project.id] = KeptHistory(project, snapshot)
        }
    }

    /**
     * Back to the project list. Nothing asks: leaving a project keeps its run
     * going (the list shows it in the strip), so there is nothing to confirm.
     * This stops the project's small work — the page job and the export — and
     * leaves the service alone while a run or a model download still needs it.
     * A banner model download is not project work and keeps running; it is
     * visible again on the list's banner.
     */
    fun closeProject() {
        if (replacingImages) {
            _state.value = _state.value.copy(
                error = Notice("Wait for the image replacement to finish before closing the project."),
            )
            return
        }
        stopProjectWork()
        exportJob?.cancel()
        exportJob = null
        exportActivityId?.let { finishActivity(it, ActivityState.STOPPED, "Stopped") }
        exportActivityId = null
        stopServiceIfIdle()
        saveNow()
        // Keep the stacks for the rest of the session before they are cleared:
        // returning to the list and opening the project again must not lose
        // undo/redo. The folder is written only with persistence on; with it
        // off, a full app close drops what memory holds (see [shutdown]).
        // A read-only project's stack is the run's to replace; keeping it would
        // let a later reopen undo pages the run wrote.
        val open = _state.value.project
        val externalReadOnly = open?.id?.takeIf { _state.value.openedReadOnly != null }
        if (!isReadOnly(open?.id)) {
            open?.let { keepSessionHistory(it) }
            if (_settings.value.persistHistory) {
                saveHistory()
            }
        }
        _state.value = _state.value.copy(
            project = null,
            openedReadOnly = null,
            openedReadOnlyGroup = null,
            activePageId = null,
            selectedPages = emptySet(),
            selectedTexts = emptySet(),
            sizeEditing = false,
            switchProfilePrompt = null,
            replaceImagePrompt = null,
            // Back to the list's default ticks: the ticks on screen are the
            // open chapter's own since `openProject` (1.212). A new project
            // always starts on Current page (1.218).
            stages = settings.runStages ?: UiState().stages,
            scope = Scope.PAGE,
            // A tool is chosen for the page in hand, not for the app: coming
            // back to a project should not hand you a brush you last picked in
            // another one. The Properties mask eye resets with the page too.
            tool = Tool.SELECT,
            showMask = false,
        )
        publishRuns()
        historyLoadJob?.cancel()
        historyLoadJob = null
        history.clear()
        syncHistory()
        clearPendingReplace()
        if (externalReadOnly != null) projects.closeReadOnly(externalReadOnly)
        refreshProjects()
        // Back to Settings' models for the list's banner (1.210).
        refreshModelState()
    }

    /**
     * Leave for good: cancel the jobs but keep the run log, write the project
     * synchronously, then let the caller finish the activity and end the
     * process. Closing is a pause — the next launch lists the run as Paused —
     * so nothing new starts, and the notification does not outlive the process.
     */
    fun shutdown(onDone: () -> Unit) {
        if (replacingImages) {
            _state.value = _state.value.copy(
                error = Notice("Wait for the image replacement to finish before closing Lemon MTL."),
            )
            return
        }
        clearPendingReplace()
        // A background run left behind by an earlier swipe has its own log and
        // writer; this view model has no sessions, so writing its empty snapshot
        // below would erase the pause record. Leave that log alone and let the
        // process kill end the run.
        val background = BackgroundRuns.keepAlive
        closing = true
        cancelled = true
        BackgroundRuns.abandon()
        // A deliberate close is a pause, not a stop: cancel the jobs but leave
        // the session log alone, so the next launch offers to resume from the
        // first unfinished page. Only Stop removes a run from the log.
        synchronized(sessions) { for (session in sessions) session.job?.cancel() }
        pageJob?.cancel()
        pageJob = null
        exportJob?.cancel()
        exportJob = null
        downloadJob?.cancel()
        downloadJob = null
        modelActivityId = null
        pageActivityId = null
        exportActivityId = null
        ProcessingService.stop(getApplication())
        val pendingSave = saveJob
        // A read-only project is the background run's; never write this
        // process's pre-run snapshot over it on the way out.
        val project = _state.value.project?.takeIf { !isReadOnly(it.id) }
        // The scope dies with the process, so the history is written here, in
        // the same blocking block as the project and the pause record.
        val pendingHistory = if (
            project != null && _settings.value.persistHistory && historyDirty
        ) {
            historySnapshot()
        } else {
            null
        }
        // With persistence off, a full close is when the stacks go: the in-
        // memory copies are about to die, and a folder an earlier session (or
        // an import) left behind is cleared here too.
        val historyToDrop = if (_settings.value.persistHistory) {
            emptySet()
        } else {
            sessionHistory.keys.toSet() + listOfNotNull(project?.id)
        }
        // With persistence on, a project closed earlier in this session may
        // still have an unfinished (or failed) folder write. Its snapshot is
        // in the map, so write it here in the same synchronous block that
        // saves the open project; that closes the write/close race.
        val keptForWrite = if (_settings.value.persistHistory) {
            sessionHistory.values.toList()
        } else {
            emptyList()
        }
        // The map is main-thread state; take the ids now so the IO block does
        // not race onCleared, which runs when the activity finishes.
        val pendingHistoryJob = historyWriteJob
        val pendingHistoryClear = historyClearJob
        sessionHistory.clear()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                // A project closed a moment ago may still have its save job in
                // flight; let it finish rather than cancel the only write.
                pendingSave?.join()
                // A write or clear started before this close may still be in
                // flight; let it finish first so nothing lands after ours (1.388).
                pendingHistoryJob?.join()
                pendingHistoryClear?.join()
                if (project != null) runCatching { projects.save(project) }
                if (project != null && pendingHistory != null) {
                    runCatching { historyStore.write(project, pendingHistory) }
                }
                for (kept in keptForWrite) {
                    runCatching { historyStore.write(kept.project, kept.snapshot) }
                        .onFailure { error ->
                            PipelineLog.line(
                                "history: could not write ${kept.project.name} on close: ${error.message}",
                            )
                        }
                }
                for (id in historyToDrop) runCatching { historyStore.clear(id) }
                writeInstructionsNow()
                // The writer coroutine dies with the scope: write the pause
                // record here, so the next launch resumes from the last page
                // that really finished. Stop the channel writer first; a
                // snapshot it had not written yet is older than this one.
                // A detached run keeps its own writer and log (see `background`).
                if (!background) {
                    runLogWriter?.cancel()
                    runLogWriter?.join()
                    RunLog.write(projects.storageRoot(), runsSnapshot())
                }
            }
            onDone()
        }
    }

    fun deleteProject(project: Project) {
        if (blockReadOnly(project.id)) return
        // Refuse while another job runs, before this project's own run is
        // stopped: a stop for an action that then does nothing is a cancelled
        // run for no reason (1.526).
        val ownRun = sessionFor(project.id)
        val locks = lockKeys(listOf(project.id))
        if (blockLocked("moving a project", locks, exceptIds = setOfNotNull(ownRun?.id))) return
        // Stop its run before the folder moves: a page in flight would
        // otherwise save into the folder being moved.
        ownRun?.let { stopRun(it.id) }
        viewModelScope.launch {
            val note = startNote("Moving ${quoted(project.name)} to the **Recycle bin**", locks)
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    projects.delete(project) { f -> noteProgress(note, f) }
                }
            }
            val moved = result.getOrNull()
            if (result.isFailure || moved == null) {
                finishNote(note, "Could not move ${quoted(project.name)} to the **Recycle bin**", failed = true)
                _state.value = _state.value.copy(
                    error = Notice(result.exceptionOrNull()?.message
                        ?: "Could not move the project to the **Recycle bin**. Check free space and try again."),
                )
                return@launch
            }
            if (_state.value.project?.id == project.id) closeProject()
            refreshProjects()
            refreshTrash()
            finishNote(
                note,
                "${quoted(project.name)} moved to the **Recycle bin**",
                // One tap brings it back while the row is up (1.530).
                undo = undoForTrashedFolders(setOf(moved.absolutePath)),
            )
        }
    }

    /** Reads the Trash folder, for the project list's Trash window. */
    fun refreshTrash() {
        viewModelScope.launch {
            val entries = withContext(Dispatchers.IO) { projects.trash() }
            _state.update { it.copy(trash = entries) }
        }
    }

    /** Reads the projects inside a trashed group (1.489), off the main thread. */
    suspend fun trashGroupChildren(group: ProjectRepository.Trashed): List<ProjectRepository.Trashed> =
        withContext(Dispatchers.IO) { projects.trashChildren(group) }

    /**
     * Restores [entries] from the project Recycle bin, one refresh for the lot.
     * The callback receives the restored folder paths so a ticked selection
     * can drop only what actually moved (1.389).
     */
    fun restoreTrash(
        entries: List<ProjectRepository.Trashed>,
        onRestored: (Set<String>) -> Unit = {},
    ) {
        if (entries.isEmpty()) return
        val locks = folderLockKeys(entries.map { it.folder })
        if (blockLocked("restoring them", locks)) return
        viewModelScope.launch {
            val note = startNote(
                if (entries.size == 1) "Restoring ${quoted(entries.single().name)}"
                else "Restoring ${pluralize(entries.size, "project", "projects")}",
                locks,
            )
            var restored = 0
            var singleName: String? = null
            val failed = ArrayList<String>()
            val restoredPaths = HashSet<String>()
            withContext(Dispatchers.IO) {
                for ((index, entry) in entries.withIndex()) {
                    if (projects.restore(entry) { f ->
                            noteProgress(note, (index + f) / entries.size)
                        }
                    ) {
                        restored++
                        restoredPaths += entry.folder.absolutePath
                        if (entries.size == 1) singleName = entry.name
                    } else {
                        failed += entry.name
                        PipelineLog.line("restore: ${entry.name} failed")
                    }
                    noteProgress(note, (index + 1f) / entries.size)
                }
            }
            refreshProjects()
            refreshTrash()
            if (restored == 1 && failed.isEmpty() && singleName != null) {
                finishNote(note, "Restored ${quoted(singleName)}")
            } else if (restored > 0) {
                finishNote(note, "Restored ${pluralize(restored, "project", "projects")}")
            } else {
                finishNote(
                    note,
                    if (entries.size == 1) "Could not restore ${quoted(entries.single().name)}"
                    else "Could not restore ${pluralize(entries.size, "project", "projects")}",
                    failed = true,
                )
            }
            if (failed.isNotEmpty()) {
                _state.value = _state.value.copy(
                    error = Notice(if (failed.size == 1) {
                        "Could not restore **${literalText(failed[0])}** from the **Recycle bin**."
                    } else {
                        "Could not restore ${failed.size} projects from the **Recycle bin**: " +
                            failed.joinToString(", ") { "**${literalText(it)}**" }
                    }),
                )
            }
            onRestored(restoredPaths)
        }
    }

    /** Permanently deletes [entries] from the project Recycle bin, one refresh for the lot. */
    fun forgetTrash(
        entries: List<ProjectRepository.Trashed>,
        onForgotten: (Set<String>) -> Unit = {},
    ) {
        if (entries.isEmpty()) return
        val locks = folderLockKeys(entries.map { it.folder })
        if (blockLocked("deleting them", locks)) return
        viewModelScope.launch {
            val note = startNote(
                if (entries.size == 1) "Deleting ${quoted(entries.single().name)} permanently"
                else "Deleting ${pluralize(entries.size, "project", "projects")} permanently",
                locks,
            )
            val forgotten = HashSet<String>()
            val failed = ArrayList<String>()
            withContext(Dispatchers.IO) {
                for ((index, entry) in entries.withIndex()) {
                    if (projects.forget(entry) { f ->
                            noteProgress(note, (index + f) / entries.size)
                        }
                    ) {
                        forgotten += entry.folder.absolutePath
                    } else {
                        failed += entry.name
                        PipelineLog.line("forget: ${entry.name} failed")
                    }
                    noteProgress(note, (index + 1f) / entries.size)
                }
            }
            refreshTrash()
            if (failed.isNotEmpty()) {
                finishNote(
                    note,
                    if (failed.size == 1) {
                        "Could not delete ${quoted(failed[0])} permanently"
                    } else {
                        "Could not delete ${pluralize(failed.size, "project", "projects")} permanently"
                    },
                    failed = true,
                )
            } else if (forgotten.size == 1) {
                val name = entries.firstOrNull { it.folder.absolutePath in forgotten }?.name
                if (name != null) finishNote(note, "${quoted(name)} deleted")
                else finishNote(note, "Deleted 1 project permanently")
            } else if (forgotten.isNotEmpty()) {
                finishNote(note, "Deleted ${pluralize(forgotten.size, "project", "projects")} permanently")
            } else {
                finishNote(note, "Nothing was deleted", failed = true)
            }
            onForgotten(forgotten)
        }
    }

    fun emptyTrash() {
        val locks = folderLockKeys(listOf(projects.trashRootPath()) + _state.value.trash.map { it.folder })
        if (blockLocked("emptying the **Recycle bin**", locks)) return
        viewModelScope.launch {
            val note = startNote("Emptying the **Recycle bin**", locks)
            val failed = withContext(Dispatchers.IO) {
                projects.emptyTrash { f -> noteProgress(note, f) }
            }
            refreshTrash()
            finishNote(
                note,
                if (failed == 0) {
                    "**Recycle bin** emptied"
                } else {
                    "**Recycle bin** emptied except ${pluralize(failed, "folder")}"
                },
                failed = failed > 0,
            )
        }
    }

    /** Moves a finished project out of the list into Archived. */
    fun archiveProject(project: Project) {
        if (blockReadOnly(project.id)) return
        // Refuse while another job runs, before this project's own run is
        // stopped (1.526).
        val ownRun = sessionFor(project.id)
        val locks = lockKeys(listOf(project.id))
        if (blockLocked("moving a project", locks, exceptIds = setOfNotNull(ownRun?.id))) return
        // Stop its run first: a page in flight would otherwise write into the
        // folder while it moves.
        ownRun?.let { stopRun(it.id) }
        viewModelScope.launch {
            val note = startNote("Archiving ${quoted(project.name)}", locks)
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    projects.archive(project) { f -> noteProgress(note, f) }
                }
            }
            val moved = result.getOrNull()
            if (result.isFailure || moved == null) {
                finishNote(note, "Could not archive ${quoted(project.name)}", failed = true)
                _state.value = _state.value.copy(
                    error = Notice(result.exceptionOrNull()?.message
                        ?: "Could not archive the project. Check free space and try again."),
                )
                return@launch
            }
            if (_state.value.project?.id == project.id) closeProject()
            refreshProjects()
            refreshArchived()
            finishNote(
                note,
                "Archived ${quoted(project.name)}",
                undo = undoForArchivedFolders(setOf(moved.absolutePath)),
            )
        }
    }

    /** Reads the Archived folder, for the project list's Archived window. */
    fun refreshArchived() {
        viewModelScope.launch {
            val entries = withContext(Dispatchers.IO) { projects.archived() }
            _state.update { it.copy(archived = entries) }
        }
    }

    /** Reads the projects inside an archived group (1.489), off the main thread. */
    suspend fun archivedGroupChildren(group: ProjectRepository.Archived): List<ProjectRepository.Archived> =
        withContext(Dispatchers.IO) { projects.archivedChildren(group) }

    /**
     * Restores [entries] from Archived, one refresh for the lot (1.368). One
     * entry keeps the single-project wording; a batch reports its count.
     */
    fun restoreArchived(
        entries: List<ProjectRepository.Archived>,
        onRestored: (Set<String>) -> Unit = {},
    ) {
        if (entries.isEmpty()) return
        val locks = folderLockKeys(entries.map { it.folder })
        if (blockLocked("restoring them", locks)) return
        val groupCount = entries.count { it.isGroup }
        val projectCount = entries.size - groupCount
        val unit = selectionNoun(groupCount, projectCount)
        viewModelScope.launch {
            val note = startNote(
                if (entries.size == 1) "Restoring ${quoted(entries.single().name)}"
                else "Restoring ${pluralize(entries.size, unit.first, unit.second)}",
                locks,
            )
            var restored = 0
            var restoredGroups = 0
            var restoredProjects = 0
            var singleName: String? = null
            val failed = ArrayList<String>()
            var failedGroups = 0
            var failedProjects = 0
            val restoredPaths = HashSet<String>()
            withContext(Dispatchers.IO) {
                for ((index, entry) in entries.withIndex()) {
                    if (projects.restoreArchived(entry) { f ->
                            noteProgress(note, (index + f) / entries.size)
                        }
                    ) {
                        restored++
                        if (entry.isGroup) restoredGroups++ else restoredProjects++
                        restoredPaths += entry.folder.absolutePath
                        if (entries.size == 1) singleName = entry.name
                    } else {
                        failed += entry.name
                        if (entry.isGroup) failedGroups++ else failedProjects++
                        PipelineLog.line("restore: ${entry.name} failed")
                    }
                    noteProgress(note, (index + 1f) / entries.size)
                }
            }
            refreshProjects()
            refreshArchived()
            if (restored == 1 && failed.isEmpty() && singleName != null) {
                finishNote(note, "Restored ${quoted(singleName)}")
            } else if (restored > 0) {
                val restoredUnit = selectionNoun(restoredGroups, restoredProjects)
                finishNote(
                    note,
                    "Restored ${pluralize(restored, restoredUnit.first, restoredUnit.second)}",
                )
            } else {
                finishNote(
                    note,
                    if (entries.size == 1) "Could not restore ${quoted(entries.single().name)}"
                    else "Could not restore ${pluralize(entries.size, unit.first, unit.second)}",
                    failed = true,
                )
            }
            if (failed.isNotEmpty()) {
                val failedUnit = selectionNoun(failedGroups, failedProjects)
                _state.value = _state.value.copy(
                    error = Notice(if (failed.size == 1) {
                        "Could not restore **${literalText(failed[0])}** from **Archived**."
                    } else {
                        "Could not restore ${failed.size} ${failedUnit.second} from **Archived**: " +
                            failed.joinToString(", ") { "**${literalText(it)}**" }
                    }),
                )
            }
            onRestored(restoredPaths)
        }
    }

    /**
     * Deletes every project in [ids]. One refresh for the lot, and the open
     * project is closed if it is one of them.
     *
     * Each folder is removed through the same path as a single delete — a
     * project's run is stopped first, or a page in flight would recreate the
     * folder while it is being removed.
     */
    fun deleteProjects(ids: Set<String>) {
        if (ids.isEmpty()) return
        if (blockReadOnly(*ids.toTypedArray())) return
        val chosen = _state.value.projects.filter { it.id in ids }
        if (chosen.isEmpty()) return
        val locks = lockKeys(chosen.map { it.id })
        val ownRunIds = chosen.mapNotNull { sessionFor(it.id)?.id }.toSet()
        if (blockLocked("moving them", locks, exceptIds = ownRunIds)) return
        viewModelScope.launch {
            val note = startNote("Moving ${pluralize(chosen.size, "project", "projects")} to the **Recycle bin**", locks)
            // stopRun touches the session list and the UI state; the single
            // delete calls it from the main thread, and the batch must too.
            for (project in chosen) sessionFor(project.id)?.let { stopRun(it.id) }
            var failed = 0
            val movedPaths = java.util.Collections.synchronizedSet(HashSet<String>())
            withContext(Dispatchers.IO) {
                for ((index, project) in chosen.withIndex()) {
                    val result = runCatching {
                        projects.delete(project) { f ->
                            noteProgress(note, (index + f) / chosen.size)
                        }
                    }
                    val moved = result.getOrNull()
                    if (result.isFailure || moved == null) {
                        failed++
                        PipelineLog.line("delete: ${project.name} failed (${result.exceptionOrNull()?.message})")
                    } else {
                        movedPaths += moved.absolutePath
                    }
                    noteProgress(note, (index + 1f) / chosen.size)
                }
            }
            if (_state.value.project?.id in ids) closeProject()
            refreshProjects()
            refreshTrash()
            // One tap brings the batch back while the row is up (1.530). The
            // inverse is the Recycle bin's own restore, looked up by the moved
            // folder paths, so no scene is replayed and a failed move is not
            // offered as undoable.
            val undo: (() -> Unit)? = undoForTrashedFolders(movedPaths)
            finishNote(
                note,
                if (failed == 0) {
                    "Moved ${pluralize(chosen.size, "project", "projects")} to the **Recycle bin**"
                } else {
                    "Moved ${chosen.size - failed} of ${chosen.size} projects to the **Recycle bin**; " +
                        "$failed could not be moved"
                },
                failed = failed > 0,
                undo = undo,
            )
        }
    }

    /**
     * The one-tap inverse of a delete (1.530, exact folder paths 1.551).
     *
     * The paths are the moved folders returned by `ProjectRepository.delete`.
     * They are resolved when the row is tapped by reading the bin directly, so
     * an older same-named entry is not restored and a tap before the list
     * refresh finishes still finds the new entry. A delete that moved nothing
     * passes an empty set and gets no undo.
     */
    private fun undoForTrashedFolders(paths: Set<String>): (() -> Unit)? {
        if (paths.isEmpty()) return null
        return {
            viewModelScope.launch {
                val entries = withContext(Dispatchers.IO) { projects.trash() }
                    .filter { it.folder.absolutePath in paths }
                if (entries.isNotEmpty()) restoreTrash(entries)
            }
        }
    }

    /** The one-tap inverse of an archive, on the same rule as [undoForTrashedFolders]. */
    private fun undoForArchivedFolders(paths: Set<String>): (() -> Unit)? {
        if (paths.isEmpty()) return null
        return {
            viewModelScope.launch {
                val entries = withContext(Dispatchers.IO) { projects.archived() }
                    .filter { it.folder.absolutePath in paths }
                if (entries.isNotEmpty()) restoreArchived(entries)
            }
        }
    }

    fun renameProject(name: String) = mutateProject { it.copy(name = name) }

    /**
     * Renames a project from the list, without opening it. The folder is
     * renamed with it — a project's folder name is its name — and a clash gets
     * " (2)" like any other new folder.
     */
    fun renameProject(projectId: String, name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        if (blockReadOnly(projectId)) return
        val locks = lockKeys(listOf(projectId))
        if (blockLocked("renaming a project", locks)) return
        val currentName = _state.value.projects.firstOrNull { it.id == projectId }?.name ?: clean
        viewModelScope.launch {
            val note = startNote("Renaming ${quoted(currentName)}", locks)
            noteProgress(note, 0.3f)
            val renamed = runCatching {
                withContext(Dispatchers.IO) {
                    val project = projects.read(projectId) ?: return@withContext null
                    val updated = project.copy(name = clean)
                    projects.save(updated)
                    // A folder clash dedupes the name in save(); report what
                    // was actually stored, not what was typed.
                    projects.read(projectId) ?: updated
                }
            }.getOrNull()
            if (renamed == null) {
                finishNote(note, "Could not rename ${quoted(currentName)}", failed = true)
                _state.value = _state.value.copy(error = Notice("Could not rename the project to **${literalText(clean)}**. Check that phone storage is writable and try again."))
                return@launch
            }
            if (_state.value.project?.id == projectId) {
                _state.value = _state.value.copy(project = renamed)
            }
            refreshProjects()
            finishNote(note, "Renamed ${quoted(currentName)} to ${quoted(renamed.name)}")
        }
    }

    /**
     * The project list's "translated" mark. It is manual and only changes the
     * row's indicator; the pages themselves are untouched, so a project can be
     * marked done before or after its last edit.
     */
    fun setProjectTranslated(projectId: String, name: String, translated: Boolean) {
        if (blockReadOnly(projectId)) return
        val locks = lockKeys(listOf(projectId))
        viewModelScope.launch {
            val note = startNote(
                if (translated) "Marking ${quoted(name)} as translated"
                else "Marking ${quoted(name)} as not translated",
                locks,
            )
            val ok = runCatching {
                withContext(Dispatchers.IO) {
                    projects.setTranslated(projectId, translated) { f -> noteProgress(note, f) }
                }
            }.getOrDefault(false)
            if (!ok) {
                finishNote(
                    note,
                    if (translated) "Could not mark ${quoted(name)} as translated"
                    else "Could not mark ${quoted(name)} as not translated",
                    failed = true,
                )
                _state.value = _state.value.copy(error = Notice("Could not change the translated mark. Check that phone storage is writable and try again."))
                return@launch
            }
            refreshProjects()
            finishNote(
                note,
                if (translated) {
                    "Marked ${quoted(name)} as translated"
                } else {
                    "Marked ${quoted(name)} as not translated"
                },
            )
        }
    }

    /**
     * Archives every project in [ids] in one pass: the same folder move as
     * [archiveProject], with one refresh and one message at the end.
     */
    fun archiveProjects(ids: Set<String>) {
        if (ids.isEmpty()) return
        if (blockReadOnly(*ids.toTypedArray())) return
        val chosen = _state.value.projects.filter { it.id in ids }
        if (chosen.isEmpty()) return
        val locks = lockKeys(chosen.map { it.id })
        val ownRunIds = chosen.mapNotNull { sessionFor(it.id)?.id }.toSet()
        if (blockLocked("moving them", locks, exceptIds = ownRunIds)) return
        viewModelScope.launch {
            val note = startNote("Archiving ${pluralize(chosen.size, "project", "projects")}", locks)
            // A run in flight would write into the folder while it moves.
            for (project in chosen) sessionFor(project.id)?.let { stopRun(it.id) }
            var failed = 0
            val movedPaths = java.util.Collections.synchronizedSet(HashSet<String>())
            withContext(Dispatchers.IO) {
                for ((index, project) in chosen.withIndex()) {
                    val result = runCatching {
                        projects.archive(project) { f ->
                            noteProgress(note, (index + f) / chosen.size)
                        }
                    }
                    val moved = result.getOrNull()
                    if (result.isFailure || moved == null) {
                        failed++
                        PipelineLog.line("archive: ${project.name} failed (${result.exceptionOrNull()?.message})")
                    } else {
                        movedPaths += moved.absolutePath
                    }
                    noteProgress(note, (index + 1f) / chosen.size)
                }
            }
            if (_state.value.project?.id in ids) closeProject()
            refreshProjects()
            refreshArchived()
            finishNote(
                note,
                if (failed == 0) {
                    "Archived ${pluralize(chosen.size, "project", "projects")}"
                } else {
                    "Archived ${chosen.size - failed} of ${chosen.size} projects; $failed could not be moved"
                },
                failed = failed > 0,
                undo = undoForArchivedFolders(movedPaths),
            )
        }
    }

    /**
     * Adopts the folders ticked in the Adopt window (1.512): an image folder
     * becomes a project in place, a folder of image subfolders becomes a group
     * with one project per subfolder. Nothing is copied. Damaged entries in the
     * same selection are recovered in the same activity row (1.551).
     */
    fun adoptFolders(entries: List<ProjectRepository.Adoptable>) =
        adoptOrRecover(entries, toRoot = false)

    /**
     * Adopts the folders entered inside a container as root projects (1.525):
     * each moves out to `Projects/`, and no group is made for the container.
     * Damaged entries are recovered in the same activity row and also move out
     * to the root (1.551, 1.552).
     */
    fun adoptFoldersToRoot(entries: List<ProjectRepository.Adoptable>) =
        adoptOrRecover(entries, toRoot = true)

    private fun adoptOrRecover(entries: List<ProjectRepository.Adoptable>, toRoot: Boolean) {
        if (entries.isEmpty()) return
        val locks = folderLockKeys(entries.map { it.folder })
        if (blockLocked("adopting them", locks)) return
        viewModelScope.launch {
            val adoptable = entries.filter { !it.damaged }
            val damaged = entries.filter { it.damaged }
            val title = when {
                adoptable.isEmpty() -> "Recovering ${pluralize(damaged.size, "folder")}"
                damaged.isEmpty() -> "Adopting ${pluralize(adoptable.size, "folder")}"
                else -> "Adopting and recovering ${pluralize(entries.size, "folder")}"
            }
            val note = startNote(title, locks)
            val total = entries.size.coerceAtLeast(1)
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    var projectsAdded = 0
                    var groupsAdded = 0
                    var stranded = 0
                    var scenes = 0
                    var pagesOnly = 0
                    var failed = 0
                    var step = 0
                    for (entry in adoptable) {
                        if (toRoot) {
                            val project = projects.adoptToRoot(
                                entry,
                                settings.targetLanguage,
                                settings.instructionProfile,
                            ) { f ->
                                noteProgress(note, (step + f) / total)
                            }
                            if (project == null) failed++ else projectsAdded++
                        } else {
                            val done = projects.adopt(
                                entry,
                                settings.targetLanguage,
                                settings.instructionProfile,
                            ) { f ->
                                noteProgress(note, (step + f) / total)
                            }
                            projectsAdded += done.projects
                            groupsAdded += done.groups
                            stranded += done.stranded
                            if (done.projects == 0 && done.groups == 0) failed++
                        }
                        step++
                        noteProgress(note, step.toFloat() / total)
                    }
                    for (entry in damaged) {
                        val done = projects.recover(
                            entry,
                            settings.targetLanguage,
                            settings.instructionProfile,
                            toRoot = toRoot,
                        ) { f ->
                            noteProgress(note, (step + f) / total)
                        }
                        when {
                            done.project == null -> failed++
                            done.fromHistory -> scenes++
                            else -> pagesOnly++
                        }
                        step++
                        noteProgress(note, step.toFloat() / total)
                    }
                    AdoptCounts(projectsAdded, groupsAdded, stranded, scenes, pagesOnly, failed)
                }
            }
            refreshProjects()
            val counts = result.getOrNull()
            if (counts == null) {
                finishNote(note, "Could not adopt the folders", failed = true)
                _state.value = _state.value.copy(
                    error = Notice("Could not adopt the folders. Check phone storage and try again."),
                )
                return@launch
            }
            val projectsAdded = counts.projects
            val groupsAdded = counts.groups
            val stranded = counts.stranded
            val scenes = counts.scenes
            val pagesOnly = counts.pagesOnly
            val failed = counts.failed
            if (damaged.isEmpty() && failed == 0) {
                finishNote(
                    note,
                    "Adopted " +
                        pluralize(projectsAdded, "project") +
                        (if (groupsAdded > 0) " and ${pluralize(groupsAdded, "group")}" else "") +
                        (if (stranded > 0) ", ${pluralize(stranded, "image")} left behind" else ""),
                    failed = stranded > 0,
                )
            } else if (adoptable.isEmpty()) {
                val parts = buildList {
                    if (scenes > 0) add("recovered ${pluralize(scenes, "project")} from undo history")
                    if (pagesOnly > 0) add("rebuilt ${pluralize(pagesOnly, "project")} from pages only")
                    if (failed > 0) add("${pluralize(failed, "folder")} could not be recovered")
                }.joinToString(", ")
                finishNote(
                    note,
                    parts.ifEmpty { "Nothing was recovered" }.replaceFirstChar { it.uppercase() },
                    failed = failed > 0,
                )
            } else {
                val parts = buildList {
                    if (projectsAdded > 0) add("adopted ${pluralize(projectsAdded, "project")}")
                    if (groupsAdded > 0) add("created ${pluralize(groupsAdded, "group")}")
                    if (scenes > 0) add("recovered ${pluralize(scenes, "project")} from undo history")
                    if (pagesOnly > 0) add("rebuilt ${pluralize(pagesOnly, "project")} from pages only")
                    if (stranded > 0) add("${pluralize(stranded, "image")} left behind")
                    if (failed > 0) add("${pluralize(failed, "folder")} could not be adopted or recovered")
                }.joinToString(", ")
                finishNote(
                    note,
                    parts.ifEmpty { "Nothing was adopted" }.replaceFirstChar { it.uppercase() },
                    failed = failed > 0 || stranded > 0,
                )
            }
        }
    }

    /** What a container in the Adopt window holds, read off the main thread. */
    suspend fun adoptableChildren(folder: File): List<ProjectRepository.Adoptable> =
        withContext(Dispatchers.IO) { projects.adoptableChildren(folder) }

    /**
     * Recovers projects whose `project.json` was deleted (1.525): from their
     * saved current-scene snapshot or undo history when either survived,
     * otherwise from their page images.
     */
    fun recoverFolders(entries: List<ProjectRepository.Adoptable>) {
        if (entries.isEmpty()) return
        val locks = folderLockKeys(entries.map { it.folder })
        if (blockLocked("recovering them", locks)) return
        viewModelScope.launch {
            val note = startNote("Recovering ${pluralize(entries.size, "folder")}", locks)
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    var scenes = 0
                    var pagesOnly = 0
                    var failed = 0
                    for ((index, entry) in entries.withIndex()) {
                        val done = projects.recover(
                            entry,
                            settings.targetLanguage,
                            settings.instructionProfile,
                        ) { f ->
                            noteProgress(note, (index + f) / entries.size)
                        }
                        when {
                            done.project == null -> failed++
                            done.fromHistory -> scenes++
                            else -> pagesOnly++
                        }
                        noteProgress(note, (index + 1f) / entries.size)
                    }
                    Triple(scenes, pagesOnly, failed)
                }
            }.getOrNull() ?: Triple(0, 0, entries.size)
            refreshProjects()
            val (scenes, pagesOnly, failed) = result
            val parts = buildList {
                if (scenes > 0) add("recovered ${pluralize(scenes, "project")} from undo history")
                if (pagesOnly > 0) add("rebuilt ${pluralize(pagesOnly, "project")} from pages only")
                if (failed > 0) add("${pluralize(failed, "folder")} could not be recovered")
            }.joinToString(", ")
            finishNote(note, parts.replaceFirstChar { it.uppercase() }, failed = failed > 0)
        }
    }

    fun duplicateProject(project: Project) {
        if (blockReadOnly(project.id)) return
        val locks = lockKeys(listOf(project.id))
        if (blockLocked("duplicating it", locks)) return
        viewModelScope.launch {
            // A 30-page chapter copies for a few seconds; the strip is where
            // that belongs, so it does not appear as a silent gap (1.526). One
            // row shows progress and becomes the result (1.534).
            val note = startNote("Duplicating ${quoted(project.name)}", locks)
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    projects.duplicate(project) { fraction ->
                        noteProgress(note, fraction)
                    }
                }
            }
            val copy = result.getOrNull()
            if (copy == null) {
                finishNote(note, "Could not duplicate ${quoted(project.name)}", failed = true)
                _state.value = _state.value.copy(
                    error = Notice("Could not duplicate **${literalText(project.name)}**. Check free space and try again."),
                )
                return@launch
            }
            refreshProjects()
            finishNote(note, "Duplicated ${quoted(project.name)} as ${quoted(copy.name)}")
        }
    }

    private var findReplaceFontGate: CompletableDeferred<Boolean>? = null
    /** True while one Find & replace (including font prep/prompt) is running (1.468). */
    private var findReplaceRunning = false
    private var csvImportGate: CompletableDeferred<CsvImportMode?>? = null

    /** Continue with fallback / Cancel in the failed-font prompt (1.465). */
    fun resolveFindReplaceFontPrompt(useFallback: Boolean) {
        val gate = findReplaceFontGate ?: return
        findReplaceFontGate = null
        _state.update { it.copy(findReplaceFontPrompt = null) }
        gate.complete(useFallback)
    }

    private suspend fun askFindReplaceFontPrompt(labels: List<String>): Boolean {
        val gate = CompletableDeferred<Boolean>()
        findReplaceFontGate = gate
        _state.update { it.copy(findReplaceFontPrompt = labels) }
        return try {
            gate.await()
        } finally {
            if (findReplaceFontGate === gate) findReplaceFontGate = null
            _state.update { state ->
                if (state.findReplaceFontPrompt == labels) {
                    state.copy(findReplaceFontPrompt = null)
                } else {
                    state
                }
            }
        }
    }

    /** Rejects the CSV import or chooses which rows may replace translations (1.475). */
    fun resolveCsvImportPrompt(mode: CsvImportMode?) {
        val gate = csvImportGate ?: return
        csvImportGate = null
        _state.update { it.copy(csvImportPrompt = null) }
        gate.complete(mode)
    }

    private suspend fun askCsvImportMode(projectNames: List<String>): CsvImportMode? {
        val prompt = CsvImportPrompt(projectNames)
        val gate = CompletableDeferred<CsvImportMode?>()
        csvImportGate = gate
        _state.update { it.copy(csvImportPrompt = prompt) }
        return try {
            gate.await()
        } finally {
            if (csvImportGate === gate) csvImportGate = null
            _state.update { state ->
                if (state.csvImportPrompt == prompt) {
                    state.copy(csvImportPrompt = null)
                } else {
                    state
                }
            }
        }
    }

    /**
     * Names of existing projects a batch's CSV files target that already have
     * at least one translation. Empty means no prompt is needed: an empty
     * project fills every row whichever option is chosen (1.475).
     */
    private fun csvTargetsWithTranslations(uris: List<Uri>, groupName: String?): List<String> {
        val known = if (groupName == null) projects.rootProjects() else projects.projectsInGroup(groupName)
        val names = LinkedHashSet<String>()
        for (uri in uris) {
            if (!imports.isCsv(uri)) continue
            val name = TranslationCsv.projectNameOf(imports.displayName(uri))
            val target = known.firstOrNull {
                csvNameMatchesProject(name, it.name, groupName)
            } ?: continue
            if (target.hasAnyTranslation()) names += target.name
        }
        return names.sorted()
    }

    /**
     * Existing projects a batch's CSV files will write into (1.536): the
     * folders an import job locks while it applies sheets, from the project
     * list snapshot captured when the import started.
     */
    private fun csvTargetIds(
        uris: List<Uri>,
        groupName: String?,
        matchAcrossGroups: Boolean,
        knownProjects: List<Project>,
        knownGroups: List<ProjectGroup>,
    ): Set<String> {
        val ids = HashSet<String>()
        val groupOf = HashMap<String, String>()
        for (group in knownGroups) for (id in group.projectIds) groupOf[id] = group.name
        for (uri in uris) {
            if (!imports.isCsv(uri)) continue
            val name = TranslationCsv.projectNameOf(imports.displayName(uri))
            for (project in knownProjects) {
                val group = groupOf[project.id]
                val matches = when {
                    group == groupName -> csvNameMatchesProject(name, project.name, groupName)
                    matchAcrossGroups -> {
                        val prefixed = if (group != null) "$group -- ${project.name}" else project.name
                        csvNameMatchesProject(name, prefixed, null) ||
                            csvNameMatchesProject(name, project.name, group)
                    }
                    else -> false
                }
                if (matches) ids += project.id
            }
        }
        return ids
    }

    /**
     * True when [id] is a font the project names but the phone cannot draw yet:
     * a library face without a verified local file, or an imported local face
     * whose file is gone. System and unknown family names need nothing.
     */
    private fun isFontMissingForReplace(app: Application, id: String): Boolean {
        if (id == Fonts.SYSTEM) return false
        if (FontCatalog.isLocal(id)) {
            val stored = FontCatalog.fileFor(id) ?: return true
            val file = File(stored).let { if (it.isAbsolute) it else File(app.filesDir, "fonts/$stored") }
            return !file.isFile
        }
        if (FontLibrary.isLibrary(id)) return !FontLibrary.isVerified(id)
        return false
    }

    /**
     * Downloads one library face for Find & replace, with its own activity
     * entry only when bytes are really fetched, and returns whether the file is
     * ready. Failure leaves the face missing so the caller can ask.
     */
    private suspend fun downloadFontForReplace(id: String): Boolean {
        val font = FontLibrary.get(id) ?: return false
        val app = getApplication<Application>()
        val size = FontLibrary.sizeLabel(font.bytes)
        var entry: ActivityEntry? = null
        return try {
            val file = withContext(Dispatchers.IO) {
                FontLibrary.ensure(
                    app,
                    id,
                    onProgress = { fraction ->
                        entry?.let { active ->
                            updateActivity(active.id) { it.copy(progress = fraction) }
                        }
                    },
                    onDownloadStart = {
                        if (entry == null) {
                            val started = ActivityEntry(
                                newId("a"),
                                "Downloading **${literalText(font.name)}**",
                                size,
                                stoppable = false,
                            )
                            entry = started
                            addActivity(started)
                        }
                    },
                )
            }
            val active = entry
            if (file != null) {
                FontProvider.forget(id)
                if (active != null) {
                    updateActivity(active.id) { it.copy(title = "Downloaded **${literalText(font.name)}**") }
                    finishActivity(active.id, ActivityState.DONE, size)
                }
                true
            } else {
                val failed = active ?: ActivityEntry(
                    newId("a"),
                    "Could not download **${literalText(font.name)}**",
                    size,
                    stoppable = false,
                ).also {
                    entry = it
                    addActivity(it)
                }
                updateActivity(failed.id) { it.copy(title = "Could not download **${literalText(font.name)}**") }
                finishActivity(failed.id, ActivityState.FAILED, size)
                playChime()
                false
            }
        } catch (error: Throwable) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            val active = entry
            if (active != null) {
                updateActivity(active.id) { it.copy(title = "Could not download **${literalText(font.name)}**") }
                finishActivity(active.id, ActivityState.FAILED, size)
            } else {
                val failed = ActivityEntry(
                    newId("a"),
                    "Could not download **${literalText(font.name)}**",
                    size,
                    stoppable = false,
                )
                entry = failed
                addActivity(failed)
                finishActivity(failed.id, ActivityState.FAILED, size)
            }
            playChime()
            false
        } finally {
            entry?.let { settleActivity(it.id) }
        }
    }

    /**
     * Literal find-and-replace over the selected text fields of every matched
     * layer in [ids]. Each project is re-read and saved under the repository
     * lock, so a closed project's current scene is what changes; [onResult]
     * gets the number of occurrences replaced and projects that could not be
     * written. Before anything is written, fonts needed by boxes whose
     * translation will change are prepared: missing library faces are
     * downloaded, local faces are checked on disk, and fallback stack faces
     * are resolved off the main thread. If a face cannot be used, the user
     * chooses `Continue with fallback font` or Cancel, and Cancel leaves every
     * project unchanged (1.465-1.467). [onResult] runs only after a
     * replacement pass: a refused request (read-only or already running) and a
     * cancelled font prompt return without calling it; a second request while
     * one is active is refused with the busy message (1.468).
     */
    fun findReplaceProjects(
        ids: Set<String>,
        find: String,
        replace: String,
        caseSensitive: Boolean,
        scope: ReplaceScope = ReplaceScope.BOTH,
        wordOnly: Boolean = false,
        onResult: (replaced: Int, failed: Int) -> Unit = { _, _ -> },
    ) {
        if (ids.isEmpty() || find.isEmpty()) {
            onResult(0, 0)
            return
        }
        if (blockReadOnly(*ids.toTypedArray())) return
        val locks = lockKeys(ids)
        if (blockLocked("replacing text in them", locks)) return
        if (findReplaceRunning) {
            _state.update { it.copy(message = Notice(FIND_REPLACE_BUSY_MESSAGE)) }
            return
        }
        val app = getApplication<Application>()
        val fonts = settings.fonts()
        val defaults = settings.textDefaults()
        findReplaceRunning = true
        viewModelScope.launch {
            try {
                var total = 0
            var failed = 0
            val estimate = withContext(Dispatchers.IO) {
                estimateFindReplaceMs(ids, find, replace, caseSensitive, scope, wordOnly)
            }
            val failedLabels = ArrayList<String>()
            val missingFonts = estimate.fonts
                .filter { isFontMissingForReplace(app, it) }
                .sortedBy { FontCatalog.label(it) }
            for (fontId in missingFonts) {
                val ready = if (FontLibrary.isLibrary(fontId)) {
                    downloadFontForReplace(fontId)
                } else {
                    false
                }
                if (!ready) {
                    val label = FontCatalog.label(fontId)
                    if (label !in failedLabels) failedLabels += label
                }
            }
            val resolution = withContext(Dispatchers.IO) {
                val unavailable = HashSet<String>()
                val failures = ArrayList<String>()
                for (query in estimate.trimQueries) {
                    if (isFontMissingForReplace(app, query.font)) {
                        unavailable += query.layerId
                        val label = FontCatalog.label(query.font)
                        if (label !in failures) failures += label
                        continue
                    }
                    val fallback = unresolvedFallbackFont(app, fonts, query.font, query.text)
                    if (fallback != null) {
                        unavailable += query.layerId
                        val label = FontCatalog.label(fallback)
                        if (label !in failures) failures += label
                    }
                }
                unavailable to failures
            }
            val unavailableLayerIds = resolution.first
            for (label in resolution.second) {
                if (label !in failedLabels) failedLabels += label
            }
            if (failedLabels.isNotEmpty() &&
                !askFindReplaceFontPrompt(failedLabels.distinct())
            ) {
                return@launch
            }
            val estimateMs = estimate.ms
            var activityId: String? = null
            if (estimateMs > FIND_REPLACE_ACTIVITY_MS) {
                val entry = ActivityEntry(
                    newId("a"),
                    "Replacing text in ${pluralize(ids.size, "project", "projects")}",
                    state = ActivityState.RUNNING,
                    stoppable = false,
                    locks = locks,
                )
                addActivity(entry)
                activityId = entry.id
            }
            var completed = false
            try {
                withContext(Dispatchers.IO) {
                    for ((index, id) in ids.withIndex()) {
                        activityId?.let { entryId ->
                            updateActivity(entryId) {
                                it.copy(progress = index.toFloat() / ids.size.coerceAtLeast(1))
                            }
                        }
                        var replacedHere = 0
                        var originalScene: Project? = null
                        val updated = runCatching {
                            projects.updateScene(id) { project ->
                                originalScene = project
                                val result = replaceProjectText(
                                    project, find, replace, caseSensitive, scope, wordOnly,
                                ) { page, changedIds ->
                                    val trimIds = changedIds.filterTo(HashSet()) { it !in unavailableLayerIds }
                                    if (trimIds.isEmpty()) {
                                        page
                                    } else {
                                        TextFit.tighten(app, page, trimIds, fonts, defaults)
                                    }
                                }
                                replacedHere = result.replaced
                                result.project
                            }
                        }.getOrNull()
                        if (updated == null) {
                            failed++
                        } else if (replacedHere > 0) {
                            // Find & replace is an ordinary edit on each project:
                            // append the pre-replace scene to that project's saved
                            // undo stack (keeping the older steps) so opening the
                            // project can Undo the replacement. If the undo step
                            // cannot be saved, restore the original scene instead
                            // of leaving an edit with no undo (1.447).
                            val original = originalScene
                            val existing = sessionHistory[id]?.snapshot
                                ?: runCatching { historyStore.read(updated)?.snapshot }.getOrNull()
                                ?: HistorySnapshot()
                            val snapshot = original?.let {
                                existing.withUndo(HistoryEntry(it), PERSISTED_STEPS)
                            }
                            val recorded = snapshot != null && runCatching {
                                historyStore.write(updated, snapshot)
                            }.getOrDefault(false)
                            if (recorded) {
                                sessionHistory.remove(id)
                                total += replacedHere
                            } else {
                                val rolledBack = original != null &&
                                    runCatching { projects.save(original) }.isSuccess
                                failed++
                                if (rolledBack) {
                                    PipelineLog.line(
                                        "find/replace: could not record undo for " +
                                            "${updated.name}; replacement rolled back",
                                    )
                                } else {
                                    // Even a rollback failed: keep the replacement counted
                                    // so the list refreshes to what is on disk, and log it.
                                    total += replacedHere
                                    sessionHistory.remove(id)
                                    PipelineLog.line(
                                        "find/replace: could not record undo for " +
                                            "${updated.name}; replacement kept, undo may be missing",
                                    )
                                }
                            }
                        }
                    }
                }
                completed = true
            } finally {
                activityId?.let { entryId ->
                    val state = if (!completed || failed > 0) {
                        ActivityState.FAILED
                    } else {
                        ActivityState.DONE
                    }
                    val title = when {
                        !completed -> "Find & replace failed"
                        total == 0 && failed == 0 -> "No matches found"
                        else -> "$total replaced"
                    }
                    val detail = when {
                        !completed -> "Stopped"
                        failed > 0 -> "${pluralize(failed, "project", "projects")} failed"
                        else -> ""
                    }
                    finishActivity(entryId, state, detail, title)
                }
            }
                if (total > 0) refreshProjects()
                onResult(total, failed)
            } finally {
                findReplaceRunning = false
                _state.update { state ->
                    if (state.message?.text == FIND_REPLACE_BUSY_MESSAGE) {
                        state.copy(message = null)
                    } else {
                        state
                    }
                }
            }
        }
    }

    private data class TrimFontQuery(
        val layerId: String,
        val font: String,
        val text: String,
    )

    private data class FindReplaceEstimate(
        val ms: Long,
        val fonts: Set<String>,
        val trimQueries: List<TrimFontQuery>,
    )

    /** True when a fallback candidate has no file the renderer could load. */
    private fun isFontFileMissing(app: Application, id: String): Boolean {
        if (id == Fonts.SYSTEM) return false
        if (FontCatalog.isLocal(id)) {
            val stored = FontCatalog.fileFor(id) ?: return true
            val file = File(stored).let { if (it.isAbsolute) it else File(app.filesDir, "fonts/$stored") }
            return !file.isFile
        }
        if (FontLibrary.isLibrary(id)) return FontLibrary.fileFor(id) == null
        return false
    }

    /**
     * The stack face that prevents resolving which font the renderer would
     * choose for [text], or null when the layer font covers every glyph or the
     * available candidates settle before any missing face. The first missing
     * candidate while the best available coverage is still partial is treated
     * as unavailable (1.466).
     */
    private fun unresolvedFallbackFont(
        app: Application,
        stack: List<String>,
        layerFont: String,
        text: String,
    ): String? {
        val total = text.count { !it.isWhitespace() }
        if (total == 0) return null
        val layerCovered = FontProvider.coverage(app, layerFont, text)
        if (layerCovered >= total) return null
        var best = layerCovered
        val candidates = (listOf(layerFont) + stack).distinct().drop(1)
        for (candidate in candidates) {
            if (isFontFileMissing(app, candidate)) return candidate
            val covered = FontProvider.coverage(app, candidate, text)
            if (covered >= total) return null
            if (covered > best) best = covered
        }
        return null
    }

    /**
     * Rough cost of a Find & replace before it starts, plus the fonts and
     * trim-target texts its translation trims will need. Tightening a changed
     * translation box is the expensive part, so the scenes are read once to
     * count matched boxes and the result budgets 150 ms per trimmed box, 4 ms
     * per changed layer and 150 ms per project for its save and history write.
     * Only a result over five seconds shows the activity bar (1.464); the
     * collected fonts are checked and downloaded before any project is written
     * (1.465), and fallback stack faces are resolved for each trim target
     * (1.466).
     */
    private fun estimateFindReplaceMs(
        ids: Set<String>,
        find: String,
        replace: String,
        caseSensitive: Boolean,
        scope: ReplaceScope,
        wordOnly: Boolean,
    ): FindReplaceEstimate {
        var trimBoxes = 0
        var changedLayers = 0
        var readProjects = 0
        val fonts = HashSet<String>()
        val trimQueries = ArrayList<TrimFontQuery>()
        for (id in ids) {
            val project = projects.read(id) ?: continue
            readProjects++
            for (page in project.pages) {
                for (layer in page.text) {
                    val source = if (scope.includesSource) {
                        replaceOccurrences(
                            layer.source, find, replace,
                            ignoreCase = !caseSensitive, wordOnly = wordOnly,
                        )
                    } else {
                        null
                    }
                    val translation = if (scope.includesTranslation) {
                        replaceOccurrences(
                            layer.translation, find, replace,
                            ignoreCase = !caseSensitive, wordOnly = wordOnly,
                        )
                    } else {
                        null
                    }
                    val matches = (source?.count ?: 0) + (translation?.count ?: 0)
                    if (matches == 0) continue
                    changedLayers++
                    if (translation != null && translation.count > 0 &&
                        translation.text != layer.translation && translation.text.isNotBlank()
                    ) {
                        trimBoxes++
                        fonts += layer.typography.font
                        trimQueries += TrimFontQuery(layer.id, layer.typography.font, translation.text)
                    }
                }
            }
        }
        return FindReplaceEstimate(
            ms = trimBoxes * 150L + changedLayers * 4L + readProjects * 150L,
            fonts = fonts,
            trimQueries = trimQueries,
        )
    }

    /**
     * Marks every project in [ids] translated, or not, in one pass. Only the
     * list's mark changes - no page is written - so this needs no confirmation.
     */
    fun setProjectsTranslated(ids: Set<String>, translated: Boolean) {
        if (ids.isEmpty()) return
        if (blockReadOnly(*ids.toTypedArray())) return
        val chosen = _state.value.projects.filter { it.id in ids }
        if (chosen.isEmpty()) return
        viewModelScope.launch {
            val locks = lockKeys(chosen.map { it.id })
            val note = startNote(
                if (translated) "Marking ${pluralize(chosen.size, "project", "projects")} as translated"
                else "Marking ${pluralize(chosen.size, "project", "projects")} as not translated",
                locks,
            )
            var failed = 0
            withContext(Dispatchers.IO) {
                for ((index, project) in chosen.withIndex()) {
                    val ok = runCatching {
                        projects.setTranslated(project.id, translated) { f ->
                            noteProgress(note, (index + f) / chosen.size)
                        }
                    }.getOrDefault(false)
                    if (!ok) failed++
                    noteProgress(note, (index + 1f) / chosen.size)
                }
            }
            refreshProjects()
            finishNote(
                note,
                when {
                    failed > 0 && translated ->
                        "Marked ${chosen.size - failed} of ${chosen.size} projects as translated; " +
                            "$failed could not be updated"
                    failed > 0 ->
                        "Marked ${chosen.size - failed} of ${chosen.size} projects as not translated; " +
                            "$failed could not be updated"
                    translated -> "Marked ${pluralize(chosen.size, "project", "projects")} as translated"
                    else -> "Marked ${pluralize(chosen.size, "project", "projects")} as not translated"
                },
                failed = failed > 0,
            )
        }
    }

    // ---- pages -------------------------------------------------------------

    fun importUris(uris: List<Uri>) {
        val project = _state.value.project ?: return
        if (uris.isEmpty()) return
        if (blockReadOnly(project.id)) return
        val locks = lockKeys(listOf(project.id))
        if (blockLocked("importing into it", locks)) return
        // Pages and translations are written into the project the run is also
        // saving whole; an import in the middle of that can lose the run's page.
        if (pipelineBusy()) {
            _state.value = _state.value.copy(
                error = Notice("A run, export or page job is still active; wait for it to finish."),
            )
            return
        }
        viewModelScope.launch {
            // A translation sheet is not an import: the only work is applying
            // the answers to the project, so the strip says so. Reading the
            // names is IO, so it happens off the main thread.
            val hasCsv = withContext(Dispatchers.IO) { uris.any { imports.isCsv(it) } }
            val csvMode = if (hasCsv && project.hasAnyTranslation()) {
                askCsvImportMode(listOf(project.name)) ?: return@launch
            } else {
                CsvImportMode.FILL_EMPTY
            }
            val applyingOnly = withContext(Dispatchers.IO) { uris.all { imports.isCsv(it) } }
            val entry = ActivityEntry(
                newId("a"),
                if (applyingOnly) "Applying translations" else "Importing…",
                state = ActivityState.RUNNING,
                // Reading files has no handle to cancel from here.
                stoppable = false,
                locks = locks,
            )
            addActivity(entry)
            importing = true
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    var current = project
                    var added = 0
                    var skipped = 0
                    var translated = 0
                    var opened: Project? = null
                    var sheetSkipped = 0
                    var affected = emptyMap<String, Set<String>>()
                    val fontStack = settings.fonts()
                    val textDefaults = settings.textDefaults()
                    val newProjectGroup = projects.groupOf(current.id)
                    for ((index, uri) in uris.withIndex()) {
                        when {
                            // A chatbot's translation sheet.
                            imports.isCsv(uri) -> {
                                val applied = imports.importCsv(current, uri, fontStack, textDefaults, csvMode)
                                if (applied == null) {
                                    skipped++
                                } else {
                                    current = applied.project
                                    translated += applied.applied
                                    skipped += applied.skipped
                                    sheetSkipped += applied.skipped
                                    if (applied.affected.isNotEmpty()) {
                                        val next = LinkedHashMap<String, Set<String>>(affected)
                                        for ((pageId, ids) in applied.affected) {
                                            next[pageId] = next[pageId].orEmpty() + ids
                                        }
                                        affected = next
                                    }
                                }
                            }

                            imports.isKoharu(uri) -> {
                                val created = imports.importProject(uri, newProjectGroup, settings.instructionProfile)
                                if (created != null) {
                                    opened = created
                                    break
                                }
                                skipped++
                            }

                            imports.isArchive(uri) -> {
                                // A project archive opens as a new project; a
                                // page archive adds pages to this one.
                                val created = imports.importProject(uri, newProjectGroup, settings.instructionProfile)
                                if (created != null) {
                                    opened = created
                                    break
                                }
                                val pageResult = imports.import(current, listOf(uri))
                                current = pageResult.project
                                added += pageResult.added
                                skipped += pageResult.skipped
                            }

                            else -> {
                                val pageResult = imports.import(current, listOf(uri))
                                current = pageResult.project
                                added += pageResult.added
                                skipped += pageResult.skipped
                            }
                        }
                        // Nine tenths for the files; the save and the page
                        // update that follow take the rest on finish.
                        updateActivity(entry.id) {
                            it.copy(progress = 0.9f * (index + 1) / uris.size.coerceAtLeast(1))
                        }
                    }
                    ImportOutcome(current, added, skipped, translated, opened, sheetSkipped, affected)
                }
            }
            result.onSuccess { outcome ->
                // A fresh project has no page selected; an import must put the
                // new page on the canvas instead of leaving it blank until the
                // user taps the rail. Only when the same project is still open:
                // the user may have left it while the files were read, and the
                // import must not pull them back into it.
                val imported = outcome.project
                val stillOpen = _state.value.project?.id == imported.id
                if (stillOpen) {
                    // The editor stayed interactive while files were read, so
                    // its scene is newer than the import's starting snapshot.
                    // Keep the live pages and take only the sheet's answers on
                    // boxes the user left blank, plus the new pages.
                    val live = _state.value.project
                    val trimIds = if (live != null && live.id == imported.id) {
                        affectedTrimIds(
                            live,
                            outcome.affected,
                            overwrite = csvMode == CsvImportMode.OVERWRITE,
                        )
                    } else {
                        emptyMap()
                    }
                    val mergedBase = if (live != null && live.id == imported.id) {
                        mergeImport(
                            live,
                            imported,
                            overwrite = csvMode == CsvImportMode.OVERWRITE,
                        )
                    } else {
                        imported
                    }
                    val merged = if (trimIds.isEmpty()) {
                        mergedBase
                    } else {
                        mergedBase.copy(
                            pages = mergedBase.pages.map { page ->
                                val ids = trimIds[page.id] ?: return@map page
                                TextFit.tighten(
                                    getApplication(),
                                    page,
                                    ids,
                                    settings.fonts(),
                                    settings.textDefaults(),
                                )
                            },
                        )
                    }
                    val active = _state.value.activePageId
                        ?.takeIf { id -> merged.pages.any { it.id == id } }
                        ?: merged.pages.firstOrNull()?.id
                    _state.value = _state.value.copy(project = merged, activePageId = active)
                    saveNow()
                } else {
                    // The repository already saved it on disk; the list needs
                    // the new counts.
                    refreshProjects()
                }
                val opened = outcome.opened
                val parts = buildList {
                    if (outcome.added > 0) add(pluralize(outcome.added, "page"))
                    if (outcome.translated > 0) add(pluralize(outcome.translated, "translation"))
                }
                // The same two lines the list shows: a result, and the reason
                // when there is nothing to report (1.269). An imported project
                // archive that opened a new project has no page/translation
                // count of its own, but it is still a success.
                val nothing = parts.isEmpty()
                val failed = nothing && opened == null
                val title = when {
                    opened != null -> "Imported ${quoted(opened.name)}"
                    // Nothing added and no sheet applied: the file was neither
                    // pages, a sheet nor a project.
                    failed -> "Import failed"
                    // A sheet-only import applies answers; it adds no pages, so
                    // "Imported" would be the wrong verb.
                    outcome.added == 0 && outcome.translated > 0 ->
                        "Applied ${pluralize(outcome.translated, "translation")}" +
                            if (outcome.skipped > 0) " · ${outcome.skipped} skipped" else ""

                    else -> "Imported ${parts.joinToString(" and ")}" +
                        if (outcome.skipped > 0) " · ${outcome.skipped} skipped" else ""
                }
                // The result stays in the activity bar: the strip is already
                // on screen, and a banner would cover the page (1.264).
                finishActivity(
                    entry.id,
                    if (failed) ActivityState.FAILED else ActivityState.DONE,
                    when {
                        opened != null -> ""
                        !nothing -> ""
                        // A sheet that placed no row is not a skipped file; the
                        // row count is what the user could act on (1.270).
                        outcome.sheetSkipped > 0 ->
                            "${pluralize(outcome.sheetSkipped, "row")} skipped: " +
                                "no text box in this project matched."
                        outcome.skipped > 0 ->
                            "${pluralize(outcome.skipped, "file")} skipped: not a project, " +
                                "readable page or translation sheet."
                        else ->
                            "Those files are not Lemon MTL projects, readable pages or translation sheets."
                    },
                    title = title,
                )
                if (failed) playChime()
                if (opened != null) openProject(opened)
            }.onFailure { error ->
                finishActivity(
                    entry.id,
                    ActivityState.FAILED,
                    error.message ?: "Import failed",
                    title = "Import failed",
                )
                playChime()
            }
            importing = false
        }
    }

    /**
     * Opens the Replace image confirmation for one page (1.547). No file
     * changes until [confirmReplaceImages].
     */
    fun prepareReplacePageImage(pageId: String, uri: Uri) {
        prepareReplacePageImages(listOf(pageId), listOf(uri))
    }

    /**
     * Maps the picked images to [pageIds] (page id, unique page label, then
     * natural order), reads each picked image once into a cache copy, and opens
     * the confirmation with the proposed mapping. An unreadable or incomplete
     * pick is refused before the prompt; nothing in the project is written
     * until the user confirms (1.547, 1.550).
     */
    fun prepareReplacePageImages(pageIds: List<String>, uris: List<Uri>) {
        val project = _state.value.project ?: return
        if (pageIds.isEmpty() || uris.isEmpty()) return
        if (blockReadOnly(project.id)) return
        val locks = lockKeys(listOf(project.id))
        if (blockLocked("replacing page images", locks)) return
        if (pipelineBusy()) {
            _state.value = _state.value.copy(
                error = Notice("A run, export or page job is still active; wait for it to finish."),
            )
            return
        }
        val wanted = pageIds.toSet()
        val targets = project.pages.mapIndexedNotNull { index, page ->
            if (page.id in wanted) PageImageMapping.Target(page.id, page.label, index + 1) else null
        }
        if (targets.isEmpty()) return
        viewModelScope.launch {
            val picked = withContext(Dispatchers.IO) {
                uris.map { uri -> imports.prepareReplacementPick(uri) }
                    .sortedBy { NaturalOrder.key(it.fileName) }
            }
            // A replacement that could not be read, decoded or found complete is
            // refused before the confirmation rather than opening a prompt that
            // can only fail on Replace (1.550).
            val unreadable = picked.filter { !it.readable }
            if (unreadable.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    picked.forEach { pick -> imports.discardReplacementPick(pick) }
                }
                _state.value = _state.value.copy(
                    error = Notice(
                        "Could not read ${unreadable.joinToString(", ") { "**${literalText(it.fileName)}**" }}. " +
                            "Pick a complete image file and try again.",
                    ),
                )
                return@launch
            }
            when (val plan = PageImageMapping.plan(targets, picked.map { it.fileName })) {
                is PageImageMapping.Result.Mismatch -> {
                    withContext(Dispatchers.IO) {
                        picked.forEach { pick -> imports.discardReplacementPick(pick) }
                    }
                    _state.value = _state.value.copy(
                        error = Notice(literalText(plan.message)),
                    )
                }
                is PageImageMapping.Result.Ready -> {
                    val ordered = targets.mapIndexed { index, target ->
                        target to picked[plan.mapping.order[index]]
                    }
                    val pairs = ordered.map { (target, pick) ->
                        ReplacePair(target.id, target.position, pick.fileName, pick.source!!)
                    }
                    val byId = project.pages.associateBy { it.id }
                    var dimensionsDiffer = false
                    var canScale = true
                    for (index in targets.indices) {
                        val old = byId[targets[index].id] ?: continue
                        val size = ordered[index].second.size ?: continue
                        if (size.first != old.width || size.second != old.height) {
                            dimensionsDiffer = true
                            if (!PageScale.sameAspect(old.width, old.height, size.first, size.second)) {
                                canScale = false
                            }
                        }
                    }
                    clearPendingReplace()
                    pendingReplace = PendingReplace(project.id, pairs)
                    _state.value = _state.value.copy(
                        replaceImagePrompt = ReplaceImagePrompt(
                            entries = targets.mapIndexed { index, target ->
                                ReplaceImageEntry(target.position, target.label, pairs[index].fileName)
                            },
                            modeLabel = when (plan.mapping.mode) {
                                PageImageMapping.Mode.PAGE_ID -> "by page id"
                                PageImageMapping.Mode.LABEL -> "by page name"
                                PageImageMapping.Mode.ORDER -> "in page order"
                            },
                            dimensionsDiffer = dimensionsDiffer,
                            canScale = dimensionsDiffer && canScale,
                        ),
                    )
                }
            }
        }
    }

    /** Closes the Replace images confirmation without changing anything (1.547, cached pick cleanup 1.550). */
    fun cancelReplaceImages() {
        clearPendingReplace()
        if (_state.value.replaceImagePrompt != null) {
            _state.value = _state.value.copy(replaceImagePrompt = null)
        }
    }

    /** Applies the confirmed image replacements (1.547, scene/history rebase 1.549, rollback 1.550). */
    fun confirmReplaceImages(scale: Boolean = false) {
        val pending = pendingReplace ?: return
        pendingReplace = null
        _state.value = _state.value.copy(replaceImagePrompt = null)
        fun discardPicks() {
            pending.pairs.forEach { pair -> runCatching { pair.source.delete() } }
        }
        val project = _state.value.project ?: run {
            discardPicks()
            return
        }
        if (project.id != pending.projectId || replacingImages) {
            discardPicks()
            return
        }
        if (blockReadOnly(project.id)) {
            discardPicks()
            return
        }
        val locks = lockKeys(listOf(project.id))
        if (blockLocked("replacing page images", locks)) {
            discardPicks()
            return
        }
        if (pipelineBusy()) {
            discardPicks()
            _state.value = _state.value.copy(
                error = Notice("A run, export or page job is still active; wait for it to finish."),
            )
            return
        }
        replacingImages = true
        viewModelScope.launch {
            val note = startNote(
                if (pending.pairs.size == 1) "Replacing image"
                else "Replacing ${pluralize(pending.pairs.size, "page image", "page images")}",
                locks,
            )
            importing = true
            val staged = ArrayList<ImportRepository.ReplacedPageImage>()
            try {
                val prepared = withContext(Dispatchers.IO) {
                    val current = projects.read(project.id)
                    if (current == null) {
                        return@withContext PrepareOutcome(
                            emptyMap(),
                            pending.pairs.map { it.fileName },
                            emptyList(),
                        )
                    }
                    val infos = HashMap<String, ReplaceInfo>()
                    val failed = ArrayList<String>()
                    val items = ArrayList<ImportRepository.ReplacedPageImage>()
                    for ((index, pair) in pending.pairs.withIndex()) {
                        val pageIndex = current.pages.indexOfFirst { it.id == pair.pageId }
                        val page = current.pages.getOrNull(pageIndex)
                        val replaced = if (page == null) {
                            null
                        } else {
                            runCatching {
                                imports.replacePageImage(
                                    project.id,
                                    page,
                                    pageIndex + 1,
                                    pair.fileName,
                                    pair.source,
                                )
                            }.getOrNull()
                        }
                        if (replaced == null) {
                            failed += pair.fileName
                        } else {
                            infos[page!!.id] = ReplaceInfo(
                                newWidth = replaced.page.width,
                                newHeight = replaced.page.height,
                                imageFile = replaced.page.imageFile,
                                imageRevision = replaced.page.imageRevision,
                            )
                            items += replaced
                        }
                        noteProgress(note, (index + 1f) / pending.pairs.size)
                    }
                    PrepareOutcome(infos, failed, items)
                }
                staged.addAll(prepared.items)
                if (prepared.infos.isEmpty()) {
                    finishNote(note, "Could not replace the page image", failed = true)
                    _state.value = _state.value.copy(
                        error = Notice(
                            "Could not read ${prepared.failed.joinToString(", ") { "**${literalText(it)}**" }}. " +
                                "Pick a complete image file and try again.",
                        ),
                    )
                    return@launch
                }

                fun transform(base: Project): Project = base.copy(
                    pages = base.pages.map { page ->
                        val info = prepared.infos[page.id] ?: return@map page
                        val scaled = if (
                            scale &&
                            PageScale.sameAspect(page.width, page.height, info.newWidth, info.newHeight)
                        ) {
                            PageScale.scaled(page, info.newWidth, info.newHeight)
                        } else {
                            page
                        }
                        scaled.copy(
                            imageFile = info.imageFile,
                            width = info.newWidth,
                            height = info.newHeight,
                            imageRevision = info.imageRevision,
                        )
                    },
                )
                fun rebaseEntry(entry: HistoryEntry): HistoryEntry =
                    entry.copy(project = transform(entry.project))

                // Let a history read still in flight restore its stack first, so
                // the replacement snapshot includes and rewrites it (1.551).
                historyLoadJob?.join()
                val snapshot = HistorySnapshot(
                    undo = history.undoEntries().map(::rebaseEntry).takeLast(PERSISTED_STEPS),
                    redo = history.redoEntries().map(::rebaseEntry).takeLast(PERSISTED_STEPS),
                )
                val persist = _settings.value.persistHistory
                val pendingHistory = historyWriteJob

                fun applyReplacedState(outcome: ReplaceOutcome) {
                    val live = _state.value.project
                    if (live != null && live.id == pending.projectId) {
                        _state.value = _state.value.copy(project = transform(live))
                        saveNow()
                    }
                    val undoNow = history.undoEntries()
                    val redoNow = history.redoEntries()
                    val undoScaled = undoNow.map(::rebaseEntry)
                    val redoScaled = redoNow.map(::rebaseEntry)
                    if (undoScaled != undoNow || redoScaled != redoNow) {
                        history.restore(undoScaled, redoScaled)
                        syncHistory()
                    }
                    val kept = sessionHistory[pending.projectId]
                    if (kept != null) {
                        sessionHistory[pending.projectId] = KeptHistory(
                            transform(kept.project),
                            HistorySnapshot(
                                undo = kept.snapshot.undo.map(::rebaseEntry),
                                redo = kept.snapshot.redo.map(::rebaseEntry),
                            ),
                        )
                    }
                    val snapshotNow = HistorySnapshot(
                        undo = undoScaled.takeLast(PERSISTED_STEPS),
                        redo = redoScaled.takeLast(PERSISTED_STEPS),
                    )
                    val matchesWritten = outcome.historyWritten && snapshotNow == snapshot
                    historyDirty = if (matchesWritten) {
                        false
                    } else {
                        !snapshotNow.isEmpty || !snapshot.isEmpty
                    }
                }

                val outcome = withContext(Dispatchers.IO) {
                    // An earlier history write must land before ours or it can
                    // overwrite the rebased stacks (1.550).
                    pendingHistory?.join()
                    withContext(NonCancellable) inner@ {
                        val installed = ArrayList<ImportRepository.InstalledPageImage>()
                        var installFailed = false
                        for (item in prepared.items) {
                            val done = runCatching { imports.installPageImage(item) }.getOrNull()
                            if (done == null) {
                                installFailed = true
                                break
                            }
                            installed += done
                        }
                        if (installFailed) {
                            for (i in installed.indices.reversed()) imports.rollbackPageImage(installed[i])
                            prepared.items.forEach { imports.discardStagedPageImage(it) }
                            projects.clearCache()
                            return@inner ReplaceOutcome(
                                kind = ReplaceKind.FILE_FAILED,
                                infos = prepared.infos,
                                failed = prepared.failed,
                            )
                        }

                        val oldPages = HashMap<String, Page>()
                        val saved = projects.updateScene(project.id) { scene ->
                            scene.copy(
                                pages = scene.pages.map { page ->
                                    val info = prepared.infos[page.id] ?: return@map page
                                    oldPages[page.id] = page
                                    val scaled = if (
                                        scale &&
                                        PageScale.sameAspect(page.width, page.height, info.newWidth, info.newHeight)
                                    ) {
                                        PageScale.scaled(page, info.newWidth, info.newHeight)
                                    } else {
                                        page
                                    }
                                    scaled.copy(
                                        imageFile = info.imageFile,
                                        width = info.newWidth,
                                        height = info.newHeight,
                                        imageRevision = info.imageRevision,
                                    )
                                },
                            )
                        }
                        if (saved == null) {
                            for (i in installed.indices.reversed()) imports.rollbackPageImage(installed[i])
                            projects.clearCache()
                            return@inner ReplaceOutcome(
                                kind = ReplaceKind.SAVE_FAILED,
                                infos = prepared.infos,
                                failed = prepared.failed,
                            )
                        }

                        var historyWritten = false
                        if (!snapshot.isEmpty && (persist || historyStore.hasHistory(saved))) {
                            var ok = false
                            for (attempt in 0 until 3) {
                                ok = runCatching { historyStore.write(saved, snapshot) }.getOrDefault(false)
                                if (ok) break
                                if (attempt < 2) delay(150L * (attempt + 1))
                            }
                            if (!ok) {
                                val restored = projects.updateScene(project.id) { scene ->
                                    scene.copy(
                                        pages = scene.pages.map { page ->
                                            oldPages[page.id] ?: page
                                        },
                                    )
                                }
                                if (restored != null) {
                                    for (i in installed.indices.reversed()) imports.rollbackPageImage(installed[i])
                                    projects.clearCache()
                                    return@inner ReplaceOutcome(
                                        kind = ReplaceKind.HISTORY_FAILED,
                                        infos = prepared.infos,
                                        failed = prepared.failed,
                                        rolledBack = true,
                                    )
                                }
                                // The scene could not be rolled back either: keep
                                // the new artwork and rebase history in memory.
                                installed.forEach { imports.commitPageImage(it) }
                                projects.clearCache()
                                return@inner ReplaceOutcome(
                                    kind = ReplaceKind.HISTORY_FAILED,
                                    infos = prepared.infos,
                                    failed = prepared.failed,
                                    saved = saved,
                                    rolledBack = false,
                                )
                            }
                            historyWritten = true
                        }
                        installed.forEach { imports.commitPageImage(it) }
                        projects.clearCache()
                        ReplaceOutcome(
                            kind = ReplaceKind.SUCCESS,
                            infos = prepared.infos,
                            failed = prepared.failed,
                            saved = saved,
                            historyWritten = historyWritten,
                            rolledBack = false,
                        )
                    }
                }

                when (outcome.kind) {
                    ReplaceKind.FILE_FAILED -> {
                        finishNote(note, "Could not replace the page image", failed = true)
                        _state.value = _state.value.copy(
                            error = Notice(
                                "Could not write the replacement image. Check that phone storage has enough free space and try again.",
                            ),
                        )
                    }
                    ReplaceKind.SAVE_FAILED -> {
                        finishNote(note, "Could not save the project", failed = true)
                        _state.value = _state.value.copy(
                            error = Notice(
                                "Could not save the project after replacing its images. Check that phone storage is writable and try again.",
                            ),
                        )
                    }
                    ReplaceKind.HISTORY_FAILED -> {
                        if (outcome.rolledBack) {
                            finishNote(note, "Could not save the undo history", failed = true)
                            _state.value = _state.value.copy(
                                error = Notice(
                                    "Could not update the undo history, so the image replacement was cancelled. " +
                                        "Check that phone storage has enough free space and try again.",
                                ),
                            )
                        } else {
                            applyReplacedState(outcome)
                            finishNote(note, "Could not update the undo history", failed = true)
                            _state.value = _state.value.copy(
                                error = Notice(
                                    "The image was replaced, but the undo history could not be updated. " +
                                        "Check phone storage and try again.",
                                ),
                            )
                        }
                    }
                    ReplaceKind.SUCCESS -> {
                        applyReplacedState(outcome)
                        val count = outcome.infos.size
                        if (outcome.failed.isEmpty()) {
                            finishNote(note, "Replaced ${pluralize(count, "page image", "page images")}")
                        } else {
                            finishNote(
                                note,
                                "Replaced ${pluralize(count, "page image", "page images")}; " +
                                    "${pluralize(outcome.failed.size, "file")} could not be read",
                                failed = true,
                            )
                            _state.value = _state.value.copy(
                                error = Notice(
                                    "Could not read ${outcome.failed.joinToString(", ") { "**${literalText(it)}**" }}. " +
                                        "Pick a complete image file and try again.",
                                ),
                            )
                        }
                    }
                }
            } finally {
                staged.forEach { item ->
                    runCatching { imports.discardStagedPageImage(item) }
                }
                discardPicks()
                importing = false
                replacingImages = false
            }
        }
    }

    private data class ImportOutcome(
        val project: Project,
        val added: Int,
        val skipped: Int,
        val translated: Int,
        val opened: Project?,
        /** Part of [skipped] that is sheet rows, not files (1.270). */
        val sheetSkipped: Int = 0,
        /** Page id -> layer ids that received a CSV translation in this import. */
        val affected: Map<String, Set<String>> = emptyMap(),
    )

    /**
     * Layers a CSV can still fill in the live scene: non-blank boxes only when
     * overwriting, otherwise only boxes whose live translation is blank because
     * [mergeImport] keeps a translation typed while the sheet was being read.
     */
    private fun affectedTrimIds(
        live: Project,
        affected: Map<String, Set<String>>,
        overwrite: Boolean,
    ): Map<String, Set<String>> {
        if (affected.isEmpty()) return emptyMap()
        val pages = live.pages.associateBy { it.id }
        return affected.mapNotNull { (pageId, ids) ->
            val page = pages[pageId] ?: return@mapNotNull null
            val layers = page.text.associateBy { it.id }
            val kept = ids.filterTo(HashSet()) { id ->
                val layer = layers[id] ?: return@filterTo false
                overwrite || layer.translation.isBlank()
            }
            if (kept.isEmpty()) null else pageId to kept
        }.toMap()
    }

    /**
     * Merges an import into the open scene without discarding edits made while
     * it ran. Pages already on screen stay live; an imported translation fills
     * only a box the user left blank, or overwrites one when [overwrite] was
     * chosen; pages the import added are appended.
     */
    private fun mergeImport(live: Project, imported: Project, overwrite: Boolean): Project {
        val importedPages = imported.pages.associateBy { it.id }
        val liveIds = live.pages.mapTo(HashSet()) { it.id }
        val existing = live.pages.map { page ->
            val fresh = importedPages[page.id] ?: return@map page
            val freshText = fresh.text.associateBy { it.id }
            page.copy(
                text = page.text.map { layer ->
                    val incoming = freshText[layer.id]
                    if (
                        incoming != null &&
                        incoming.translation.isNotBlank() &&
                        (overwrite || layer.translation.isBlank())
                    ) {
                        layer.copy(
                            translation = incoming.translation,
                            breakText = "",
                            breakLines = emptyList(),
                            breakParagraphEnds = emptyList(),
                            breakSize = 0f,
                        )
                    } else {
                        layer
                    }
                },
            )
        }
        val added = imported.pages.filter { it.id !in liveIds }
        return live.copy(pages = existing + added)
    }

    fun hasStorageAccess(): Boolean = projects.hasPublicAccess()

    fun storageDescription(): String = projects.storageDescription()

    /**
     * The glyph fallback chain, favourites first, then the stack, then the
     * system face. The canvas, the Properties preview, the fitted-size readout
     * and the crop all measure with this one list: a box trimmed with a
     * different fallback face re-wrapped its text after the crop.
     */
    fun fontChain(): List<String> = settings.fonts()

    /** The app's own folder, for Settings → About. */
    fun storagePath(): String = runCatching { projects.storageRoot().absolutePath }.getOrDefault("")

    /** Free space on the volume that holds the app's folders. */
    fun freeSpaceBytes(): Long = runCatching { projects.storageRoot().usableSpace }.getOrDefault(0L)

    /**
     * Re-reads the profile names, for a picker that is about to open.
     *
     * The names arrive with the instructions at startup and after every profile
     * action, so a dialog opened in the first moments of a cold start could show
     * an empty list - and only creating a profile refreshed it. Opening the
     * picker reads the folder again; the text is left alone, so a draft on
     * screen survives.
     */
    fun refreshInstructionProfiles() {
        viewModelScope.launch {
            // A draft typed a moment ago is still on its debounce; let it land,
            // or this read brings the previous text back (1.235).
            settleInstructionWrites()
            _state.value.project?.let { adoptOwnGuidance(it) }
            var changed = false
            val (profiles, pending, created) = withContext(Dispatchers.IO) {
                val pending = projects.migrateInstructions()
                var created = emptyMap<String, Long>()
                val names = projects.instructionProfiles().also { profiles ->
                    // The texts come along: a project can point at a profile of
                    // its own, and a file edited on the phone is picked up here
                    // (1.189).
                    // An empty read keeps what is in memory, the same rule the
                    // list follows below: a folder that could not be listed is
                    // not a folder with no profiles.
                    if (profiles.isNotEmpty()) {
                        val (fresh, failed) = readProfiles(profiles)
                        changed = replaceProfileCache(fresh, failed)
                        created = readProfileCreated(profiles)
                    }
                }
                Triple(names, pending, created)
            }
            val previousPending = _settings.value.instructionImportPending
            _settings.value = _settings.value.copy(
                instructionProfiles = if (profiles.isEmpty()) {
                    _settings.value.instructionProfiles
                } else {
                    profiles
                },
                instructionWords = profileWordCounts(),
                instructionCreated = if (profiles.isEmpty()) {
                    _settings.value.instructionCreated
                } else {
                    created
                },
                instructionImportPending = pending,
                // The read completed, even if it found nothing (1.376).
                instructionProfilesLoaded = true,
                // A different set of failures is a new notice (1.230).
                instructionImportDismissed = _settings.value.instructionImportDismissed &&
                    pending == previousPending,
                instructionRevision = _settings.value.instructionRevision + if (changed) 1 else 0,
            )
        }
    }

    /** Re-reads `Trash/Instructions` for the profiles window (1.222). */
    fun refreshInstructionTrash() {
        viewModelScope.launch {
            val entries = withContext(Dispatchers.IO) { projects.instructionTrash() }
            _settings.value = _settings.value.copy(instructionTrash = entries)
        }
    }

    /** Puts deleted profiles back and re-reads the folder once. */
    fun restoreInstructionProfiles(
        entries: List<ProjectRepository.TrashedInstruction>,
        onRestored: (Set<String>) -> Unit = {},
    ) {
        if (entries.isEmpty()) return
        // The trash folder lock serializes every guidance-trash action; restore
        // writes a unique new name, so no live profile-name lock is needed and
        // a run using a same-named live profile no longer blocks it (1.545).
        val locks = folderLockKeys(listOf(projects.instructionTrashRootPath()))
        if (blockLocked("restoring them", locks)) return
        viewModelScope.launch {
            val note = startNote(
                if (entries.size == 1) "Restoring ${quoted(entries.single().name)}"
                else "Restoring ${pluralize(entries.size, "guidance file")}",
                locks,
            )
            val restored = HashSet<String>()
            val failed = ArrayList<String>()
            val loaded = withContext(Dispatchers.IO) {
                // Serialize with Settings profile creation/rename and other
                // profile writes so two actions cannot choose the same free
                // name (1.546).
                instructionWrites.withLock {
                    for ((index, entry) in entries.withIndex()) {
                        if (projects.restoreInstructionProfile(entry) { f ->
                                noteProgress(note, (index + f) / entries.size)
                            }
                        ) {
                            restored += entry.file.absolutePath
                        } else {
                            failed += entry.name
                        }
                        noteProgress(note, (index + 1f) / entries.size)
                    }
                    if (restored.isNotEmpty()) loadInstructions() else null
                }
            }
            if (loaded != null) applyInstructions(loaded)
            if (failed.isNotEmpty()) {
                finishNote(
                    note,
                    if (failed.size == 1) "Could not restore ${quoted(failed[0])} from the **Recycle bin**"
                    else "Could not restore ${pluralize(failed.size, "guidance file")} from the **Recycle bin**",
                    failed = true,
                )
                _state.value = _state.value.copy(
                    error = Notice(if (failed.size == 1) {
                        "Could not restore **${literalText(failed[0])}** from the **Recycle bin** - the name may already be taken."
                    } else {
                        "Could not restore ${failed.size} guidance files from the **Recycle bin**."
                    }),
                )
            } else if (restored.size == 1) {
                entries.firstOrNull { it.file.absolutePath in restored }?.let {
                    finishNote(note, "Restored ${quoted(it.name)}")
                } ?: run { finishNote(note, "Restored 1 guidance file") }
            } else if (restored.size > 1) {
                finishNote(note, "Restored ${pluralize(restored.size, "guidance file")}")
            } else {
                finishNote(note, "Nothing was restored", failed = true)
            }
            refreshInstructionTrash()
            onRestored(restored)
        }
    }

    /** Deletes trashed profiles for good. */
    fun forgetInstructionProfiles(
        entries: List<ProjectRepository.TrashedInstruction>,
        onForgotten: (Set<String>) -> Unit = {},
    ) {
        if (entries.isEmpty()) return
        val locks = folderLockKeys(listOf(projects.instructionTrashRootPath()))
        if (blockLocked("deleting them", locks)) return
        viewModelScope.launch {
            val note = startNote(
                if (entries.size == 1) "Deleting ${quoted(entries.single().name)} permanently"
                else "Deleting ${pluralize(entries.size, "guidance file")} permanently",
                locks,
            )
            val forgotten = HashSet<String>()
            val failed = ArrayList<String>()
            withContext(Dispatchers.IO) {
                for ((index, entry) in entries.withIndex()) {
                    if (projects.forgetInstructionProfile(entry)) {
                        forgotten += entry.file.absolutePath
                    } else {
                        failed += entry.name
                    }
                    noteProgress(note, (index + 1f) / entries.size)
                }
            }
            if (failed.isNotEmpty()) {
                finishNote(
                    note,
                    if (failed.size == 1) "Could not delete ${quoted(failed[0])} permanently"
                    else "Could not delete ${pluralize(failed.size, "guidance file")} permanently",
                    failed = true,
                )
                _state.value = _state.value.copy(
                    error = Notice(if (failed.size == 1) {
                        "Could not permanently delete **${literalText(failed[0])}**."
                    } else {
                        "Could not permanently delete ${failed.size} guidance files."
                    }),
                )
            } else if (forgotten.size == 1) {
                val name = entries.firstOrNull { it.file.absolutePath in forgotten }?.name
                if (name != null) finishNote(note, "${quoted(name)} deleted")
                else finishNote(note, "Deleted 1 guidance file")
            } else if (forgotten.isNotEmpty()) {
                finishNote(note, "Deleted ${pluralize(forgotten.size, "guidance file")}")
            } else {
                finishNote(note, "Nothing was deleted", failed = true)
            }
            refreshInstructionTrash()
            onForgotten(forgotten)
        }
    }

    /** Empties `Trash/Instructions`; projects in their bin are untouched. */
    fun emptyInstructionTrash() {
        // Lock the trash folder itself so a just-deleted profile missing from
        // the cached list is covered too (1.544); the path is pure, no IO on
        // the main thread (1.545).
        val locks = folderLockKeys(listOf(projects.instructionTrashRootPath()))
        if (blockLocked("emptying the guidance **Recycle bin**", locks)) return
        viewModelScope.launch {
            val note = startNote("Emptying the guidance **Recycle bin**", locks)
            val (count, left) = withContext(Dispatchers.IO) {
                val entries = projects.instructionTrash()
                if (entries.isEmpty()) return@withContext 0 to 0
                val remaining = projects.emptyInstructionTrash { f -> noteProgress(note, f) }
                entries.size to remaining
            }
            if (left > 0) {
                finishNote(
                    note,
                    "Could not remove ${pluralize(left, "guidance file")}",
                    failed = true,
                )
                _state.value = _state.value.copy(
                    error = Notice("Could not remove ${pluralize(left, "guidance file")}. Check that phone storage is writable and try again."),
                )
            } else if (count == 0) {
                finishNote(note, "Guidance **Recycle bin** is already empty")
            } else {
                finishNote(note, "Deleted ${pluralize(count, "guidance file")}")
            }
            refreshInstructionTrash()
        }
    }

    /**
     * Picks up an edit of a profile made outside the app. The editor calls it
     * when it appears, the provider picker after a switch, and a run before its
     * plan is built (1.235).
     */
    fun reloadInstructions() {
        viewModelScope.launch {
            settleInstructionWrites()
            _state.value.project?.let { adoptOwnGuidance(it) }
            applyIfChanged(withContext(Dispatchers.IO) { loadInstructions() })
        }
    }

    /**
     * Lets a guidance write still waiting on its typing debounce land before
     * the folder is read back, so a reload cannot replace what is on screen
     * with the previous text (1.235).
     */
    private suspend fun settleInstructionWrites() {
        instructionsJob?.join()
        projectInstructionsJob?.join()
        secondInstructionsJob?.join()
        profileSwitchJob?.join()
        adoptGuidanceJob?.join()
    }

    /** Applies a folder read only when it would change something on screen. */
    private fun applyIfChanged(loaded: Instructions) {
        if (!loaded.changed &&
            loaded.text == _settings.value.instructions &&
            loaded.active == _settings.value.instructionProfile &&
            loaded.profiles == _settings.value.instructionProfiles &&
            loaded.created == _settings.value.instructionCreated &&
            loaded.pending == _settings.value.instructionImportPending &&
            _settings.value.instructionProfilesLoaded
        ) {
            return
        }
        applyInstructions(loaded)
    }

    /** The active profile, its text and the names on disk. */
    private data class Instructions(
        val active: String,
        val text: String,
        val profiles: List<String>,
        /** Guidance files the first-grant copy could not move (1.230). */
        val pending: List<String> = emptyList(),
        /** Any profile's text differs from what was in memory (1.235). */
        val changed: Boolean = false,
        /** Creation time of each profile, by name (1.414). */
        val created: Map<String, Long> = emptyMap(),
    )

    private fun applyInstructions(loaded: Instructions) {
        val previousPending = _settings.value.instructionImportPending
        _settings.value = _settings.value.copy(
            instructionProfile = loaded.active,
            instructions = loaded.text,
            instructionProfiles = loaded.profiles,
            instructionProfilesLoaded = true,
            instructionWords = profileWordCounts(),
            instructionCreated = loaded.created,
            instructionImportPending = loaded.pending,
            // A different set of failures is a new notice, even after a
            // dismiss (1.230).
            instructionImportDismissed = _settings.value.instructionImportDismissed &&
                loaded.pending == previousPending,
            // `profileTexts` is not Compose state; the bump is what redraws a
            // sheet showing a chapter's own profile (1.235).
            instructionRevision = _settings.value.instructionRevision + 1,
        )
        settings.instructions = loaded.text
        // The open project is left alone (1.187): a profile switch is a Settings
        // change, and a project that has not chosen its own guidance follows
        // `settings.instructions` through `effectiveRun` already. Writing the
        // text into the scene used to overwrite guidance a project had of its
        // own, and pinning it there (which 1.181 did) made the chapter stop
        // following the profile from that moment on.
    }

    /**
     * A new custom endpoint, named after its number and selected as the main
     * provider at once so its base URL is the next thing on screen; saved
     * fallback rows and their enabled state stay as they are. A [local] endpoint
     * is the same thing with the local rules: it streams, has no total timeout
     * and is not retried.
     */
    fun createCustomEndpoint(local: Boolean = false) {
        val id = settings.newCustomEndpointId()
        val number = id.substringAfterLast('-')
        val name = if (local) "Local endpoint $number" else "Custom endpoint $number"
        val endpoint = CustomEndpoint(id, name, local)
        updateSettings { state -> state.copy(customEndpoints = state.customEndpoints + endpoint) }
        selectProvider(id)
    }

    fun renameCustomEndpoint(id: String, name: String) {
        val clean = name.trim().ifBlank { "Custom endpoint" }
        updateSettings { state ->
            state.copy(
                customEndpoints = state.customEndpoints.map {
                    if (it.id == id) it.copy(name = clean) else it
                },
            )
        }
    }

    /** Deletes an endpoint and everything stored under it, key included. */
    fun deleteCustomEndpoint(id: String) {
        val state = _settings.value
        val endpoint = state.customEndpoints.firstOrNull { it.id == id } ?: return
        var primary = state.provider
        var fallbacks = state.fallbackEntries.filterNot { it.providerId == id }
        if (primary == id) {
            val promoted = fallbacks.firstOrNull()
            if (promoted != null) {
                primary = promoted.providerId
                fallbacks = fallbacks.drop(1)
                if (promoted.model.isNotBlank()) settings.setModel(primary, promoted.model)
            } else {
                primary = Provider.DEFAULT.id
            }
        }
        val fallbackEnabled = state.fallbackEnabled && (primary != Provider.DEFAULT.id || fallbacks.isNotEmpty())
        updateSettings { current ->
            current.copy(
                customEndpoints = current.customEndpoints.filterNot { it.id == id },
                favoriteProviders = current.favoriteProviders - id,
            )
        }
        settings.forgetProvider(endpoint.id)
        settings.setProviderSelection(primary, fallbacks, fallbackEnabled)
        applyProviderState()
    }

    fun toggleFavoriteProvider(id: String) {
        updateSettings { state ->
            val next = if (id in state.favoriteProviders) {
                state.favoriteProviders - id
            } else {
                state.favoriteProviders + id
            }
            state.copy(favoriteProviders = next)
        }
    }

    /** The base URL stored for any provider id; the picker shows each one. */
    fun providerBaseUrl(id: String): String = settings.base(id)

    /**
     * The provider ids that can translate right now: the shipped services that
     * have a key, and custom endpoints with a key *or* a base URL (a local
     * server needs none). The run sheet lists only these, so it cannot offer a
     * service whose key is empty and then fail on the first page.
     */
    fun providersWithKey(): List<String> {
        val custom = _settings.value.customEndpoints
        val presets = Provider.entries
            .filter { it != Provider.CUSTOM }
            .map { it.id }
            .filter { settings.key(it).isNotBlank() }
        val endpoints = custom
            .map { it.id }
            .filter { settings.key(it).isNotBlank() || settings.base(it).isNotBlank() }
        return (presets + endpoints).sortedWith(
            compareBy({ Providers.labelOf(it, custom).lowercase() }, { it }),
        )
    }

    /** The name the UI and the run messages use for a provider id. */
    private fun providerLabel(id: String): String =
        Providers.labelOf(id, _settings.value.customEndpoints)

    /** True when this provider step has the key/base and model a request needs. */
    private fun providerCanTranslate(candidate: ProviderCandidate): Boolean {
        val id = candidate.providerId
        val hasAccess = if (Providers.isCustom(id)) {
            settings.key(id).isNotBlank() || settings.base(id).isNotBlank()
        } else {
            settings.key(id).isNotBlank()
        }
        val needsModel = Providers.kindOf(id) != Provider.Kind.DEEPL
        return hasAccess && (!needsModel || candidateModel(candidate).isNotBlank())
    }

    /** The model one chain step uses: its own fallback model, or the provider's main one. */
    private fun candidateModel(candidate: ProviderCandidate): String =
        candidate.model?.takeIf { it.isNotBlank() } ?: settings.model(candidate.providerId)

    private data class TranslatorReadiness(
        val usable: List<ProviderCandidate>,
        val problem: String?,
    )

    private fun translatorReadiness(): TranslatorReadiness {
        val chain = _settings.value.providerChain
        if (chain.isEmpty()) {
            return TranslatorReadiness(emptyList(), "Translator is not selected")
        }
        val usable = chain.filter(::providerCanTranslate)
        if (usable.isNotEmpty()) return TranslatorReadiness(usable, null)
        val first = chain.first()
        val id = first.providerId
        val hasAccess = if (Providers.isCustom(id)) {
            settings.key(id).isNotBlank() || settings.base(id).isNotBlank()
        } else {
            settings.key(id).isNotBlank()
        }
        val problem = when {
            !hasAccess -> "No usable API key for **${literalText(providerLabel(id))}**"
            candidateModel(first).isBlank() && Providers.kindOf(id) != Provider.Kind.DEEPL ->
                "No translator model is selected for **${literalText(providerLabel(id))}**"
            else -> "Translator is not selected"
        }
        return TranslatorReadiness(emptyList(), problem)
    }

    fun selectInstructionProfile(name: String) {
        val current = _settings.value
        if (name == current.instructionProfile) return
        val from = current.instructionProfile
        if (from.isNotBlank() && !profileFailed(from) &&
            blockLocked("editing the profile", profileLockKeys(setOf(from)))
        ) {
            return
        }
        viewModelScope.launch {
            val loaded: Instructions? = withContext(Dispatchers.IO) {
                instructionWrites.withLock {
                    // The switch re-reads the folder, so a failed write would
                    // take the draft with it; stop and say so instead (1.243). A
                    // profile that failed to read is left untouched. A file
                    // deleted externally is recreated so the held draft is kept
                    // and the switch never silently drops it (1.420). A blank
                    // name is `None` (1.573): the current profile is flushed and
                    // Settings keeps no active profile.
                    val from = current.instructionProfile
                    if (from.isNotBlank() && !profileFailed(from)) {
                        val wrote = projects.writeInstructionsResult(
                            from,
                            current.instructions,
                            createIfMissing = true,
                        )
                        if (wrote != InstructionWrite.WRITTEN) return@withLock null
                    }
                    settings.instructionProfile = name
                    loadInstructions()
                }
            }
            if (loaded == null) {
                reportProfileSaveFailure()
                return@launch
            }
            applyInstructions(loaded)
        }
    }

    /**
     * Moves the profile counter past a just-created `untitled N` (1.335), so a
     * rename or a delete never hands the number to the next profile. A higher
     * number wins; a lower typed one is ignored.
     */
    private fun noteUntitledProfile(name: String) {
        val number = Untitled.numberOf(name) ?: return
        val counter = maxOf(settings.untitledProfileCounter, number)
        settings.untitledProfileCounter = counter
        val state = _settings.value
        if (counter > state.untitledProfileCounter) {
            _settings.value = state.copy(untitledProfileCounter = counter)
        }
    }

    /**
     * Saves the current text and starts a blank profile named by the user
     * (1.334). A taken name is numbered; an `untitled N` advances the profile
     * counter so its number is never handed out again (1.335).
     */
    fun newInstructionProfile(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val current = _settings.value
        val from = current.instructionProfile
        if (from.isNotBlank() && !profileFailed(from) &&
            blockLocked("editing the profile", profileLockKeys(setOf(from)))
        ) {
            return
        }
        viewModelScope.launch {
            var created: String? = null
            val loaded: Instructions? = withContext(Dispatchers.IO) {
                instructionWrites.withLock {
                    val from = current.instructionProfile
                    if (from.isNotBlank() && !profileFailed(from)) {
                        // Recreate a profile file deleted externally so the held
                        // draft is kept and +New never blocks on a missing file (1.419).
                        val wrote = projects.writeInstructionsResult(
                            from,
                            current.instructions,
                            createIfMissing = true,
                        )
                        if (wrote != InstructionWrite.WRITTEN) return@withLock null
                    }
                    // The typed name is the profile's; one already taken is
                    // numbered, as a rename would be (1.334).
                    val unique = projects.uniqueProfileName(clean)
                    // A profile whose file never landed would vanish at the next
                    // launch; leave the active one alone and report it (1.243).
                    if (!projects.writeInstructions(unique, "")) return@withLock null
                    settings.instructionProfile = unique
                    created = unique
                    loadInstructions()
                }
            }
            if (loaded == null) {
                reportProfileSaveFailure()
                return@launch
            }
            // State writes stay on the main thread (1.388).
            created?.let(::noteUntitledProfile)
            applyInstructions(loaded)
        }
    }

    fun renameInstructionProfile(from: String, to: String) {
        val clean = to.trim()
        if (clean.isEmpty() || clean == from) return
        if (blockLocked("renaming the profile", profileLockKeys(setOf(from, clean)))) return
        val current = _settings.value
        viewModelScope.launch {
            var writeResult: InstructionWrite? = null
            var missingSource = false
            val renamed: String? = withContext(Dispatchers.IO) {
                instructionWrites.withLock {
                    if (from == current.instructionProfile && !profileFailed(from)) {
                        // Renaming reloads the folder too; keep the draft first.
                        val wrote = projects.writeInstructionsResult(from, current.instructions, createIfMissing = false)
                        if (wrote != InstructionWrite.WRITTEN) {
                            writeResult = wrote
                            return@withLock null
                        }
                    }
                    val renamed = projects.withProfileFileLock {
                        val result = projects.renameInstructionProfile(from, clean)
                        if (result != null) {
                            // The old name's backups go with the rename, so a
                            // closed project still naming the old profile cannot
                            // restore it from its folder as a duplicate (1.540).
                            // Under the same lock as the rename, a concurrent
                            // backup restore cannot recreate the old live profile
                            // between the two steps (1.552).
                            projects.removeProfileBackups(setOf(from))
                        }
                        result
                    }
                    if (renamed == null) {
                        missingSource = !projects.instructionProfileExists(from)
                        return@withLock null
                    }
                    // The open project follows the rename and its next save
                    // writes the backup under the new name.
                    renameProfileCache(from, renamed)
                    renameInstructionCreated(from, renamed)
                    if (from == current.instructionProfile) settings.instructionProfile = renamed
                    renamed
                }
            }
            if (renamed == null) {
                when {
                    writeResult == InstructionWrite.MISSING ||
                        (writeResult == null && missingSource) -> reportProfileMissing()
                    writeResult == InstructionWrite.FAILED -> reportProfileSaveFailure()
                    else -> _state.value = _state.value.copy(
                        error = Notice("Could not rename the profile to **${literalText(clean)}**. Check that phone storage is writable and try again."),
                    )
                }
                return@launch
            }
            // The open project points at its profile by name (1.189), so the
            // rename has to follow it or the chapter would fall back to its
            // cached copy. Either slot may name the file (1.329).
            val open = _state.value.project
            if (open != null) {
                val run = open.run
                val primary = if (run.instructionsProfile == from) renamed else run.instructionsProfile
                val second = if (run.instructionsProfile2 == from) renamed else run.instructionsProfile2
                if (primary != run.instructionsProfile || second != run.instructionsProfile2) {
                    val updated = open.copy(
                        run = run.copy(
                            instructionsProfile = primary,
                            instructionsProfile2 = second,
                        ),
                    )
                    _state.value = _state.value.copy(project = updated)
                    scheduleSave(updated)
                }
            }
            applyInstructions(
                withContext(Dispatchers.IO) {
                    loadInstructions(preserveTextFrom = from.takeIf { it == current.instructionProfile })
                },
            )
        }
    }

    /**
     * Removes one profile, or every ticked one (1.190). A deleted active profile
     * leaves Settings on `None`; no blank replacement is created and no other
     * profile is selected automatically (1.574).
     */
    fun deleteInstructionProfiles(names: Set<String>) {
        if (names.isEmpty()) return
        if (blockLocked("deleting them", profileLockKeys(names))) return
        viewModelScope.launch {
            // Let any typing debounce land before the files move, so the latest
            // draft goes to the Recycle bin with its profile and no queued write
            // can recreate the file afterwards.
            settleInstructionWrites()
            val failedDeletes = ArrayList<String>()
            val loaded: Instructions? = withContext(Dispatchers.IO) {
                instructionWrites.withLock {
                    // Remove their literal backups from every project folder first,
                    // so opening an old project cannot restore a deleted profile from
                    // its backup (1.540). The cleanup and the live-file moves share
                    // one profile-file lock, so a concurrent backup restore cannot
                    // recreate a deleted profile in between (1.552).
                    projects.withProfileFileLock {
                        projects.removeProfileBackups(names)
                        for (name in names) {
                            if (!projects.deleteInstructionProfile(name)) failedDeletes += name
                        }
                    }
                    if (settings.instructionProfile in names) {
                        settings.instructionProfile = ""
                    }
                    loadInstructions()
                }
            }
            if (loaded == null) {
                _state.value = _state.value.copy(error = Notice("Could not delete the profile. Check that phone storage is writable and try again."))
            } else {
                // State writes stay on the main thread (1.388).
                applyInstructions(loaded)
                if (failedDeletes.isNotEmpty()) {
                    _state.value = _state.value.copy(
                        error = Notice("Could not move ${pluralize(failedDeletes.size, "profile")} to the **Recycle bin**. Check that phone storage is writable and try again."),
                    )
                }
                // A deleted profile clears only the slot that names it, so the
                // other profile in a pair survives (1.336). A deleted primary
                // becomes an explicit `None` with its cached text cleared; it
                // never pulls Settings' active profile (1.573).
                val open = _state.value.project
                if (open != null) {
                    val run = open.run
                    if (run.instructionsProfile in names || run.instructionsProfile2 in names) {
                        val updated = open.withoutProfiles(names)
                        _state.value = _state.value.copy(project = updated)
                        scheduleSave(updated)
                    }
                }
            }
            refreshInstructionTrash()
        }
    }

    /**
     * Retries the first-grant guidance copy (1.230). The profiles window's line
     * is the notice; a failure leaves the pending list and a banner.
     */
    fun retryInstructionImports() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                projects.migrateInstructions(force = true)
                loadInstructions()
            }
            applyInstructions(loaded)
            if (loaded.pending.isNotEmpty()) {
                _state.value = _state.value.copy(
                    error = Notice("Could not copy ${pluralize(loaded.pending.size, "guidance file")}. " +
                        "Check free space and try again."),
                )
            }
        }
    }

    /** Hides the pending-import line for this session (1.230). */
    fun dismissInstructionImports() {
        _settings.value = _settings.value.copy(instructionImportDismissed = true)
    }

    fun selectPage(pageId: String) {
        _state.value = _state.value.copy(activePageId = pageId, selectedTexts = emptySet())
        rememberPage(pageId)
    }

    /**
     * Remembers the page a project is showing. Opening the project again - now
     * or after the app is closed - comes back to it, which is what makes a
     * chapter resumed rather than restarted.
     */
    private fun rememberPage(pageId: String?) {
        val id = pageId ?: return
        val project = _state.value.project ?: return
        settings.setLastPage(project.id, id)
    }

    /**
     * Saves the ticked pages with the chapter. The rail ticks are local to the
     * project, so leaving and reopening restores them (1.221).
     */
    private fun updatePageSelection(selected: Set<String>) {
        val project = _state.value.project
        if (project == null || isReadOnly(project.id)) {
            _state.value = _state.value.copy(selectedPages = selected)
            return
        }
        val updated = project.copy(run = project.run.copy(selectedPages = selected.toList()))
        if (updated == project) {
            _state.value = _state.value.copy(selectedPages = selected)
            return
        }
        _state.value = _state.value.copy(project = updated, selectedPages = selected)
        scheduleSave(updated)
    }

    fun togglePageSelection(pageId: String) {
        val selected = _state.value.selectedPages.toMutableSet()
        if (!selected.add(pageId)) selected.remove(pageId)
        updatePageSelection(selected)
    }

    /**
     * Adds pages to the tick, without touching what is already ticked: the
     * pages rail's select dialog only ever adds, so a hand-made selection
     * survives a range.
     */
    fun selectPages(pageIds: Set<String>) {
        if (pageIds.isEmpty()) return
        updatePageSelection(_state.value.selectedPages + pageIds)
    }

    fun clearPageSelection() {
        if (_state.value.selectedPages.isEmpty()) return
        updatePageSelection(emptySet())
    }

    /** Replaces the ticked pages; what a drag-select gesture hands over. */
    fun setPageSelection(pageIds: Set<String>) {
        if (_state.value.selectedPages == pageIds) return
        updatePageSelection(pageIds)
    }

    fun renamePage(pageId: String, label: String) = mutatePage(pageId) { it.copy(label = label) }

    fun deletePage(pageId: String) {
        val project = _state.value.project ?: return
        if (blockReadOnly(project.id)) return
        val locks = lockKeys(listOf(project.id))
        if (blockLocked("deleting a page", locks)) return
        val note = startNote("Deleting page", locks)
        noteProgress(note, 0.5f)
        // The mutate is the read-only gate too: a refused edit returns null, and
        // then nothing else happens - no tick cleared, no row moved (1.267).
        val removed = mutateProject { project ->
            project.copy(pages = project.pages.filterNot { it.id == pageId })
        }
        if (removed == null) {
            finishNote(note, "Could not delete page", failed = true)
            return
        }
        // A deleted page must not keep its tick: the rail and the sheet would
        // otherwise count pages that no longer exist.
        val remaining = _state.value.selectedPages - pageId
        _state.value = _state.value.copy(
            selectedPages = remaining,
            activePageId = if (_state.value.activePageId == pageId) {
                _state.value.project?.pages?.firstOrNull()?.id
            } else {
                _state.value.activePageId
            },
        )
        updatePageSelection(remaining)
        rememberPage(_state.value.activePageId)
        finishNote(note, "Deleted page")
    }

    /**
     * Deletes several pages in one undo step, clearing their ticks and moving
     * the canvas off one that is going.
     */
    fun deletePages(ids: Set<String>) {
        if (ids.isEmpty()) return
        val project = _state.value.project ?: return
        val gone = project.pages.filter { it.id in ids }.size
        if (gone == 0) return
        // Refused on a read-only project: keep the ticks and say nothing (1.267).
        if (isReadOnly(project.id)) return
        val locks = lockKeys(listOf(project.id))
        val note = startNote("Deleting ${pluralize(gone, "page", "pages")}", locks)
        noteProgress(note, 0.3f)
        val removed = mutateProject { current ->
            current.copy(pages = current.pages.filterNot { it.id in ids })
        }
        if (removed == null) {
            finishNote(note, "Could not delete ${pluralize(gone, "page", "pages")}", failed = true)
            return
        }
        val active = _state.value.activePageId
        val remaining = _state.value.selectedPages - ids
        _state.value = _state.value.copy(
            selectedPages = remaining,
            activePageId = if (active in ids) _state.value.project?.pages?.firstOrNull()?.id else active,
        )
        updatePageSelection(remaining)
        rememberPage(_state.value.activePageId)
        finishNote(note, "Deleted ${pluralize(gone, "page", "pages")}")
    }

    /**
     * Moves every page in [ids] one step in the direction of [delta], as one
     * undo step (1.186). A run of ticked pages walks up or down together; the
     * maths is [PageOrder.step], so a page with nowhere to go stays put while
     * the others move, and the call is a no-op when the order is unchanged.
     */
    fun movePages(ids: Set<String>, delta: Int) {
        val pages = _state.value.project?.pages ?: return
        val order = PageOrder.step(pages.map { it.id }, ids, delta)
        if (order == pages.map { it.id }) return
        val byId = pages.associateBy { it.id }
        mutateProject { it.copy(pages = order.mapNotNull(byId::get)) }
    }

    /**
     * Moves every page in [ids] to one place, keeping their order: the first of
     * them lands at the 0-based [index] and the rest follow ([PageOrder.to]).
     * That is what "move these pages to 2" means, and it is one undo step.
     */
    fun movePagesTo(ids: Set<String>, index: Int) {
        val pages = _state.value.project?.pages ?: return
        val order = PageOrder.to(pages.map { it.id }, ids, index)
        if (order == pages.map { it.id }) return
        val byId = pages.associateBy { it.id }
        mutateProject { it.copy(pages = order.mapNotNull(byId::get)) }
    }

    /**
     * The pages drawer's *Sort by name* (1.337): every page in the natural
     * order of its name, as one undo step.
     *
     * The open page is an id, so it stays the open page wherever it lands, and
     * a chapter that is already in order costs no undo entry. The result is a
     * row in the activity strip - the drawer covers the canvas, and a banner
     * would sit under it - so a sort that did nothing says so.
     */
    fun sortPagesByName() {
        val project = _state.value.project ?: return
        if (project.pages.size < 2) {
            addNote("This project has fewer than two pages; nothing to sort")
            return
        }
        val sorted = PageSort.byName(project.pages)
        if (sorted.map { it.id } == project.pages.map { it.id }) {
            addNote("Pages are already in name order")
            return
        }
        val locks = lockKeys(listOf(project.id))
        val note = startNote("Sorting ${pluralize(project.pages.size, "page", "pages")} by name", locks)
        noteProgress(note, 0.4f)
        val updated = mutateProject { it.copy(pages = sorted) }
        if (updated == null) {
            finishNote(note, "Could not sort the pages", failed = true)
            return
        }
        finishNote(note, "Sorted ${pluralize(updated.pages.size, "page", "pages")} by name")
    }

    /** Clears every translation on [ids] in one undo step (1.475). */
    fun clearPageTranslations(ids: Set<String>) {
        if (ids.isEmpty()) return
        val project = _state.value.project ?: return
        val cleared = project.clearPageTranslations(ids)
        if (cleared === project) return
        mutateProject { cleared }
    }

    /** Marks [ids] reviewed or not, in one undo step. */
    fun setPagesReviewed(ids: Set<String>, reviewed: Boolean) {
        if (ids.isEmpty()) return
        val project = _state.value.project ?: return
        if (project.pages.none { it.id in ids && it.reviewed != reviewed }) return
        mutateProject { current ->
            current.copy(
                pages = current.pages.map { page ->
                    if (page.id in ids) page.copy(reviewed = reviewed) else page
                },
            )
        }
    }

    /**
     * Clears the "stage failed" marks on [ids], as one undo step (1.255).
     *
     * Dismissing costs the record of which stage failed, never the page: no
     * page data is touched, and Undo brings the red line back. A page without a
     * mark is left alone, and the call is a no-op when none of [ids] carries
     * one, so it never adds an empty entry to the undo stack.
     */
    fun dismissFailedStages(ids: Set<String>) {
        if (ids.isEmpty()) return
        val project = _state.value.project ?: return
        if (project.pages.none { it.id in ids && it.failedStages.isNotEmpty() }) return
        mutateProject { current ->
            current.copy(
                pages = current.pages.map { page ->
                    if (page.id in ids && page.failedStages.isNotEmpty()) {
                        page.copy(failedStages = emptyList())
                    } else {
                        page
                    }
                },
            )
        }
    }

    // ---- selection and tools ----------------------------------------------

    /**
     * Picks a tool. Tapping the tool already in hand puts **Select** back (a
     * paint tool is a temporary mode), except on Select itself, where there is
     * nothing to go back to.
     */
    fun setTool(tool: Tool) {
        val current = _state.value.tool
        val next = if (tool == current && tool != Tool.SELECT) Tool.SELECT else tool
        if (next == current) return
        val state = _state.value
        _state.value = when {
            // Broom mode deletes boxes instead of select-add; entering it leaves
            // no selection behind (1.390).
            next == Tool.BROOM -> state.copy(tool = next, selectedTexts = emptySet())
            // Selecting a tool never changes the mask eye (1.431): only the
            // Properties mask row's eye controls showMask.
            else -> state.copy(tool = next)
        }
    }

    /** Peek at the artwork only: every textbox and the cleanup overlay hide. */
    fun toggleHideAllLayers() {
        val hiding = !_state.value.hideAllLayers
        _state.value = _state.value.copy(
            hideAllLayers = hiding,
            // Nothing on the page is touchable while the eye is crossed, so the
            // selection goes with it - no invisible box to nudge or crop. Not an
            // edit: the stacks are left alone (1.289).
            selectedTexts = if (hiding) emptySet() else _state.value.selectedTexts,
        )
    }

    /** The Text Layer eye: hides every box, or brings them all back. */
    fun toggleAllTextVisibility() {
        val page = _state.value.page ?: return
        if (page.text.isEmpty()) return
        val visible = page.text.none { it.visible }
        mutateActivePage { current ->
            current.copy(text = current.text.map { it.copy(visible = visible) })
        }
    }

    fun setCleanupVisible(visible: Boolean) {
        val pageId = _state.value.activePageId ?: return
        mutatePage(pageId) { it.copy(cleanupVisible = visible) }
    }

    /**
     * The Properties mask layer's persistent eye: a view aid for this page,
     * not an export change, and the only path that turns `showMask` on. Filling
     * tools and the page-bar eye card preview the mask without changing it
     * (1.432).
     */
    fun setMaskVisible(visible: Boolean) {
        _state.update { it.copy(showMask = visible) }
    }

    /** The run sheet's "one run" checkbox. Unchecking drops the armed value. */
    fun setMaskDilationOneRun(checked: Boolean) {
        updateSettings {
            it.copy(
                maskDilationOneRun = checked,
                // Checking arms the slider at the value it shows: the global
                // one until the user moves it.
                maskDilationPending = when {
                    !checked -> -1
                    it.maskDilationPending >= 0 -> it.maskDilationPending
                    else -> it.maskDilation
                },
            )
        }
    }

    /** The run sheet's slider while "one run" is checked: armed, not global. */
    fun setPendingMaskDilation(value: Int) {
        updateSettings {
            it.copy(
                maskDilationOneRun = true,
                maskDilationPending = value.coerceIn(0, 12),
            )
        }
    }

    /** A successful fill used the armed value: drop it and uncheck the box. */
    private fun consumeOneRunDilation() {
        if (!_settings.value.maskDilationOneRun && _settings.value.maskDilationPending < 0) return
        updateSettings { it.copy(maskDilationOneRun = false, maskDilationPending = -1) }
    }

    fun toggleFavoriteFont(id: String) {
        val favorites = _settings.value.favoriteFonts
        updateSettings {
            it.copy(favoriteFonts = if (id in favorites) favorites - id else favorites + id)
        }
    }

    /** Favourites or unfavourites several faces in one write (1.283). */
    fun setFavoriteFonts(ids: Set<String>, favorite: Boolean) {
        if (ids.isEmpty()) return
        val favorites = _settings.value.favoriteFonts
        val next = if (favorite) favorites + ids else favorites - ids
        if (next == favorites) return
        updateSettings { it.copy(favoriteFonts = next) }
    }

    /** Copies font files the user picked into filesDir and lists them. */
    fun importLocalFonts(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val results = withContext(Dispatchers.IO) {
                uris.map { uri -> runCatching { copyLocalFont(uri) } }
            }
            val fonts = results.mapNotNull { it.getOrNull() }
            val failed = results.size - fonts.size
            if (fonts.isNotEmpty()) {
                updateSettings { it.copy(localFonts = it.localFonts + fonts) }
                _state.value = _state.value.copy(
                    message = Notice(when {
                        fonts.size == 1 -> "Added font **${literalText(fonts.first().label)}**"
                        else -> "Added ${fonts.size} fonts"
                    } + if (failed > 0) " · $failed could not be read" else ""),
                )
            } else {
                _state.value = _state.value.copy(error = Notice("Could not read those files as fonts. Pick **.ttf** or **.otf** files."))
            }
        }
    }

    fun importLocalFont(uri: Uri) = importLocalFonts(listOf(uri))

    private fun copyLocalFont(uri: Uri): LocalFont {
        val display = imports.displayName(uri).ifBlank { "font.ttf" }
        val safe = display.replace(Regex("[^A-Za-z0-9._-]"), "_")
        // Phone storage when available, so an uninstall does not take the font.
        val dir = projects.fontsDir()
        // The id, not just the clock, makes the file unique even when several
        // fonts are imported in the same millisecond.
        val id = newId("local")
        val file = java.io.File(dir, "$id-$safe")
        getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        } ?: error("Could not read **${literalText(display)}**")
        return LocalFont(
            id = id,
            label = display.substringBeforeLast('.').replace('_', ' ').ifBlank { "Local font" },
            file = file.absolutePath,
        )
    }

    /**
     * Fonts imported before they lived in phone storage are copied out of the
     * app's private folder the first time access is available.
     */
    /**
     * "All files access" was just granted: settings a previous install left in
     * `Lemon MTL/settings.json` are merged in, the file is (re)written, and the
     * UI state is reloaded so the theme, colours and fonts update at once.
     */
    fun restoreSettings() {
        if (!projects.hasPublicAccess()) return
        viewModelScope.launch {
            // Read off the main thread; the state writes stay on it, so a
            // setting changed at the same moment is not lost.
            val restored = withContext(Dispatchers.IO) {
                settings.restoreFromPhoneStorage()
                settings.mirrorToPhoneStorage()
                ColorHistory.attach(settings)
                readSettings()
            }
            _settings.value = restored
            // `readSettings` carries the stored preference text, not the files:
            // read the instructions folder after it, so the editor, the profile
            // list and the pending copy come from disk and an external edit is
            // not replaced by the older preference (1.233). The resume's
            // `reloadInstructions` applies the same state.
            applyInstructions(withContext(Dispatchers.IO) { loadInstructions() })
            // The batch sheet's ticks belong to the state that was built before
            // the storage grant, so a mirror restored here has to reach it too -
            // but only where the install had no answer of its own, which is what
            // `runStages` being null means, and never over an open chapter's own
            // ticks (1.212). The scope is not restored: a launch
            // starts on Current page (1.181).
            if (_state.value.project == null) {
                settings.runStages?.let { stages -> _state.update { it.copy(stages = stages) } }
            }
            FontCatalog.update(restored.localFonts)
            withContext(Dispatchers.IO) {
                // The font library follows the storage grant: faces already
                // fetched into the private folder before it stay usable, new
                // ones land in Lemon MTL/Fonts.
                FontLibrary.init(getApplication(), projects.fontsDir())
                // The download folder follows the grant the same way: already
                // fetched models stay usable, new ones land in Lemon MTL/Models.
                ModelLibrary.init(getApplication(), projects.modelsDir(), BuildConfig.MODEL_BASE_URL)
                // What was fetched while the app could only see its private
                // folder moves into the shared one here, so the grant costs no
                // re-download.
                ModelLibrary.migrateFrom(File(getApplication<Application>().filesDir, "models"))
            }
            refreshModelState()
        }
    }

    fun migrateLocalFonts() {
        if (!projects.hasPublicAccess()) return
        viewModelScope.launch(Dispatchers.IO) {
            val target = projects.fontsDir()
            // Read before writing: an empty preference list must not erase a
            // manifest left by a previous install.
            val manifest = projects.readFontManifest()
            var changed = false
            val updated = _settings.value.localFonts.map { font ->
                if (java.io.File(font.file).isAbsolute) return@map font
                val source = java.io.File(getApplication<Application>().filesDir, "fonts/${font.file}")
                if (!source.isFile) return@map font
                val destination = java.io.File(target, font.file)
                val copied = runCatching {
                    if (!destination.exists()) source.copyTo(destination)
                    true
                }.getOrDefault(false)
                if (copied) {
                    changed = true
                    font.copy(file = destination.absolutePath)
                } else {
                    font
                }
            }
            if (changed) updateSettings { it.copy(localFonts = updated) }
            // A previous install left its list in Lemon MTL/Fonts/fonts.txt; the
            // files were never removed, so the fonts come back after a
            // reinstall (preferences are app data and are not).
            val known = _settings.value.localFonts.map { it.id }.toSet()
            val restored = manifest.filter { it.id !in known }
            if (restored.isNotEmpty()) {
                updateSettings { it.copy(localFonts = it.localFonts + restored) }
            } else {
                projects.writeFontManifest(_settings.value.localFonts)
            }
        }
    }

    fun removeLocalFont(id: String) = removeLocalFonts(setOf(id))

    /** Deletes several imported faces, in one settings write (1.283). */
    fun removeLocalFonts(ids: Set<String>) {
        if (ids.isEmpty()) return
        val fonts = _settings.value.localFonts.filter { it.id in ids }
        if (fonts.isEmpty()) return
        updateSettings { it.copy(localFonts = it.localFonts - fonts.toSet()) }
        viewModelScope.launch(Dispatchers.IO) {
            // The path can come from `Fonts/fonts.txt`, which lives on shared
            // storage, so only a file inside a font folder is ours to delete.
            val roots = listOf(
                projects.fontsDir().canonicalFile,
                java.io.File(getApplication<Application>().filesDir, "fonts").canonicalFile,
            )
            for (font in fonts) runCatching {
                val stored = java.io.File(font.file)
                val file = if (stored.isAbsolute) stored
                else java.io.File(getApplication<Application>().filesDir, "fonts/${font.file}")
                val candidate = file.canonicalFile
                if (roots.any { candidate.path.startsWith(it.path + java.io.File.separator) }) {
                    candidate.delete()
                } else {
                    PipelineLog.line("fonts: refusing to delete ${candidate.path} outside the font folder")
                }
            }
        }
    }

    /**
     * Deletes a face the library downloaded, freeing the space. Pages that still
     * store it draw in the system face until it is fetched again.
     */
    fun removeDownloadedFont(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            FontLibrary.remove(id)
            FontProvider.forget(id)
        }
    }

    // ---- remote models -----------------------------------------------------

    /** True when the current connection is metered, so 708 MB must be asked about. */
    private fun metered(): Boolean = runCatching {
        val manager = getApplication<Application>().getSystemService(ConnectivityManager::class.java)
        manager?.isActiveNetworkMetered ?: false
    }.getOrDefault(false)

    private var downloadJob: Job? = null

    /**
     * True until the download's IO thread has stopped. `downloadJob.isActive`
     * goes false the moment `cancel()` is called, while the blocking read is
     * still writing the part file: a second "Download now" then started a
     * second writer on the same part, and the interleaved file failed its size
     * check (112 MB against 137). This flag is cleared in the coroutine's
     * `finally`, after the IO has returned.
     */
    private var downloadRunning = false
    /** The activity entry of a banner-started model download, kept across projects. */
    private var modelActivityId: String? = null
    /** Set once the user agreed to a metered download; a second ask is noise. */
    private var meteredApproved = false
    /** Waits for the confirmation when a run needs the models on mobile data. */
    private var promptGate: CompletableDeferred<Boolean>? = null
    /** Distinguishes "the banner asked" from "a run is waiting" for the dialog. */
    private var promptStartsDownload = false
    /** The files a pending "download all" asked for; empty means selected. */
    private var requestedModels: List<String> = emptyList()

    /**
     * The files the app's selected detection, masking, OCR, inpainting and
     * bubble models need. The stage models are Settings (1.210), so the editor,
     * the banner and Settings → Pipeline all read the same list.
     */
    private fun settingsFiles(): List<String> = StageModels.activeFiles(
        _settings.value.detectorModel,
        _settings.value.ocrModel,
        _settings.value.inpaintModel,
        _settings.value.maskModel,
        _settings.value.bubbleModel,
        _settings.value.autoFitToBubble,
    )

    private fun refreshModelState() {
        val missing = ModelLibrary.missing(settingsFiles())
        val missingDefault = ModelLibrary.missing(defaultFiles())
        val missingAll = ModelLibrary.missing(allModelFiles())
        _state.value = _state.value.copy(
            missingModels = missing.size,
            missingModelBytes = missing.sumOf { it.bytes },
            defaultMissingModels = missingDefault.size,
            defaultMissingBytes = missingDefault.sumOf { it.bytes },
            settingsMissingModels = missing.size,
            settingsMissingBytes = missing.sumOf { it.bytes },
            missingAllModels = missingAll.size,
            missingAllBytes = missingAll.sumOf { it.bytes },
        )
    }

    /** Every file the default choice of each stage names (1.537). */
    private fun defaultFiles(): List<String> =
        StageModels.defaultFiles(_settings.value.autoFitToBubble)

    /** Every file any stage can run, for the download-all button. */
    private fun allModelFiles(): List<String> =
        (StageModels.DETECTORS + StageModels.BUBBLE_DETECTORS + StageModels.OCRS +
            StageModels.INPAINTERS + StageModels.MASKERS)
            .flatMap { it.files }
            .distinct()

    fun dismissModelBanner() {
        _state.value = _state.value.copy(modelBannerDismissed = true)
    }

    /** The project page's "Download now": asks first on a metered connection. */
    fun requestModelDownload() {
        if (downloadJob?.isActive == true) return
        // Settings' button, so Settings' own pickers: the models are app-wide
        // and the open chapter uses the same ones (1.210).
        if (ModelLibrary.missing(settingsFiles()).isEmpty()) {
            refreshModelState()
            return
        }
        requestedModels = settingsFiles()
        if (metered() && !meteredApproved) {
            promptStartsDownload = true
            _state.value = _state.value.copy(modelPrompt = true)
            return
        }
        startModelDownload()
    }

    /** The banner's "Use defaults": select the default choice of every stage (1.537). */
    fun useDefaultModels() {
        applyDefaultModels()
    }

    /**
     * The banner's "Download defaults · n MB" (1.537): select the default model
     * of every stage and immediately download the default files that are
     * missing, through the same metered prompt and progress path as a selected
     * download.
     */
    fun requestDefaultModelDownload() {
        if (downloadJob?.isActive == true) return
        applyDefaultModels()
        val files = defaultFiles()
        if (ModelLibrary.missing(files).isEmpty()) {
            refreshModelState()
            return
        }
        requestedModels = files
        if (metered() && !meteredApproved) {
            promptStartsDownload = true
            _state.value = _state.value.copy(modelPrompt = true)
            return
        }
        startModelDownload()
    }

    private fun applyDefaultModels() {
        updateSettings { state ->
            state.copy(
                detectorModel = StageModels.detector("").id,
                ocrModel = StageModels.ocr("").id,
                inpaintModel = StageModels.inpaint("").id,
                maskModel = StageModels.masker("").id,
                bubbleModel = StageModels.bubble("").id,
            )
        }
        refreshModelState()
    }

    /**
     * Settings' "Download all models": every choice in every stage, not only
     * the selected ones. The same prompt and progress as the banner.
     */
    fun requestDownloadAllModels() {
        if (downloadJob?.isActive == true) return
        val files = allModelFiles()
        if (ModelLibrary.missing(files).isEmpty()) {
            refreshModelState()
            return
        }
        requestedModels = files
        if (metered() && !meteredApproved) {
            promptStartsDownload = true
            _state.value = _state.value.copy(modelPrompt = true)
            return
        }
        startModelDownload()
    }

    /** "Download" in the mobile-data dialog. */
    fun confirmModelPrompt() {
        val download = promptStartsDownload
        promptStartsDownload = false
        meteredApproved = true
        _state.value = _state.value.copy(modelPrompt = false)
        if (download) {
            startModelDownload()
            // A run was waiting on the same approval: let it continue once the
            // banner's transfer is done, instead of starting a second one.
            val gate = promptGate
            if (gate != null) {
                promptGate = null
                viewModelScope.launch {
                    downloadJob?.join()
                    gate.complete(true)
                }
            }
        } else {
            promptGate?.complete(true)
            promptGate = null
        }
    }

    /** "Not now": the banner stays, a run that was waiting stops. */
    fun dismissModelPrompt() {
        promptStartsDownload = false
        requestedModels = emptyList()
        _state.value = _state.value.copy(modelPrompt = false)
        promptGate?.complete(false)
    }

    /**
     * Downloads every missing model with one activity entry, so the banner and
     * the notification both show it. Runs in the foreground service, because a
     * 328 MB graph outlives a trip to the home screen, and stops when the user
     * cancels rather than fetching the rest in the background.
     */
    private fun startModelDownload() {
        if (downloadRunning) return
        val app = getApplication<Application>()
        val files = requestedModels.ifEmpty { settingsFiles() }
        requestedModels = emptyList()
        val missing = ModelLibrary.missing(files)
        if (missing.isEmpty()) {
            refreshModelState()
            return
        }
        downloadRunning = true
        val entry = ActivityEntry(newId("a"), "Downloading models", state = ActivityState.RUNNING)
        modelActivityId = entry.id
        addActivity(entry)
        ProcessingService.start(app, "Lemon MTL · Models", "Starting the download")
        _state.value = _state.value.copy(modelDownload = 0f, modelDownloadLabel = missing.first().label)
        downloadJob = viewModelScope.launch {
            val job = coroutineContext[Job]
            try {
                val ok = withContext(Dispatchers.IO) {
                    ModelLibrary.ensureAll(app, missing, isCancelled = { job?.isActive == false }) { label, fraction ->
                        _state.value = _state.value.copy(modelDownload = fraction, modelDownloadLabel = label)
                        updateActivity(entry.id) { it.copy(title = "Downloading **${literalText(label)}** model", progress = fraction) }
                        notifyProgress("Lemon MTL · $label", "${(fraction * 100).toInt()}%", (fraction * 100).toInt())
                    }
                }
                if (ok) {
                    refreshModelState()
                    updateActivity(entry.id) { it.copy(title = "Models downloaded") }
                    finishActivity(entry.id, ActivityState.DONE, "")
                    _state.value = _state.value.copy(message = Notice("Models downloaded. The selected stages can now run."))
                } else {
                    finishActivity(entry.id, ActivityState.FAILED, "Could not download all models")
                    playChime()
                    _state.value = _state.value.copy(
                        error = Notice("Could not download the models. Check the connection and try again."),
                    )
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                finishActivity(entry.id, ActivityState.STOPPED, "Stopped")
                throw cancelled
            } catch (error: Throwable) {
                finishActivity(
                    entry.id,
                    ActivityState.FAILED,
                    error.message ?: "Could not download all models",
                )
                playChime()
                _state.value = _state.value.copy(
                    error = Notice("Could not download the models. Check the connection and try again."),
                )
            } finally {
                downloadRunning = false
                modelActivityId = null
                downloadJob = null
                // The count in the banner is stale otherwise: a cancelled or
                // failed transfer has still saved the files it finished, and
                // the next press must show what is actually left.
                refreshModelState()
                stopServiceIfIdle()
                _state.value = _state.value.copy(modelDownload = null, modelDownloadLabel = "")
            }
        }
    }

    /** The banner's Cancel: stops the transfer at the next chunk, keeping the
     * part it already has so the next press resumes it. */
    fun cancelModelDownload() {
        downloadJob?.cancel()
    }

    /**
     * Ensures the models the given stages need, downloading them into the run's
     * own activity when they are missing. Asks first on a metered connection:
     * 708 MB is not something to spend silently.
     */
    private suspend fun ensureModelsFor(
        stages: Set<Stage>,
        entry: ActivityEntry,
        isStopped: () -> Boolean = { false },
        /** The run's effective choices; its models are Settings'. */
        run: EffectiveRun? = null,
    ): Boolean {
        // A banner download already fetching these files finishes first: two
        // transfers of one graph would fight over the same temporary file.
        downloadJob?.join()
        if (isStopped()) return false
        val wanted = StageModels.filesFor(
            stages,
            run?.detectorModel ?: _settings.value.detectorModel,
            run?.ocrModel ?: _settings.value.ocrModel,
            run?.inpaintModel ?: _settings.value.inpaintModel,
            run?.maskModel ?: _settings.value.maskModel,
            _settings.value.bubbleModel,
            _settings.value.autoFitToBubble,
        )
        val needed = ModelLibrary.entriesNamed(wanted).filter { ModelLibrary.fileFor(it.file) == null }
        if (needed.isEmpty()) return true
        if (isStopped()) return false
        if (metered() && !meteredApproved) {
            promptStartsDownload = false
            promptGate = CompletableDeferred()
            _state.value = _state.value.copy(modelPrompt = true)
            val approved = promptGate?.await() ?: false
            promptGate = null
            if (!approved) {
                _state.value = _state.value.copy(
                    error = Notice("The models are not downloaded yet. Approve the download to run this stage."),
                )
                return false
            }
        }
        val app = getApplication<Application>()
        updateActivity(entry.id) { it.copy(title = "Downloading **${literalText(needed.first().label)}** model", progress = 0f) }
        // The project page's banner reads as "these are missing" and must not
        // stand there while this transfer fetches exactly those files: the
        // activity strip is the progress UI.
        _state.update { it.copy(modelFetching = true) }
        val ok = try {
            withContext(Dispatchers.IO) {
                ModelLibrary.ensureAll(app, needed, { cancelled || isStopped() }) { label, fraction ->
                    updateActivity(entry.id) { it.copy(title = "Downloading **${literalText(label)}** model", progress = fraction) }
                    notifyProgress("Lemon MTL · $label", "${(fraction * 100).toInt()}%", (fraction * 100).toInt())
                }
            }
        } finally {
            _state.update { it.copy(modelFetching = false) }
            // A failed or cancelled transfer still saved what it finished.
            refreshModelState()
        }
        return ok
    }

    fun setScope(scope: Scope) {
        if (_state.value.scope == scope) return
        val project = _state.value.project
        if (project == null) {
            _state.value = _state.value.copy(scope = scope)
            return
        }
        if (isReadOnly(project.id)) {
            _state.value = _state.value.copy(scope = scope)
            return
        }
        // The scope belongs to the chapter and is saved with it; a new chapter
        // starts on Current page (1.218).
        val updated = project.copy(run = project.run.copy(scope = scope.name))
        _state.value = _state.value.copy(project = updated, scope = scope)
        scheduleSave(updated)
    }

    /**
     * The language pair, guidance and stage ticks a project will actually run
     * with, plus the app's stage models. One place, so the sheet, the model
     * check and the pipeline cannot disagree.
     */
    fun effectiveRun(project: Project): EffectiveRun {
        val s = _settings.value
        val profile = project.run.instructionsProfile
        // Only a cached text means the profile is known here. A file that exists
        // but could not be read keeps its cache from the last successful load;
        // a missing profile file is restored from the project's own literal
        // backup before this is asked (1.540).
        val profileText = if (profile.isBlank()) {
            null
        } else {
            synchronized(profileTexts) { profileTexts[profile] }
        }
        // The second profile is the same reference rule: a missing file is no
        // second text. A chapter following Settings is named by Settings' active
        // profile, so the second is compared with that name (1.332).
        val primaryNameForSecond = when {
            profile.isNotBlank() -> profile
            project.run.instructionsChosen -> ""
            else -> s.instructionProfile
        }
        val second = project.run.instructionsProfile2
        val secondNamed = second.isNotBlank() && second != primaryNameForSecond
        val secondCached = if (secondNamed) synchronized(profileTexts) { profileTexts[second] } else null
        val secondText = if (!secondNamed) {
            null
        } else {
            when {
                secondCached != null -> secondCached
                profileFailed(second) -> ""
                else -> null
            }
        }
        return project.effectiveRun(
            // An untouched chapter starts with every stage; the list's ticks
            // belong to the batch sheet only (1.217).
            defaultStages = UiState().stages,
            defaultDetectorModel = s.detectorModel,
            defaultOcrModel = s.ocrModel,
            defaultInpaintModel = s.inpaintModel,
            defaultMaskModel = s.maskModel,
            defaultSourceLanguage = s.sourceLanguage,
            defaultTargetLanguage = s.targetLanguage,
            defaultInstructions = s.instructions,
            profileInstructions = profileText,
            secondProfileInstructions = secondText,
        )
    }

    /** The language this project translates into; the row and the CSV show it. */
    fun setProjectLanguage(language: String) {
        val project = _state.value.project ?: return
        if (isReadOnly(project.id)) return
        // Compare against the choice, not the stored field: a scene that still
        // carries the old default shows Settings' language, and picking that
        // default must pin it rather than be dropped as "no change" (1.199).
        if (project.run.languagesChosen && project.targetLanguage == language) return
        val updated = project.copy(
            targetLanguage = language,
            // A pick is the project's own from here on, even when it happens to
            // be the old default (1.199).
            run = project.run.copy(languagesChosen = true),
        )
        _state.value = _state.value.copy(project = updated)
        scheduleSave(updated)
    }

    /** The chapter's source language; a blank field would follow Settings (1.193). */
    fun setProjectSourceLanguage(language: String) {
        val project = _state.value.project ?: return
        if (isReadOnly(project.id)) return
        if (project.run.languagesChosen && project.sourceLanguage == language) return
        val updated = project.copy(
            sourceLanguage = language,
            run = project.run.copy(languagesChosen = true),
        )
        _state.value = _state.value.copy(project = updated)
        scheduleSave(updated)
    }

    /**
     * Saves an edit of the chapter's primary guidance (1.411). The field edits
     * the profile its button names, never a new scene-only one:
     *
     * - a chapter following its own profile writes that profile's file and
     *   keeps its cached scene copy in step;
     * - a chapter following Settings writes Settings' active profile, exactly
     *   as Settings -> Translation does, and keeps following it;
     * - legacy or import-fallback own guidance is filed as a profile named
     *   after the project before the edit lands.
     */
    fun setProjectInstructions(text: String) {
        val project = _state.value.project ?: return
        val profile = project.run.instructionsProfile
        val editProfile = when {
            profile.isNotBlank() -> profile
            project.run.instructionsChosen -> ""
            else -> _settings.value.instructionProfile
        }
        if (editProfile.isNotBlank() &&
            blockLocked("editing the profile", profileLockKeys(setOf(editProfile)))
        ) {
            return
        }
        val known = profile.isNotBlank() && profileKnown(profile)
        when (project.run.guidanceSource(profileKnown = known)) {
            GuidanceSource.SETTINGS -> {
                if (blockReadOnly(project.id)) return
                val active = _settings.value.instructionProfile
                if (active.isNotBlank() && text != _settings.value.instructions) {
                    // The chapter follows Settings, so editing the field edits
                    // the same active profile file Settings -> Translation
                    // edits; updateSettings moves the shared cache for chapters
                    // that name this profile directly (1.411, 1.573).
                    updateSettings {
                        it.copy(
                            instructions = text,
                            instructionWords = it.instructionWords + (active to wordCount(text)),
                            instructionRevision = it.instructionRevision + 1,
                        )
                    }
                }
                // A reference to a deleted profile is cleared so the chapter
                // follows the edited Settings profile cleanly.
                if (project.run.instructionsProfile.isNotBlank() || project.run.instructionsChosen) {
                    val updated = project.copy(
                        run = project.run.copy(instructionsProfile = "", instructionsChosen = false),
                    )
                    _state.value = _state.value.copy(project = updated)
                    scheduleSave(updated)
                }
            }

            // The named profile's file is there (or was restored from its
            // backup on open); editing the field edits that profile.
            GuidanceSource.PROFILE -> {
                if (blockReadOnly(project.id)) return
                if (!projects.instructionProfileExists(profile)) {
                    reportProfileMissing()
                    return
                }
                val updated = project.copy(
                    instructions = text,
                    run = project.run.copy(
                        instructionsChosen = true,
                        instructionsProfile = profile,
                    ),
                )
                val previous = synchronized(profileTexts) { profileTexts[profile] }
                if (updated != project) {
                    _state.value = _state.value.copy(project = updated)
                    scheduleSave(updated)
                }
                // Always write the file on an explicit edit, even when the
                // scene happens to hold the same cached copy already (1.415).
                synchronized(profileTexts) { profileTexts[profile] = text }
                clearProfileFailure(profile)
                projectInstructionsJob = viewModelScope.launch {
                    val result = withContext(Dispatchers.IO) {
                        instructionWrites.withLock {
                            projects.writeInstructionsResult(profile, text, createIfMissing = false)
                        }
                    }
                    if (result != InstructionWrite.WRITTEN) {
                        synchronized(profileTexts) {
                            if (profileTexts[profile] == text) {
                                if (previous != null) profileTexts[profile] = previous
                                else profileTexts.remove(profile)
                            }
                        }
                        reportProfileWriteFailure(result)
                    }
                }
            }

            GuidanceSource.OWN, GuidanceSource.NONE -> {
                if (text == project.instructions) return
                if (blockReadOnly(project.id)) return
                projectInstructionsJob = viewModelScope.launch {
                    var writeResult: InstructionWrite? = null
                    val filed = withContext(Dispatchers.IO) {
                        instructionWrites.withLock {
                            val latest = projects.read(project.id) ?: return@withLock null
                            val ref = latest.run.instructionsProfile
                            val refKnown = ref.isNotBlank() && profileKnown(ref)
                            if (latest.run.guidanceSource(profileKnown = refKnown) == GuidanceSource.PROFILE) {
                                // A previous save already filed this chapter's
                                // own guidance; edit that profile now.
                                val wrote = projects.writeInstructionsResult(ref, text, createIfMissing = false)
                                if (wrote != InstructionWrite.WRITTEN) {
                                    writeResult = wrote
                                    return@withLock null
                                }
                                synchronized(profileTexts) { profileTexts[ref] = text }
                                clearProfileFailure(ref)
                                val updated = projects.updateScene(project.id) {
                                    it.copy(instructions = text)
                                } ?: return@withLock null
                                FiledGuidance(ref, updated, created = false)
                            } else {
                                val picked = fileOwnGuidance(latest.name, text)
                                if (picked == null) {
                                    writeResult = InstructionWrite.FAILED
                                    return@withLock null
                                }
                                val name = picked.name
                                val updated = projects.updateScene(project.id) {
                                    it.copy(
                                        instructions = text,
                                        run = it.run.copy(
                                            instructionsChosen = true,
                                            instructionsProfile = name,
                                        ),
                                    )
                                }
                                if (updated == null) {
                                    discardFiledProfile(picked, text)
                                    return@withLock null
                                }
                                FiledGuidance(name, updated, created = picked.created)
                            }
                        }
                    }
                    if (filed == null) {
                        val missing = writeResult == InstructionWrite.MISSING
                        if (missing) reportProfileMissing() else reportProfileSaveFailure()
                        return@launch
                    }
                    addInstructionProfileMeta(filed.name, text, bumpRevision = true)
                    _state.update { current ->
                        val open = current.project
                        if (open == null || open.id != project.id) return@update current
                        current.copy(
                            project = open.copy(
                                instructions = filed.project.instructions,
                                run = open.run.copy(
                                    instructionsChosen = true,
                                    instructionsProfile = filed.name,
                                ),
                            ),
                        )
                    }
                }
            }
        }
    }

    private data class FiledGuidance(
        val name: String,
        val project: Project,
        val created: Boolean,
    )

    /**
     * Files legacy or import-fallback `This project` guidance as a profile
     * named after the project whenever a file write has a chance to succeed
     * (1.412). A failed write leaves the scene's own guidance untouched so a
     * later open or reload retries; the numbered name keeps an existing
     * profile instead of replacing it.
     */
    private suspend fun adoptOwnGuidance(project: Project) {
        // Most projects follow Settings or their own profile; return before
        // reading the whole scene from disk for those (1.415).
        val openRef = project.run.instructionsProfile
        val openKnown = openRef.isNotBlank() && profileKnown(openRef)
        if (project.run.guidanceSource(openKnown) != GuidanceSource.OWN) return
        if (isReadOnly(project.id)) return
        val filed = withContext(Dispatchers.IO) {
            instructionWrites.withLock {
                val latest = projects.read(project.id) ?: return@withLock null
                val ref = latest.run.instructionsProfile
                val known = ref.isNotBlank() && profileKnown(ref)
                if (latest.run.guidanceSource(known) != GuidanceSource.OWN) {
                    return@withLock null
                }
                // An empty legacy own guidance has nothing to preserve; do not
                // turn it into a blank profile on every open (1.415).
                if (latest.instructions.isBlank()) return@withLock null
                // Reuse the project's own-named profile when it already holds the
                // same text, so a race or a shared profile cannot spam "(2)"
                // (1.573); otherwise create the next free numbered name.
                val picked = fileOwnGuidance(latest.name, latest.instructions)
                    ?: return@withLock null
                val name = picked.name
                var converted = false
                var createdFile = picked.created
                val updated = projects.updateScene(project.id) { current ->
                    val currentRef = current.run.instructionsProfile
                    val currentKnown = currentRef.isNotBlank() && profileKnown(currentRef)
                    if (current.run.guidanceSource(currentKnown) != GuidanceSource.OWN) {
                        current
                    } else {
                        converted = true
                        current.copy(
                            run = current.run.copy(
                                instructionsChosen = true,
                                instructionsProfile = name,
                            ),
                        )
                    }
                }
                if (updated == null || !converted) {
                    if (createdFile) discardFiledProfile(picked, latest.instructions)
                    return@withLock null
                }
                FiledGuidance(name, updated, created = createdFile)
            }
        }
        if (filed == null) return
        addInstructionProfileMeta(
            filed.name,
            filed.project.instructions,
            bumpRevision = true,
        )
        _state.update { current ->
            val open = current.project
            if (open == null || open.id != project.id) return@update current
            val openRef = open.run.instructionsProfile
            val openKnown = openRef.isNotBlank() && profileKnown(openRef)
            if (open.run.guidanceSource(openKnown) != GuidanceSource.OWN) return@update current
            current.copy(
                project = open.copy(
                    run = open.run.copy(
                        instructionsChosen = true,
                        instructionsProfile = filed.name,
                    ),
                ),
            )
        }
    }

    private fun targetProfileText(project: Project, name: String): String? {
        val cached = synchronized(profileTexts) { profileTexts[name] }
        return cached ?: if (profileFailed(name)) project.instructions else null
    }

    /**
     * Switches a chapter whose primary guidance is `This project` to [name].
     * Without [force] a failed Recycle bin copy stops at the switch-anyway
     * warning; with [force] the user accepted losing that guidance (1.413).
     */
    private fun switchOwnProjectProfile(
        project: Project,
        name: String,
        text: String,
        force: Boolean,
    ) {
        profileSwitchJob = viewModelScope.launch {
            var needsWarning = false
            val switched = withContext(Dispatchers.IO) {
                instructionWrites.withLock {
                    val latest = projects.read(project.id) ?: return@withLock false
                    val latestRef = latest.run.instructionsProfile
                    val latestKnown = latestRef.isNotBlank() && profileKnown(latestRef)
                    if (latest.run.guidanceSource(latestKnown) == GuidanceSource.OWN &&
                        latest.instructions.isNotBlank()
                    ) {
                        if (!projects.trashInstructionsText(latest.name, latest.instructions) &&
                            !force
                        ) {
                            needsWarning = true
                            return@withLock false
                        }
                    }
                    projects.updateScene(project.id) { current ->
                        val secondaryCleared = current.run.instructionsProfile2 == name
                        current.copy(
                            instructions = text,
                            run = current.run.copy(
                                instructionsChosen = true,
                                instructionsProfile = name,
                                // A second slot naming the same file is the
                                // same profile, not a pair: picking it as
                                // the primary leaves one (1.329). Clearing it
                                // here also opts out of auto-select (1.579).
                                instructionsProfile2 = if (secondaryCleared) "" else current.run.instructionsProfile2,
                                autoSecondaryDeclined = if (secondaryCleared) true else current.run.autoSecondaryDeclined,
                            ),
                        )
                    } != null
                }
            }
            if (!switched) {
                if (needsWarning) {
                    _state.update { it.copy(switchProfilePrompt = name) }
                } else {
                    _state.value = _state.value.copy(
                        error = Notice("Could not save the profile. Check that phone storage is writable and try again."),
                    )
                }
                return@launch
            }
            _state.update { current ->
                val open = current.project
                if (open == null || open.id != project.id) {
                    return@update current.copy(switchProfilePrompt = null)
                }
                current.copy(
                    switchProfilePrompt = null,
                    project = open.copy(
                        instructions = text,
                        run = open.run.copy(
                            instructionsChosen = true,
                            instructionsProfile = name,
                            instructionsProfile2 = if (open.run.instructionsProfile2 == name) {
                                ""
                            } else {
                                open.run.instructionsProfile2
                            },
                            autoSecondaryDeclined = open.run.autoSecondaryDeclined ||
                                open.run.instructionsProfile2 == name,
                        ),
                    ),
                )
            }
            refreshInstructionTrash()
        }
    }

    /** Closes the switch-anyway warning without changing the chapter. */
    fun dismissSwitchProfilePrompt() {
        if (_state.value.switchProfilePrompt != null) {
            _state.update { it.copy(switchProfilePrompt = null) }
        }
    }

    /** Accepts losing `This project` guidance after its Recycle bin copy failed (1.413). */
    fun confirmSwitchProfilePrompt() {
        val name = _state.value.switchProfilePrompt ?: return
        _state.update { it.copy(switchProfilePrompt = null) }
        val project = _state.value.project ?: return
        if (blockReadOnly(project.id)) return
        if (name.isBlank()) {
            switchOwnProjectProfile(project, "", "", force = true)
            return
        }
        val text = targetProfileText(project, name)
        if (text == null) {
            _state.value = _state.value.copy(
                error = Notice("That instructions profile is no longer available."),
            )
            return
        }
        switchOwnProjectProfile(project, name, text, force = true)
    }

    /**
     * The sheet's profile switch applies to the open project (1.189): the
     * chapter takes that profile's text and records which profile it came from,
     * so the switch is a choice about this chapter rather than about the app.
     * Settings keeps its own switch, [selectInstructionProfile].
     */
    fun selectProjectInstructionProfile(name: String) {
        val project = _state.value.project ?: return
        if (blockReadOnly(project.id)) return
        if (name.isBlank()) {
            // `None` (1.573): clear the primary profile and its guidance while
            // keeping a secondary profile. Switching away from unfiled own text
            // goes through the same Recycle-bin warning as picking a profile.
            val ref = project.run.instructionsProfile
            val known = ref.isNotBlank() && profileKnown(ref)
            if (project.run.guidanceSource(known) == GuidanceSource.OWN) {
                if (project.instructions.isBlank()) return
                switchOwnProjectProfile(project, "", "", force = false)
                return
            }
            if (ref.isBlank() && project.run.instructionsChosen && project.instructions.isBlank()) return
            val updated = project.copy(
                instructions = "",
                run = project.run.copy(
                    instructionsChosen = true,
                    instructionsProfile = "",
                ),
            )
            if (updated == project) return
            _state.value = _state.value.copy(project = updated)
            scheduleSave(updated)
            return
        }
        val text = targetProfileText(project, name) ?: return
        val ref = project.run.instructionsProfile
        val known = ref.isNotBlank() && profileKnown(ref)
        if (project.run.guidanceSource(known) == GuidanceSource.OWN && project.instructions.isNotBlank()) {
            // Switching away from `This project` keeps that text: it is filed
            // in `Trash/Instructions/` under the project's name first, so the
            // Recycle bin restores it and nothing is lost (1.412). A failed
            // copy asks before switching without it (1.413). A `None` primary
            // is OWN with blank text and takes the direct path below (1.574).
            switchOwnProjectProfile(project, name, text, force = false)
            return
        }
        val secondaryCleared = project.run.instructionsProfile2 == name
        val updated = project.copy(
            instructions = text,
            run = project.run.copy(
                instructionsChosen = true,
                instructionsProfile = name,
                // A second slot naming the same file is the same profile, not a
                // pair: picking it as the primary leaves one (1.329).
                instructionsProfile2 = if (secondaryCleared) "" else project.run.instructionsProfile2,
                // Clearing the secondary by hand opts out of auto-select (1.579).
                autoSecondaryDeclined = if (secondaryCleared) true else project.run.autoSecondaryDeclined,
            ),
        )
        if (updated == project) return
        _state.value = _state.value.copy(project = updated)
        scheduleSave(updated)
    }

    /**
     * The sheet's second profile (1.329). It is a reference, not a copy: the
     * text is read when the run, the `.csv` export or the zip needs it, so an
     * edit to either file is what the next send carries.
     *
     * Naming the profile the primary already shows clears the slot, which is
     * how a chapter goes back to one profile without touching its text. The
     * primary's name is the one its button shows: its own profile, Settings'
     * when it follows Settings, and none when the text lives in the scene.
     */
    fun selectProjectInstructionProfile2(name: String) {
        val project = _state.value.project ?: return
        if (blockReadOnly(project.id)) return
        val primary = project.run.instructionsProfile
        val known = primary.isNotBlank() && profileKnown(primary)
        val primaryName = when (project.run.guidanceSource(known)) {
            GuidanceSource.PROFILE -> primary
            GuidanceSource.SETTINGS -> _settings.value.instructionProfile
            GuidanceSource.OWN -> ""
            GuidanceSource.NONE -> ""
        }
        val next = if (name.isBlank() || name == primaryName) "" else name
        if (next.isNotEmpty() && !profileKnown(next)) return
        if (next == project.run.instructionsProfile2) return
        val updated = project.copy(
            run = project.run.copy(
                instructionsProfile2 = next,
                // Clearing the slot is a manual opt-out; picking one is not.
                autoSecondaryDeclined = next.isBlank(),
            ),
        )
        _state.value = _state.value.copy(project = updated)
        scheduleSave(updated)
    }

    /**
     * The second field of the sheet's card (1.329) saves into the second
     * profile's file. The scene keeps no copy of it: the file is the one
     * source, so the field and every other chapter using that profile agree.
     */
    fun setProjectSecondInstructions(text: String) {
        val project = _state.value.project ?: return
        val name = project.run.instructionsProfile2
        if (name.isBlank()) return
        if (!profileKnown(name)) return
        if (blockLocked("editing the profile", profileLockKeys(setOf(name)))) return
        if (synchronized(profileTexts) { profileTexts[name] } == text) return
        if (blockReadOnly(project.id)) return
        if (!projects.instructionProfileExists(name)) {
            reportProfileMissing()
            return
        }
        val previous = synchronized(profileTexts) { profileTexts[name] }
        synchronized(profileTexts) { profileTexts[name] = text }
        clearProfileFailure(name)
        secondInstructionsJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                instructionWrites.withLock {
                    projects.writeInstructionsResult(name, text, createIfMissing = false)
                }
            }
            if (result != InstructionWrite.WRITTEN) {
                synchronized(profileTexts) {
                    if (profileTexts[name] == text) {
                        if (previous != null) profileTexts[name] = previous
                        else profileTexts.remove(name)
                    }
                }
                reportProfileWriteFailure(result)
            }
        }
    }

    /**
     * "+ New profile" inside the sheet (1.194): a blank profile named by the
     * user (numbered when taken) is created and equipped in the slot whose
     * window asked for it (1.334).
     *
     * A secondary-slot profile is added beside the primary: its text, its own
     * guidance and its profile are untouched. A primary-slot profile replaces
     * the primary and keeps the secondary. Guidance the chapter typed itself is
     * filed first only when the primary is the slot being replaced, so a
     * secondary slot never touches it, and a failed file leaves everything as
     * it was (1.243).
     */
    fun newProjectInstructionProfile(name: String, secondary: Boolean = false) {
        val project = _state.value.project
        if (project == null) {
            newInstructionProfile(name)
            return
        }
        if (blockReadOnly(project.id)) return
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val created = withContext(Dispatchers.IO) {
                // The primary's own text is filed before a blank profile
                // replaces it; a secondary slot has nothing to file. Filing
                // keeps the second slot: this chapter is local, so the name it
                // already has is valid (1.339).
                if (!secondary) {
                    val ref = project.run.instructionsProfile
                    val known = ref.isNotBlank() && profileKnown(ref)
                    if (project.run.guidanceSource(profileKnown = known) == GuidanceSource.OWN) {
                        fileImportedGuidance(project, clearSecond = false)
                            ?: return@withContext null
                    }
                }
                val unique = projects.uniqueProfileName(clean)
                if (!projects.writeInstructions(unique, "")) return@withContext null
                synchronized(profileTexts) { profileTexts[unique] = "" }
                // The scene may have gained a page while the profile file was
                // written, so the run choices are applied to the project as it
                // stands on disk rather than to the snapshot this call started
                // with (1.339).
                val updated = projects.updateScene(project.id) { latest ->
                    if (secondary) {
                        // Only the second slot moves; the primary keeps its
                        // text, its own guidance and its name (1.334).
                        latest.copy(
                            run = latest.run.copy(
                                instructionsProfile2 = unique,
                                autoSecondaryDeclined = false,
                            ),
                        )
                    } else {
                        latest.copy(
                            instructions = "",
                            run = latest.run.copy(
                                instructionsChosen = true,
                                instructionsProfile = unique,
                                // The second slot is kept, not cleared (1.334).
                                instructionsProfile2 = latest.run.instructionsProfile2,
                            ),
                        )
                    }
                }
                if (updated == null) {
                    // The scene write failed; the new blank file is unreferenced.
                    projects.discardInstructionProfile(unique)
                    synchronized(profileTexts) {
                        if (profileTexts[unique] == "") profileTexts.remove(unique)
                    }
                    return@withContext null
                }
                unique
            }
            if (created == null) {
                _state.value = _state.value.copy(error = Notice("Could not save the profile. Check that phone storage is writable and try again."))
                return@launch
            }
            val unique = created
            noteUntitledProfile(unique)
            addInstructionProfileMeta(unique, "")
            // The disk scene was current when it was read, but this view model
            // may hold a page the run merged just after that: change only the
            // run choices here, so the state keeps it (1.340).
            _state.update { current ->
                val open = current.project
                if (open == null || open.id != project.id) return@update current
                val next = if (secondary) {
                    open.copy(
                        run = open.run.copy(
                            instructionsProfile2 = unique,
                            autoSecondaryDeclined = false,
                        ),
                    )
                } else {
                    open.copy(
                        instructions = "",
                        run = open.run.copy(
                            instructionsChosen = true,
                            instructionsProfile = unique,
                            instructionsProfile2 = open.run.instructionsProfile2,
                        ),
                    )
                }
                current.copy(project = next)
            }
        }
    }

    fun toggleStage(stage: Stage) {
        val project = _state.value.project
        if (project != null && isReadOnly(project.id)) return
        val stages = _state.value.stages.toMutableSet()
        if (!stages.add(stage)) {
            // The last stage can be unticked too: Run then dims, and the run
            // commands refuse with "Select at least one stage first."
            stages.remove(stage)
        }
        val next = stages.sortedBy { it.ordinal }.toSet()
        if (project == null) {
            // The batch sheet's ticks are only that sheet's, remembered so the
            // next batch starts from them (1.212). A chapter that never ticked
            // its own follows this set until it does.
            _state.value = _state.value.copy(stages = next)
            settings.runStages = next
            return
        }
        // The open chapter keeps its own ticks on this phone, and nowhere else:
        // the project zip leaves them out (1.212).
        val updated = project.copy(
            run = project.run.copy(
                stages = next.map { it.name },
                stagesChosen = true,
            ),
        )
        _state.value = _state.value.copy(project = updated, stages = next)
        scheduleSave(updated)
    }

    fun selectText(layerId: String?, additive: Boolean = false) {
        val before = _state.value.selectedTexts
        val selected = if (additive) before.toMutableSet() else mutableSetOf<String>()
        if (layerId != null) {
            if (additive && layerId in selected) selected.remove(layerId) else selected.add(layerId)
        }
        if (selected == before) return
        changeSelection(selected, before)
    }

    /** Replaces the text selection with [ids]. */
    fun selectTexts(ids: Set<String>) {
        val before = _state.value.selectedTexts
        if (ids == before) return
        changeSelection(ids, before)
    }

    /** The selection a layer drag started from, so the gesture is one undo step. */
    private var textSelectionDragBefore: Set<String>? = null

    /**
     * A drag-select over the layer list starts: one undo entry for the whole
     * gesture. Updating the selection row by row through [changeSelection]
     * would record one step and crop one box per row.
     */
    fun beginTextSelectionUndo() {
        val project = _state.value.project
        textSelectionDragBefore = null
        if (project == null || isReadOnly(project.id)) return
        val before = _state.value.selectedTexts
        textSelectionDragBefore = before
        record(HistoryEntry(project, before.toList()))
    }

    /** Live layer selection while the drag runs: no undo entry, no crop. */
    fun setTextSelection(ids: Set<String>) {
        if (_state.value.selectedTexts == ids) return
        _state.value = _state.value.copy(selectedTexts = ids)
    }

    /** The drag ended: crop the boxes it left, once, the way a tap does. */
    fun endTextSelectionDrag() {
        val before = textSelectionDragBefore ?: return
        textSelectionDragBefore = null
        val project = _state.value.project ?: return
        if (isReadOnly(project.id)) return
        val leaving = before - _state.value.selectedTexts
        if (leaving.isEmpty()) return
        val page = _state.value.page ?: return
        val cropped = TextFit.tighten(
            getApplication(),
            page,
            leaving,
            settings.fonts(),
            settings.textDefaults(),
        )
        if (cropped === page) return
        val tightened = project.copy(
            pages = project.pages.map { if (it.id == page.id) cropped else it },
        )
        _state.value = _state.value.copy(project = tightened)
        scheduleSave(tightened)
    }

    /**
     * Puts a selection back without recording an undo step or cropping a box.
     * A double tap on an unselected box zooms and restores the selection the
     * first tap replaced; that gesture is not an edit.
     */
    fun restoreSelection(ids: Set<String>) {
        if (_state.value.selectedTexts == ids) return
        _state.value = _state.value.copy(selectedTexts = ids)
    }

    fun clearSelection() {
        selectText(null)
    }

    /**
     * Moves the selection, cutting each box that leaves it down to its text.
     *
     * A detection box and a balloon both leave a lot of empty frame around the
     * lettering; once the box is deselected that space is only in the way, so
     * it is trimmed. [TextFit.tighten] keeps the alignment edge and the drawn
     * size, so the text itself does not move or change; a box whose text is
     * blank, fixed or turned is left as it is.
     *
     * Selection and crop are one undo step: undoing a tap that deselected also
     * puts the old frame back.
     */
    private fun changeSelection(next: Set<String>, before: Set<String>) {
        val project = _state.value.project
        if (project == null) {
            _state.value = _state.value.copy(selectedTexts = next)
            return
        }
        // Selecting is a view action, but leaving a box normally crops it to
        // its text, which is a write. The background run owns the pages, so a
        // read-only project keeps the selection without the crop.
        if (isReadOnly(project.id)) {
            _state.value = _state.value.copy(selectedTexts = next)
            return
        }
        // Selection is part of the undo timeline: a tap on the canvas that
        // deselects is easy to do by accident, and undo should bring it back.
        record(HistoryEntry(project, before.toList()))
        val leaving = before - next
        val page = _state.value.page
        val tight = if (leaving.isEmpty() || page == null) {
            project
        } else {
            val app = getApplication<Application>()
            val cropped = TextFit.tighten(
                app,
                page,
                leaving,
                settings.fonts(),
                settings.textDefaults(),
            )
            if (cropped == page) {
                project
            } else {
                project.copy(pages = project.pages.map { if (it.id == page.id) cropped else it })
            }
        }
        _state.value = _state.value.copy(project = tight, selectedTexts = next)
        syncHistory()
        if (tight !== project) scheduleSave(tight)
    }

    /**
     * Cuts a box down to the text it shows, after its translation was put in.
     *
     * The inline editor closes when the user is done typing; the box it was
     * zoomed into should then be the text's own size, not the roomy detection
     * frame. This is the same crop a deselect does, as its own undo step, and
     * it does nothing when the box is already tight.
     */
    fun tightenTextOnPage(pageId: String, ids: Set<String>) {
        if (ids.isEmpty()) return
        val page = _state.value.project?.pages?.firstOrNull { it.id == pageId } ?: return
        val app = getApplication<Application>()
        val cropped = TextFit.tighten(
            app,
            page,
            ids,
            settings.fonts(),
            settings.textDefaults(),
        )
        if (cropped == page) return
        mutatePage(pageId) { cropped }
    }

    /** Ticks every page in the rail; when all are ticked, clears them. */
    fun toggleAllPageSelection() {
        val pages = _state.value.project?.pages.orEmpty()
        if (pages.isEmpty()) return
        val all = pages.mapTo(HashSet()) { it.id }
        val next = if (_state.value.selectedPages.containsAll(all)) emptySet() else all
        updatePageSelection(next)
    }

    // ---- editing ----------------------------------------------------------

    fun addTextLayer(box: Box) {
        val page = _state.value.page ?: return
        val layer = TextLayer(
            id = newId("tx"),
            box = box,
            // The app's default style decides the face, colour and border;
            // favourites only affect glyph fallback.
            typography = Typography().withDefaults(settings.textDefaults()),
            role = TextRole.FREE_TEXT,
            // A box the user drew is the frame they drew. Only detected balloon
            // text is fitted to its balloon.
            autoFrame = false,
        )
        mutatePage(page.id) { it.copy(text = it.text + layer) }
        _state.value = _state.value.copy(selectedTexts = setOf(layer.id))
        ensurePageFonts()
    }

    /**
     * Copies the named text boxes and pastes them immediately, 32 page pixels
     * up and left of where each is drawn, selecting the pasted copies in one
     * undo step (1.423). Source text, translation, style, rotation, opacity and
     * pinned lines come with each copy.
     */
    fun duplicateLayers(ids: Set<String>) {
        if (ids.isEmpty()) return
        val project = _state.value.project ?: return
        if (blockReadOnly(project.id)) return
        val page = _state.value.page ?: return
        val (updated, pasted) = LayerEdits.duplicate(
            page,
            ids,
            -COPY_PASTE_OFFSET,
            -COPY_PASTE_OFFSET,
        )
        if (pasted.isEmpty()) return
        mutatePage(page.id) { updated }
        _state.value = _state.value.copy(selectedTexts = pasted.toSet())
        ensurePageFonts()
    }

    /** Drag: moves a layer by page pixels; the frame is pinned so it stays moved. */
    fun moveLayerBox(layerId: String, dx: Float, dy: Float, commit: Boolean = true) {
        mutateActivePage(live = !commit) { LayerEdits.move(it, layerId, dx, dy) }
        if (commit) saveNow()
    }

    /**
     * Moves every selected text box by the arrow step - the nudge arrows in the
     * page bar. One undo entry per tap, and the boxes keep the frame they land
     * on (`autoFrame = false`), so a nudge is an edit like a drag.
     */
    fun nudgeSelection(dx: Float, dy: Float) = nudge(dx, dy, record = true)

    /**
     * One more step of a held arrow (1.200). The whole hold is one undo entry,
     * so the first step records and these do not; the debounced save writes the
     * last position once, not twenty scenes.
     */
    fun nudgeSelectionHeld(dx: Float, dy: Float) = nudge(dx, dy, record = false)

    private fun nudge(dx: Float, dy: Float, record: Boolean) {
        // A hidden layer is not on the page: it cannot be moved by an arrow
        // either, even if Properties ticks it (1.289).
        if (_state.value.hideAllLayers) return
        val project = _state.value.project ?: return
        val page = _state.value.page ?: return
        val ids = _state.value.selectedTexts
        if (ids.isEmpty()) return
        if (blockReadOnly(project.id)) return
        val step = _settings.value.arrowStep.toFloat()
        val x = dx * step
        val y = dy * step
        if (x == 0f && y == 0f) return
        mutateActivePage(live = !record) { current ->
            ids.fold(current) { moved, id -> LayerEdits.move(moved, id, x, y) }
        }
    }

    /**
     * Turns every selected box by [delta] degrees - the rotate arrows beside
     * the nudge arrows, with the same one-undo-entry-per-tap rule. The angle
     * wraps at a full turn (`Rotation.normalize`), and the box keeps its frame:
     * only the angle changes, exactly like the grip.
     */
    fun rotateSelection(delta: Float) = rotate(delta, record = true)

    /**
     * One more step of a pressed rotate arrow (1.202): the press is one undo
     * entry, so the first step records and these do not, and the debounced save
     * writes the last angle.
     */
    fun rotateSelectionHeld(delta: Float) = rotate(delta, record = false)

    private fun rotate(delta: Float, record: Boolean) {
        if (_state.value.hideAllLayers) return
        val project = _state.value.project ?: return
        val page = _state.value.page ?: return
        val ids = _state.value.selectedTexts
        if (ids.isEmpty()) return
        if (blockReadOnly(project.id)) return
        if (delta == 0f) return
        mutateActivePage(live = !record) { current ->
            ids.fold(current) { turned, id ->
                val layer = turned.text.firstOrNull { it.id == id } ?: return@fold turned
                LayerEdits.rotate(turned, id, layer.angle + delta)
            }
        }
    }

    /**
     * Free rotation with 90° snap points, committed when the grip is released.
     *
     * The box is left exactly where it is: a turned layer lays its text out in
     * the largest frame that fits inside the box (see `PageRenderer`), so
     * growing the box to keep an exact size made it absurdly large at an angle.
     * The text keeps its size and the box keeps its footprint.
     */
    fun rotateLayer(layerId: String, angle: Float) {
        mutateActivePage { page -> LayerEdits.rotate(page, layerId, angle) }
        saveNow()
    }

    fun resetLayerAngle(layerId: String) = rotateLayer(layerId, 0f)

    /** Grip drag: sets the layer's frame outright. */
    fun resizeLayerBox(layerId: String, box: Box, commit: Boolean = true) {
        mutateActivePage(live = !commit) { page ->
            val resized = LayerEdits.resize(page, layerId, box)
            if (commit) {
                // A manual resize is the user asking the text to follow the new
                // frame, so drop any exact size and let auto-fit choose again.
                // This is the one thing a resize keeps: the font changes with
                // the box, whatever size the box had before.
                val auto = LayerEdits.typography(resized, setOf(layerId)) {
                    it.copy(autoFit = true, sizeOverride = 0f, minApplied = true)
                }
                val layer = auto.text.firstOrNull { it.id == layerId }
                if (layer == null) {
                    auto
                } else {
                    // The drag preview draws with the stored lines cleared and
                    // the fit snapped to a whole point. The release must start
                    // from that same state: reading the lines the layer still
                    // carries fits the old wrap into the new frame, and the text
                    // lands on another size and wrap as the finger lifts (1.248).
                    val natural = layer.copy(
                        breakText = "",
                        breakLines = emptyList(),
                        breakParagraphEnds = emptyList(),
                        breakVertical = false,
                        breakSize = 0f,
                    )
                    val page = auto.copy(
                        text = auto.text.map { if (it.id == layerId) natural else it },
                    )
                    val app = getApplication<Application>()
                    val fonts = settings.fonts()
                    val defaults = settings.textDefaults()
                    val snap = PageRenderer.snapFrame(
                        app,
                        page,
                        natural,
                        PageRenderer.frameFor(natural, page),
                        fonts,
                        defaults,
                    )
                    if (snap == null) {
                        page
                    } else {
                        val (target, snapped) = snap
                        val released = LayerEdits.resize(page, layerId, snapped)
                        // The lines the natural fit showed are kept, so a later
                        // size step or crop starts from what the finger saw.
                        // They are measured from the frame and the whole point
                        // the preview drew - the snapped frame at that size as an
                        // exact size - not from the unsnapped fit. That is the
                        // layout on screen mid-drag, so a long word keeps the
                        // hyphen the preview gave it instead of shrinking back
                        // to one word when the finger lifts (1.253).
                        val drawn = natural.copy(
                            box = snapped,
                            typography = natural.typography.copy(sizeOverride = target),
                        )
                        val lines = PageRenderer.linesFor(app, released, drawn, fonts, defaults)
                        LayerEdits.setBreakLines(
                            released,
                            layerId,
                            lines?.text ?: "",
                            lines?.lines ?: emptyList(),
                            lines?.vertical ?: false,
                            if (lines == null) 0f else target,
                            paragraphEnds = lines?.paragraphEnds ?: emptyList(),
                        )
                    }
                }
            } else {
                resized
            }
        }
        if (commit) saveNow()
    }

    /** Switches every text box in the open project to the default face, one undo step. */
    fun applyDefaultFontToProject() {
        val project = _state.value.project ?: return
        val count = project.pages.sumOf { it.text.size }
        if (count == 0) {
            _state.value = _state.value.copy(message = Notice("This project has no text boxes yet."))
            return
        }
        val font = settings.defaultFont
        rewriteTypography { it.copy(font = font) }
        ensureFont(font)
        _state.value = _state.value.copy(
            message = Notice("Applied **${literalText(FontCatalog.label(font))}** to ${pluralize(count, "text box", "text boxes")}"),
        )
    }

    /**
     * Applies the global minimum font size once to the whole project.
     *
     * The renderer has no floor. This action resizes the frames of boxes whose
     * text is below the minimum so their auto-fit text reaches it, and leaves
     * the layer on auto-fit; it does not store a permanent size. A box can grow
     * past the page rather than keep the text overflowing its own frame. Every
     * box it looks at is marked `minApplied`, so a later run will not raise a
     * size the user reduced by hand. One undo step.
     */
    fun applyMinSizeToProject() {
        val project = _state.value.project ?: return
        val floor = settings.minFontSize
        val boxes = project.pages.sumOf { it.text.size }
        if (boxes == 0) {
            _state.value = _state.value.copy(message = Notice("This project has no text boxes yet."))
            return
        }
        if (floor <= 0f) {
            _state.value = _state.value.copy(
                message = Notice("Set a minimum font size in **Settings → Fonts** first; 0 uses the built-in 9 px floor."),
            )
            return
        }
        val app = getApplication<Application>()
        val fonts = settings.fonts()
        val defaults = settings.textDefaults()
        val target = maxOf(floor, 9f)
        var raised = 0
        val pages = project.pages.map { page ->
            page.copy(
                text = page.text.map { layer ->
                    if (layer.translation.ifBlank { layer.source }.isBlank()) return@map layer
                    val actual = PageRenderer.fittedFontSize(app, page, layer, fonts, defaults)
                    if (actual >= target - 0.05f) {
                        return@map layer.copy(typography = layer.typography.copy(minApplied = true))
                    }
                    raised++
                    val box = TextFit.boxForSize(
                        app,
                        page,
                        layer,
                        maxOf(target, 10f),
                        fonts,
                        defaults,
                    )
                    val typography = layer.typography.copy(
                        autoFit = true,
                        sizeOverride = 0f,
                        minApplied = true,
                    )
                    if (box == null) {
                        layer.copy(typography = typography)
                    } else {
                        layer.copy(box = box, autoFrame = false, typography = typography)
                    }
                },
            )
        }
        if (raised == 0) {
            _state.value = _state.value.copy(
                message = Notice("Every text box is already at or above ${floor.toInt()} px."),
            )
            return
        }
        mutateProject { it.copy(pages = pages) }
        _state.value = _state.value.copy(
            message = Notice("Raised ${pluralize(raised, "text box", "text boxes")} to at least ${target.toInt()} px"),
        )
    }

    /**
     * Re-sizes every box inside a balloon to the current slider percentage.
     *
     * Detection already applies the slider right after the bubble detector, so
     * this action lets changing the percentage affect existing boxes without
     * re-running Detection. The slider and this action are disabled while
     * Auto-fit to bubble is off, and a direct call is a no-op too. The minimum
     * font size still wins for a box with text; a blank box simply takes the
     * scaled frame. Every fitted box is then trimmed back to its text
     * immediately (1.430), keeping its hidden bubble frame for the next Apply.
     * One undo step.
     */
    fun applyBubbleFitToProject() {
        if (!settings.autoFitToBubble) return
        val project = _state.value.project ?: return
        val percent = settings.bubbleFitPercent
        val pages = project.pages
        val hasBubbles = pages.any { page ->
            page.regions.any { it.kind == RegionKind.BUBBLE } || page.text.any { it.bubbleBox != null }
        }
        if (!hasBubbles) {
            _state.value = _state.value.copy(
                message = Notice("No bubbles in this project yet. Select a bubble detector in **Settings → Pipeline** and run **Detection** first."),
            )
            return
        }
        val app = getApplication<Application>()
        val fonts = settings.fonts()
        val defaults = settings.textDefaults()
        val candidates = pages.sumOf { BubbleFit.eligibleIds(it).size }
        if (candidates == 0) {
            _state.value = _state.value.copy(
                message = Notice("No text box in this project is inside a bubble."),
            )
            return
        }
        var fitted = 0
        val updated = pages.map { page ->
            val ids = BubbleFit.eligibleIds(page)
            if (ids.isEmpty()) return@map page
            val result = TextFit.applyBubbleFit(
                app,
                page,
                percent,
                settings.minFontSize,
                fonts,
                defaults,
            )
            // Apply sizes the boxes from their hidden bubble frame; trim them
            // back to their text immediately so it matches an unfocus.
            val trimmed = TextFit.tighten(
                app,
                result,
                ids,
                fonts,
                defaults,
            )
            if (trimmed != page) {
                fitted += trimmed.text.zip(page.text).count { (after, before) -> after != before }
            }
            trimmed
        }
        if (fitted == 0) {
            _state.value = _state.value.copy(
                message = Notice("Every text box inside a bubble is already fitted to ${percent.toInt()}%."),
            )
            return
        }
        mutateProject { it.copy(pages = updated) }
        _state.value = _state.value.copy(
            message = Notice("Fitted ${pluralize(fitted, "text box", "text boxes")} to " +
                "${percent.toInt()}% of the bubble size"),
        )
    }

    /** Gives every text box the default outline width, one undo step. */
    fun applyDefaultBorderToProject() {
        val project = _state.value.project ?: return
        val count = project.pages.sumOf { it.text.size }
        if (count == 0) {
            _state.value = _state.value.copy(message = Notice("This project has no text boxes yet."))
            return
        }
        val width = settings.defaultBorderWidth
        rewriteTypography { it.copy(strokeWidth = width) }
        _state.value = _state.value.copy(
            message = Notice("Applied a ${width} px outline to ${pluralize(count, "text box", "text boxes")}"),
        )
    }

    /** One `mutateProject` over every layer's typography, so one undo step. */
    private fun rewriteTypography(transform: (Typography) -> Typography) {
        val app = getApplication<Application>()
        val fonts = settings.fonts()
        val defaults = settings.textDefaults()
        mutateProject { current ->
            current.copy(
                pages = current.pages.map { page ->
                    val updated = page.copy(
                        text = page.text.map { layer ->
                            val next = layer.copy(typography = transform(layer.typography))
                            // A new face or writing direction re-wraps (1.237).
                            if (next.typography.font != layer.typography.font ||
                                next.typography.writingMode != layer.typography.writingMode
                            ) {
                                next.copy(
                                    breakText = "",
                                    breakLines = emptyList(),
                                    breakParagraphEnds = emptyList(),
                                    breakSize = 0f,
                                )
                            } else {
                                next
                            }
                        },
                    )
                    // A new face or a thicker outline can make exact sizes
                    // overflow; grow those boxes in the same undo step.
                    TextFit.ensureExactBoxes(app, updated, fonts, defaults)
                },
            )
        }
    }

    /**
     * Every file of [choice] that this install has, removed from the phone.
     *
     * A file another fully downloaded choice still names is kept: the PaddleOCR
     * tiers share a dictionary, and deleting one must not cost the other a
     * re-download.
     */
    fun deleteModel(choice: ModelChoice) {
        if (choice.files.isEmpty()) return
        if (pipelineBusy()) {
            // A session holds the graph open; deleting the file under it is
            // safe on Linux but the next open would fail, and a run failing on
            // a missing model is not a good way to find out.
            _state.value = _state.value.copy(message = Notice("A model cannot be deleted while a run is active. Run **Stop** first."))
            return
        }
        val installed = { other: ModelChoice ->
            other.files.isNotEmpty() && other.files.all { ModelLibrary.fileFor(it) != null }
        }
        val freed = ModelLibrary.deleteFiles(StageModels.filesToDelete(choice, installed))
        refreshModelState()
        _state.value = _state.value.copy(
            message = Notice(if (freed <= 0L) {
                "**${literalText(choice.name)}** is not downloaded."
            } else {
                "Deleted **${literalText(choice.name)}** · ${ModelLibrary.sizeLabel(freed)} freed"
            }),
        )
    }

    /** When the last typography edit was recorded, for keystroke coalescing. */
    private var lastTypographyUndo = 0L

    fun updateTypography(transform: (Typography) -> Typography) {
        val ids = _state.value.selectedTexts
        if (ids.isEmpty()) return
        // Typing a size commits once per digit; folding edits that arrive
        // within a second of each other into one undo step keeps a single
        // "undo" from peeling off one character.
        val now = System.currentTimeMillis()
        val coalesce = now - lastTypographyUndo < 900
        lastTypographyUndo = now
        val app = getApplication<Application>()
        val fonts = settings.fonts()
        val defaults = settings.textDefaults()
        mutateActivePage(live = coalesce) { page ->
            val updated = LayerEdits.typography(page, ids, transform)
            // A new face or writing direction re-wraps: the old lines belong
            // to the old one (1.237).
            val reflowed = updated.copy(
                text = updated.text.map { layer ->
                    val before = page.text.firstOrNull { it.id == layer.id }
                    if (before != null &&
                        (before.typography.font != layer.typography.font ||
                            before.typography.writingMode != layer.typography.writingMode)
                    ) {
                        layer.copy(
                            breakText = "",
                            breakLines = emptyList(),
                            breakParagraphEnds = emptyList(),
                            breakSize = 0f,
                        )
                    } else {
                        layer
                    }
                },
            )
            // A wider face or a writing-direction change can make an exact
            // size overflow; keep the no-overflow rule here too.
            TextFit.ensureExactBoxes(app, reflowed, fonts, defaults, ids)
        }
        ensurePageFonts()
    }

    /**
     * Sets the selected boxes' actual font size and resizes each box to fit it.
     *
     * 0 returns to auto-fit and leaves the frame alone. Above 0 the size is
     * exact: the frame is scaled up or down until the text at that size fits
     * it, so the box follows the font instead of the font overflowing the box.
     * The global minimum is not applied here - Settings -> Fonts has a one-time
     * action for that - and the engine's 9 px readability floor is the only
     * absolute minimum.
     */
    /** A size field took the keyboard: keep the selected box above it. */
    fun beginSizeEdit() {
        if (!_state.value.sizeEditing) _state.update { it.copy(sizeEditing = true) }
    }

    fun endSizeEdit() {
        if (_state.value.sizeEditing) _state.update { it.copy(sizeEditing = false) }
    }

    /**
     * The frame scaled so its auto-fit size becomes [target], without changing
     * the aspect the user drew. Scaling keeps the same line breaks; a fresh
     * fit search could land on a different wrap and change the text.
     */
    private fun fontBox(
        app: Application,
        page: Page,
        layer: TextLayer,
        target: Float,
        fonts: List<String>,
        defaults: TextDefaults,
        /** The lines the text is on now, which the step must keep (1.325). */
        lines: PageRenderer.LayerLines? = null,
    ): Box? {
        if (target <= 0f) return null
        val current = PageRenderer.fittedFontSize(app, page, layer, fonts, defaults)
        if (current <= 0f) return null
        val frame = PageRenderer.frameFor(layer, page)
        val ratio = target / current
        // Rebuild the outer frame from the scaled inner one. The safe zone for
        // glyph rounding lives in the renderer's layout (so it cannot
        // accumulate); the stored box is a pure proportional scale and a
        // 70 -> 30 round trip returns to the same shape.
        val scaled = PageRenderer.scaledFrame(
            frame,
            layer.typography.strokeWidth,
            ratio,
            _settings.value.fontSizePivot,
        )
        // An upright column box is left to the proportional scale: its "lines"
        // are columns and the frame's height is what holds them, so a measured
        // line width says nothing about it (1.325).
        if (lines == null || lines.lines.isEmpty() || lines.vertical) return scaled
        // Glyph advances do not scale by exactly the size ratio at every point,
        // so the line the step keeps can be a few pixels wider than the
        // proportionally scaled box. Grow the box to hold it rather than let the
        // wrap rule break a one-line box into two. Latin in a vertical box is
        // turned, so its lines run across the frame's height and that is the
        // side that grows (1.327).
        val width = PageRenderer.lineWidth(app, layer, lines.text, lines.lines, target, fonts)
        return PageRenderer.frameForInnerExtent(
            scaled,
            layer.typography.strokeWidth,
            width + 0.5f,
            alongHeight = lines.rotatedLatin,
            pivot = _settings.value.fontSizePivot,
        )
    }

    fun setFontSize(size: Float) {        val ids = _state.value.selectedTexts
        val page = _state.value.page ?: return
        if (ids.isEmpty()) return
        // A typed size is a whole point; 0 still means auto-fit.
        val requested = if (size > 0f) {
            kotlin.math.ceil(size).coerceIn(1f, 300f)
        } else {
            0f
        }
        // 1-8 cannot be drawn; the engine would clamp them to 9, so store the
        // size that is actually drawn.
        val exact = if (requested > 0f) maxOf(requested, 9f) else 0f
        val app = getApplication<Application>()
        val fonts = settings.fonts()
        val defaults = settings.textDefaults()
        val boxes = HashMap<String, Box>()
        // The lines the text is on now, kept across the size change (1.237).
        val breaks = HashMap<String, PageRenderer.LayerLines>()
        for (layer in page.text) {
            if (layer.id !in ids) continue
            PageRenderer.linesFor(app, page, layer, fonts, defaults)?.let { breaks[layer.id] = it }
            if (exact <= 0f) continue
            val current = PageRenderer.fittedFontSize(app, page, layer, fonts, defaults)
            if (kotlin.math.abs(exact - current) < 0.2f) continue
            fontBox(app, page, layer, exact, fonts, defaults, breaks[layer.id])
                ?.let { boxes[layer.id] = it }
        }
        val now = System.currentTimeMillis()
        val coalesce = now - lastTypographyUndo < 900
        lastTypographyUndo = now
        mutateActivePage(live = coalesce) { current ->
            current.copy(
                text = current.text.map { layer ->
                    if (layer.id !in ids) {
                        layer
                    } else {
                        val typography = layer.typography.copy(
                            autoFit = true,
                            sizeOverride = exact,
                            minApplied = true,
                        )
                        val lines = breaks[layer.id]
                        val box = boxes[layer.id]
                        if (box == null) {
                            layer.copy(
                                typography = typography,
                                breakText = lines?.text ?: "",
                                breakLines = lines?.lines ?: emptyList(),
                                breakParagraphEnds = lines?.paragraphEnds ?: emptyList(),
                                breakVertical = lines?.vertical ?: false,
                                breakSize = 0f,
                            )
                        } else {
                            layer.copy(
                                box = box,
                                autoFrame = false,
                                typography = typography,
                                breakText = lines?.text ?: "",
                                breakLines = lines?.lines ?: emptyList(),
                                breakParagraphEnds = lines?.paragraphEnds ?: emptyList(),
                                breakVertical = lines?.vertical ?: false,
                                breakSize = 0f,
                            )
                        }
                    }
                },
            )
        }
        ensurePageFonts()
    }

    /**
     * Steps every selected box from its own actual size, so 20 -> 24 and
     * 24 -> 28 rather than flattening both to the primary's next value. The
     * step buttons use this; a typed value still sets every box to the same
     * absolute size.
     */
    /**
     * Adds [delta] to every selected box's outline width, the repeat of the
     * border stepper: one press sets the primary's value, the held repeats move
     * each box from its own (1.305).
     */
    fun stepStrokeWidth(delta: Float) {
        if (_state.value.selectedTexts.isEmpty()) return
        // The press step is a setting; a caller may still pass an exact delta.
        val move = if (delta == 0f) _settings.value.borderWidthStep.toFloat() else delta
        updateTypography {
            it.copy(strokeWidth = (it.strokeWidth + move).coerceIn(0f, 32f))
        }
    }

    fun stepFontSize(direction: Int, step: Int = _settings.value.fontSizeStep) {
        val ids = _state.value.selectedTexts
        val page = _state.value.page ?: return
        if (ids.isEmpty()) return
        val app = getApplication<Application>()
        val fonts = settings.fonts()
        val defaults = settings.textDefaults()
        val sizes = HashMap<String, Float>()
        val boxes = HashMap<String, Box>()
        // The lines the text is on now, kept across the size change (1.237).
        val breaks = HashMap<String, PageRenderer.LayerLines>()
        for (layer in page.text) {
            if (layer.id !in ids) continue
            PageRenderer.linesFor(app, page, layer, fonts, defaults)?.let { breaks[layer.id] = it }
            val current = PageRenderer.fittedFontSize(app, page, layer, fonts, defaults)
            val next = if (direction > 0) {
                FontSteps.up(current, step)
            } else {
                FontSteps.down(current, step)
            }
            val exact = if (next > 0f) maxOf(next, 9f) else 0f
            sizes[layer.id] = exact
            if (exact > 0f && kotlin.math.abs(exact - current) >= 0.2f) {
                fontBox(app, page, layer, exact, fonts, defaults, breaks[layer.id])
                    ?.let { boxes[layer.id] = it }
            }
        }
        if (sizes.isEmpty()) return
        val now = System.currentTimeMillis()
        val coalesce = now - lastTypographyUndo < 900
        lastTypographyUndo = now
        mutateActivePage(live = coalesce) { currentPage ->
            currentPage.copy(
                text = currentPage.text.map { layer ->
                    val exact = sizes[layer.id] ?: return@map layer
                    val typography = layer.typography.copy(
                        autoFit = true,
                        sizeOverride = exact,
                        minApplied = true,
                    )
                    val lines = breaks[layer.id]
                    val box = boxes[layer.id]
                    if (box == null) {
                        layer.copy(
                            typography = typography,
                            breakText = lines?.text ?: "",
                            breakLines = lines?.lines ?: emptyList(),
                            breakParagraphEnds = lines?.paragraphEnds ?: emptyList(),
                            breakVertical = lines?.vertical ?: false,
                            breakSize = 0f,
                        )
                    } else {
                        layer.copy(
                            box = box,
                            autoFrame = false,
                            typography = typography,
                            breakText = lines?.text ?: "",
                            breakLines = lines?.lines ?: emptyList(),
                            breakParagraphEnds = lines?.paragraphEnds ?: emptyList(),
                            breakVertical = lines?.vertical ?: false,
                            breakSize = 0f,
                        )
                    }
                },
            )
        }
        ensurePageFonts()
    }

    /**
     * Checks every library face the open project uses: a cached face is
     * verified on IO without an activity entry, while a missing or corrupt one
     * downloads with one entry per face so the strip says what the network is
     * for. The canvas watches `FontProvider.revision`, so the page redraws in
     * the real face when the download lands; until then it draws the system
     * face.
     */
    private fun ensurePageFonts(project: Project? = _state.value.project) {
        if (project == null) return
        val used = HashSet<String>()
        for (page in project.pages) for (layer in page.text) used += layer.typography.font
        for (id in used) {
            if (FontLibrary.isLibrary(id) && !FontLibrary.isVerified(id)) ensureFont(id)
        }
    }

    /** Ids with a download running, so two paths cannot post two entries. */
    private val fontsInFlight = java.util.Collections.synchronizedSet(HashSet<String>())

    /**
     * Downloads one library face, showing `Downloading <name> <size>` in the
     * activity strip only when bytes are actually fetched. A cached face is
     * still verified by length and hash on IO, without a download entry.
     */
    fun ensureFont(id: String) {
        val font = FontLibrary.get(id) ?: return
        if (FontLibrary.isVerified(id)) return
        if (!fontsInFlight.add(id)) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            val size = FontLibrary.sizeLabel(font.bytes)
            var entry: ActivityEntry? = null
            try {
                val file = withContext(Dispatchers.IO) {
                    FontLibrary.ensure(
                        app,
                        id,
                        onProgress = { fraction ->
                            entry?.let { active ->
                                updateActivity(active.id) { it.copy(progress = fraction) }
                            }
                        },
                        onDownloadStart = {
                            if (entry == null) {
                                val started = ActivityEntry(
                                    newId("a"),
                                    "Downloading **${literalText(font.name)}**",
                                    size,
                                    stoppable = false,
                                )
                                entry = started
                                addActivity(started)
                            }
                        },
                    )
                }
                val active = entry
                if (file != null) {
                    if (active != null) {
                        FontProvider.forget(id)
                        updateActivity(active.id) { it.copy(title = "Downloaded **${literalText(font.name)}**") }
                        finishActivity(active.id, ActivityState.DONE, size)
                    }
                } else {
                    val failed = active ?: ActivityEntry(
                        newId("a"),
                        "Could not download **${literalText(font.name)}**",
                        size,
                        stoppable = false,
                    ).also {
                        entry = it
                        addActivity(it)
                    }
                    updateActivity(failed.id) { it.copy(title = "Could not download **${literalText(font.name)}**") }
                    finishActivity(failed.id, ActivityState.FAILED, size)
                    playChime()
                }
            } catch (error: Throwable) {
                // A failed transfer must not leave a Running line behind.
                if (error is kotlinx.coroutines.CancellationException) throw error
                val active = entry
                if (active != null) {
                    updateActivity(active.id) { it.copy(title = "Could not download **${literalText(font.name)}**") }
                    finishActivity(active.id, ActivityState.FAILED, size)
                } else {
                    val failed = ActivityEntry(
                        newId("a"),
                        "Could not download **${literalText(font.name)}**",
                        size,
                        stoppable = false,
                    )
                    entry = failed
                    addActivity(failed)
                    finishActivity(failed.id, ActivityState.FAILED, size)
                }
                playChime()
            } finally {
                fontsInFlight.remove(id)
                entry?.let { settleActivity(it.id) }
            }
        }
    }

    fun setSourceText(layerId: String, text: String) =
        mutateActivePage { LayerEdits.setSource(it, layerId, text) }

    fun setTranslation(layerId: String, text: String) =
        mutateActivePage { LayerEdits.setTranslation(it, layerId, text) }

    /**
     * Commits a translation to a named page. The inline canvas editor uses this
     * because the page can change while the editor is closing, and the text
     * still belongs to the page it was typed on.
     */
    fun setTranslationOnPage(pageId: String, layerId: String, text: String) {
        val page = _state.value.project?.pages?.firstOrNull { it.id == pageId } ?: return
        if (page.text.firstOrNull { it.id == layerId }?.translation == text) return
        val app = getApplication<Application>()
        val fonts = settings.fonts()
        val defaults = settings.textDefaults()
        mutatePage(pageId) { current ->
            val updated = LayerEdits.setTranslation(current, layerId, text)
            // A longer translation must grow the exact-size box, not spill out
            // of it.
            TextFit.ensureExactBoxes(app, updated, fonts, defaults, setOf(layerId))
        }
        saveNow()
    }

    fun toggleVisibility(layerId: String) =
        mutateActivePage { LayerEdits.toggleVisibility(it, layerId) }

    fun setLayersVisibility(ids: Set<String>, visible: Boolean) {
        if (ids.isEmpty()) return
        mutateActivePage { LayerEdits.setVisibility(it, ids, visible) }
    }

    /**
     * Deletes text boxes. With [withCleanup] a box also takes the cleanup areas
     * it was filled in with (1.200): the areas are recorded on the page and the
     * renderer stops drawing the fill there, in the same undo step, so the
     * artwork under the box comes back. The overlay image itself is never
     * touched (1.206) - rewriting a page-sized PNG was a decode and encode of
     * the whole page just to erase a rectangle.
     *
     * A held trash also clears the mask under the deleted boxes (1.342). The
     * mask is a file, not a rectangle list, so it is cleared on IO and the new
     * name is written in the same mutate as the delete; undo points at the
     * mask that was replaced.
     */
    fun deleteLayers(ids: Set<String>, withCleanup: Boolean = false) {
        if (ids.isEmpty()) return
        val project = _state.value.project ?: return
        if (blockReadOnly(project.id)) return
        val page = _state.value.page ?: return
        val cleanupBoxes = if (withCleanup) {
            CleanupAreas.forLayers(page.text, ids)
        } else {
            emptyList()
        }
        val areas = CleanupAreas.padded(cleanupBoxes)
        // The mask is a hole under the text, not just the fill: keep the
        // layer's current and source frames as well as the cleanup areas.
        val maskAreas = if (withCleanup) {
            val frames = page.text
                .filter { it.id in ids }
                .flatMap { layer -> listOfNotNull(layer.box, layer.maskBox) }
            CleanupAreas.padded((cleanupBoxes + frames).distinct())
        } else {
            emptyList()
        }
        if (withCleanup && maskAreas.isNotEmpty() && page.maskFile != null) {
            viewModelScope.launch {
                val maskFile = withContext(Dispatchers.IO) {
                    MaskPainter.eraseBoxes(projects, project.id, page, maskAreas)
                }
                // The mask write is IO: the chapter or the page may have gone
                // while it ran. Applying the delete to another project's page
                // with the same id would be worse than dropping this one.
                val open = _state.value.project
                if (open == null || open.id != project.id || open.pages.none { it.id == page.id }) {
                    return@launch
                }
                applyLayerDelete(page.id, ids, areas, maskFile)
                _state.value = _state.value.copy(selectedTexts = emptySet())
            }
            return
        }
        applyLayerDelete(page.id, ids, areas, null)
        _state.value = _state.value.copy(selectedTexts = emptySet())
    }

    /**
     * The delete itself, shared by the tap and the held trash: one mutate, so
     * the boxes, the cleanup rectangles and the mask name undo together.
     */
    private fun applyLayerDelete(
        pageId: String,
        ids: Set<String>,
        areas: List<Box>,
        maskFile: String?,
    ) {
        mutatePage(pageId) { current ->
            val deleted = LayerEdits.delete(current, ids)
            val cleared = if (areas.isEmpty() || current.cleanupFile == null) {
                deleted.cleanupCleared
            } else {
                (current.cleanupCleared + areas).distinct()
            }
            deleted.copy(
                cleanupCleared = cleared,
                maskFile = maskFile ?: deleted.maskFile,
            )
        }
    }

    fun setLayerOpacity(layerId: String, opacity: Float) {
        mutateActivePage { page ->
            page.copy(text = page.text.map { if (it.id == layerId) it.copy(opacity = opacity) else it })
        }
    }

    /** Layer list ordering: +1 raises the layer in the stack. */
    // ---- painting ---------------------------------------------------------

    fun paintStroke(boxes: List<Pair<Box, Float>>, erase: Boolean) {
        val project = _state.value.project ?: return
        val page = _state.value.page ?: return
        if (boxes.isEmpty()) return
        if (blockReadOnly(project.id)) return
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                StrokePainter.paint(projects, project.id, page, boxes, erase, _settings.value.brushColor)
            }
            // The eraser puts the artwork back, so it clears the mask under the
            // same stroke: a page that looks restored must not still hold a hole
            // for the next Inpainting (1.296). The paint brush is the inverse:
            // it paints the cleanup layer and marks the same area white in the
            // mask (1.541). Null from the eraser when the page has no mask.
            val mask = withContext(Dispatchers.IO) {
                if (erase) {
                    MaskPainter.erase(projects, project.id, page, boxes)
                } else {
                    MaskPainter.paint(projects, project.id, page, boxes)
                }
            }
            // The stroke belongs to the page it was drawn on. If the user has
            // turned the page (or left the project) while the overlay was
            // written, attaching it to whatever is active would hand it to the
            // wrong page.
            if (_state.value.project?.id == project.id) {
                mutatePage(page.id) {
                    it.copy(
                        cleanupFile = file,
                        cleanupCleared = emptyList(),
                        maskFile = mask ?: it.maskFile,
                    )
                }
                saveNow()
            } else {
                withContext(Dispatchers.IO) {
                    val stored = projects.read(project.id) ?: return@withContext
                    projects.save(
                        stored.copy(
                            pages = stored.pages.map {
                                if (it.id == page.id) {
                                    it.copy(
                                        cleanupFile = file,
                                        cleanupCleared = emptyList(),
                                        maskFile = mask ?: it.maskFile,
                                    )
                                } else {
                                    it
                                }
                            },
                        ),
                    )
                }
            }
        }
    }

    fun setBrushColor(color: Long) {
        // One shared history feeds the brush, fill and outline rows, so the
        // eyedropper's result is available in all of them.
        ColorHistory.remember(color)
        _settings.value = _settings.value.copy(brushColor = color)
        settings.brushColor = color
    }

    /** The size of the paint tool in hand; each keeps its own (1.343). */
    fun setBrushSize(size: Float) {
        when (_state.value.tool) {
            Tool.ERASER -> {
                _settings.value = _settings.value.copy(eraserSize = size)
                settings.eraserSize = size
            }
            Tool.REMOVE -> {
                _settings.value = _settings.value.copy(removeSize = size)
                settings.removeSize = size
            }
            else -> {
                _settings.value = _settings.value.copy(brushSize = size)
                settings.brushSize = size
            }
        }
    }

    fun pageFile(page: Page): java.io.File? {
        val project = _state.value.project ?: return null
        return projects.pageFile(project.id, page)
    }

    // ---- pipeline ---------------------------------------------------------

    fun run() = runWith(_state.value.stages, _state.value.scope)

    /** Runs one stage on its own, from its Run button in the processing sheet. */
    fun runStage(stage: Stage) {
        if (stage == Stage.DETECTION && _state.value.scope == Scope.SELECTED_TEXT) {
            _state.value = _state.value.copy(
                error = Notice("**Detection** needs a whole page; switch the scope from **Selected text box** to a page first."),
            )
            return
        }
        runWith(setOf(stage), _state.value.scope)
    }

    /**
     * The layer menu's Process (1.354): stages 2-5 - masking, inpainting, OCR
     * and translation - run on the held box. Detection is left out because the
     * box is already placed. The run is handed its scope and ids directly, so
     * the run settings' scope pill and the canvas selection stay as the user
     * left them (1.356).
     */
    fun processTexts(ids: Set<String>) {
        val project = _state.value.project ?: return
        if (blockReadOnly(project.id)) return
        val page = _state.value.page ?: return
        val target = ids.filterTo(HashSet()) { id -> page.text.any { it.id == id } }
        if (target.isEmpty()) return
        if (_state.value.running) {
            _state.value = _state.value.copy(error = Notice("A run or page job is already active; wait for it to finish."))
            return
        }
        runWith(
            requested = setOf(Stage.MASKING, Stage.INPAINTING, Stage.OCR, Stage.TRANSLATION),
            scope = Scope.SELECTED_TEXT,
            textIds = target,
        )
    }

    private fun runWith(
        requested: Set<Stage>,
        scope: Scope,
        /** The boxes a selected-text run covers; null means the state's selection. */
        textIds: Set<String>? = null,
    ) {
        // The guidance the run sends is the profile files, not the preference:
        // let a draft still on its debounce land and pick up a file edited
        // outside the app before the plan captures its text (1.235). The
        // chapter is the one on screen now; a project closed or swapped during
        // the read is not the one the sheet was opened for.
        val openProject = _state.value.project
        val projectId = openProject?.id
        // Capture the ids with the scope: a later selection change must not
        // retarget the run, and Process never writes them to the state.
        val ids = if (scope == Scope.SELECTED_TEXT) {
            textIds ?: _state.value.selectedTexts
        } else {
            null
        }
        viewModelScope.launch {
            if (openProject != null && !isReadOnly(openProject.id)) restoreProfilesFor(listOf(openProject))
            refreshGuidanceForRun()
            if (projectId != null && _state.value.project?.id == projectId) {
                val current = _state.value.project
                if (current != null &&
                    !isReadOnly(current.id) &&
                    _settings.value.autoSecondaryProfile &&
                    !current.run.autoSecondaryDeclined &&
                    current.run.instructionsProfile2.isBlank()
                ) {
                    val profiles = withContext(Dispatchers.IO) { profileNamesForAuto() }
                    val latest = _state.value.project
                    if (latest != null &&
                        latest.id == projectId &&
                        !isReadOnly(latest.id) &&
                        !latest.run.autoSecondaryDeclined &&
                        latest.run.instructionsProfile2.isBlank()
                    ) {
                        val match = matchingSecondaryProfile(
                            latest.name,
                            profiles,
                            latest.run.instructionsProfile,
                        )
                        if (match != null) {
                            // Update the live scene in memory and save it; do not
                            // replace the open project from disk, which could drop
                            // an edit still waiting on the save debounce (1.579).
                            val updated = latest.copy(
                                run = latest.run.copy(instructionsProfile2 = match),
                            )
                            _state.update { state ->
                                if (state.project?.id == updated.id) {
                                    state.copy(project = updated)
                                } else {
                                    state
                                }
                            }
                            // Save before the run starts, without a delayed
                            // write that could land after the first page save.
                            saveJob?.cancel()
                            writeProject(updated)
                        }
                    }
                }
            }
            if (projectId == null || _state.value.project?.id != projectId) return@launch
            runWithLoaded(requested, scope, ids)
        }
    }

    private fun runWithLoaded(requested: Set<Stage>, scope: Scope, textIds: Set<String>?) {
        val project = _state.value.project ?: return
        if (blockReadOnly(project.id)) return
        if (blockLocked("running it", lockKeys(listOf(project.id)))) return
        if (_state.value.running) return
        if (importing) {
            _state.value = _state.value.copy(error = Notice("An import is running; wait for it to finish."))
            return
        }
        if (exportJob?.isActive == true) {
            _state.value = _state.value.copy(error = Notice("An export is running; wait for it to finish."))
            return
        }
        if (requested.isEmpty()) {
            _state.value = _state.value.copy(error = Notice("Select at least one stage first."))
            return
        }
        // A textbox is already placed, so detection has nothing to do; the
        // page mask can still be re-masked for those boxes, so masking stays.
        if (scope == Scope.SELECTED_TEXT && textIds.isNullOrEmpty()) {
            _state.value = _state.value.copy(error = Notice("Select a text box on the canvas or in **Properties** first."))
            return
        }
        var stages = if (textIds != null) {
            requested - Stage.DETECTION
        } else {
            requested
        }
        if (stages.isEmpty()) {
            _state.value = _state.value.copy(
                error = Notice("A text box run skips **Detection**; select **Masking**, **Inpainting**, **OCR** or **Translation**."),
            )
            return
        }
        val pages = pagesForScope(project, scope, textIds)
        if (pages.isEmpty()) {
            _state.value = _state.value.copy(error = Notice("Tick at least one page first."))
            return
        }
        // A missing key is not a reason to refuse the run: do everything else
        // and say what was skipped.
        var note: String? = null
        // The provider chain is shared by the app; the run uses every ready step
        // in it, in order (a fallback can repeat a provider with another model).
        val readiness = translatorReadiness()
        val lacking = readiness.problem
        if (Stage.TRANSLATION in stages && readiness.usable.isEmpty()) {
            stages = stages - Stage.TRANSLATION
            note = "$lacking; **Translation** is skipped."
        }
        if (stages.isEmpty()) {
            _state.value = _state.value.copy(
                error = Notice("${lacking ?: "Translation is not ready"}. There is nothing to run. " +
                    "Set up the provider in **Settings → Provider** first."),
            )
            return
        }
        note?.let { _state.value = _state.value.copy(message = Notice(it)) }
        recordUndo()
        cancelled = false
        launchRun(
            listOf(
                RunPlan(
                    projectId = project.id,
                    projectName = project.name,
                    pageIds = pages.map { it.id },
                    textIds = textIds,
                    run = effectiveRun(project),
                    profileLocks = profileLocksFor(project),
                ),
            ),
            stages,
        )
    }

    // ---- runs -------------------------------------------------------------

    private fun sessionFor(projectId: String): RunSession? =
        synchronized(sessions) {
            sessions.lastOrNull { session ->
                session.plans.any {
                    it.projectId == projectId && it.projectId !in session.completedPlans
                }
            }
        }

    /**
     * True while a session is actually writing or waiting to write [projectId]:
     * running, queued behind another run, or paused in flight until it reaches
     * a gate. A paused session at its gate, or one restored from the run log,
     * holds no job and leaves the project editable (1.560). A plan whose turn
     * has finished no longer locks its project (1.561).
     */
    private fun liveRunLocked(projectId: String): Boolean = synchronized(sessions) {
        sessions.any { session ->
            !session.stopped &&
                session.job?.isActive == true &&
                !session.atGate &&
                session.plans.any {
                    it.projectId == projectId && it.projectId !in session.completedPlans
                }
        }
    }

    private fun titleFor(session: RunSession): String {
        val plans = session.plans
        if (plans.size == 1) {
            // A name in a row is quoted, like the result rows (1.275).
            return "Processing ${quoted(plans.first().projectName)}"
        }
        // A batch names the project it is working on now (1.536): the first
        // plan with a page left, or the last one when the run is finished.
        val current = plans.firstOrNull { plan ->
            plan.projectId !in session.completedPlans &&
                plan.pageIds.any { pageId ->
                    session.stages.any { session.key(plan.projectId, pageId, it) !in session.finished }
                }
        } ?: plans.last()
        return quoted(current.projectName)
    }

    /** The project list's Run: every ticked project, one after another. */
    fun runProjects(projectIds: Set<String>, stagesOverride: Set<Stage>? = null) {
        viewModelScope.launch {
            val selected = withContext(Dispatchers.IO) {
                val profiles = profileNamesForAuto()
                projects.list()
                    .filter { it.id in projectIds }
                    .map { applyAutoSecondaryProfile(it, profiles) }
            }
            restoreProfilesFor(selected)
            refreshGuidanceForRun()
            runProjectsLoaded(projectIds, stagesOverride)
        }
    }

    private fun runProjectsLoaded(projectIds: Set<String>, stagesOverride: Set<Stage>? = null) {
        if (projectIds.isEmpty()) {
            _state.value = _state.value.copy(error = Notice("Tick at least one project first."))
            return
        }
        if (blockReadOnly(*projectIds.toTypedArray())) return
        if (blockLocked("running them", lockKeys(projectIds))) return
        if (importing) {
            _state.value = _state.value.copy(error = Notice("An import is running; wait for it to finish."))
            return
        }
        if (exportJob?.isActive == true) {
            _state.value = _state.value.copy(error = Notice("An export is running; wait for it to finish."))
            return
        }
        val stages = validatedStages(stagesOverride ?: _state.value.stages) ?: return
        val plans = projects.list()
            .filter { it.id in projectIds }
            // A project-list batch runs in name order A -> Z, not in the
            // repository's creation order.
            .sortedBy { NaturalOrder.key(it.name) }
            .map {
                RunPlan(
                    projectId = it.id,
                    projectName = it.name,
                    pageIds = it.pages.map { page -> page.id },
                    run = effectiveRun(it),
                    profileLocks = profileLocksFor(it),
                )
            }
            .filter { it.pageIds.isNotEmpty() }
        if (plans.isEmpty()) {
            _state.value = _state.value.copy(error = Notice("The ticked projects have no pages. Import pages before running them."))
            return
        }
        launchRun(plans, stages, recordUndoOnRun = true)
    }

    /**
     * The missing-key rule for the project page's Run. The canvas Run applies
     * the same rule inline, with a message about the open project.
     */
    private fun validatedStages(requested: Set<Stage>): Set<Stage>? {
        if (requested.isEmpty()) {
            _state.value = _state.value.copy(error = Notice("Select at least one stage first."))
            return null
        }
        // The provider chain is shared by the app; every ready step in it takes
        // a turn when the earlier one fails.
        val readiness = translatorReadiness()
        val lacking = readiness.problem
        var stages = requested
        if (Stage.TRANSLATION in stages && readiness.usable.isEmpty()) {
            stages = stages - Stage.TRANSLATION
            if (stages.isEmpty()) {
                _state.value = _state.value.copy(
                    error = Notice("$lacking. There is nothing to run. Set up the provider in **Settings → Provider** first."),
                )
                return null
            }
            _state.value = _state.value.copy(message = Notice("$lacking; **Translation** is skipped."))
        }
        return stages
    }

    /**
     * Reads the guidance folder just before a run captures its plan, so the
     * run sends the file the user last edited - inside the app or outside it.
     * The text is a cache until now; the run is where it stops being one
     * (1.235).
     */
    private suspend fun refreshGuidanceForRun() {
        settleInstructionWrites()
        applyIfChanged(withContext(Dispatchers.IO) { loadInstructions() })
    }

    private fun launchRun(
        plans: List<RunPlan>,
        stages: Set<Stage>,
        /** A project-list batch run: each project records a pre-run undo entry as it starts. */
        recordUndoOnRun: Boolean = false,
    ) {
        if (BackgroundRuns.keepAlive) {
            _state.value = _state.value.copy(
                error = Notice("A background run is still finishing; wait for it to stop."),
            )
            return
        }
        // The run sheet's one-run value: while the box is checked, the armed
        // slider value (or the global one) is this run's, and a successful
        // fill unchecks the box and drops it.
        val oneRun = _settings.value.maskDilationOneRun
        val pending = _settings.value.maskDilationPending.takeIf { oneRun && it >= 0 }
        val session = RunSession(
            id = newId("run"),
            plans = plans,
            stages = stages,
            recordUndoOnRun = recordUndoOnRun,
            maskDilation = pending ?: _settings.value.maskDilation,
            oneRunDilation = oneRun,
        )
        synchronized(sessions) { sessions += session }
        persistRuns()
        val entry = ActivityEntry(
            session.id,
            titleFor(session),
            // Waiting for another run to reach a pause point: the strip says
            // In queue, exactly like the project row.
            state = if (activeSessionId != null) ActivityState.QUEUED else ActivityState.RUNNING,
            pausable = true,
            locks = sessionLockKeys(session),
        )
        addActivity(entry)
        publishRuns()
        session.job = BackgroundRuns.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                startWhenFree(session)
                if (session.stopped) return@launch
                execute(session, entry)
                finishSession(session, ActivityState.DONE)
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                finishSession(session, ActivityState.STOPPED)
                throw cancel
            } catch (error: Throwable) {
                lemon.mtl.ai.PipelineLog.line("run failed: ${error.message}")
                _state.value = _state.value.copy(
                    error = Notice(error.message ?: "The run stopped unexpectedly. Open **About → Logs** for details."),
                )
                finishSession(
                    session,
                    ActivityState.FAILED,
                    error.message ?: "The run stopped unexpectedly. Open **About → Logs** for details.",
                )
            }
        }
        // Start only once the Job is stored: startWhenFree publishes the run
        // state and must see a non-null job, or the bar reads Paused at once.
        session.job?.start()
    }

    /**
     * Waits until no other session is running, pausing it first. Only one run
     * touches the shared native engines at a time; a paused run waits at a
     * page boundary, not inside one.
     */
    private suspend fun startWhenFree(session: RunSession) {
        runGate.withLock {
            // Paused while it was queued: keep that. Taking the gate first
            // would pause the run that is going for a session that is not
            // starting yet.
            if (session.paused) {
                updateEntryState(session.id, ActivityState.PAUSED)
                publishRuns()
                return@withLock
            }
            pauseActive(session.id)
            if (session.stopped) return@withLock
            activeSessionId = session.id
            updateEntryState(session.id, ActivityState.RUNNING)
            publishRuns()
        }
    }

    /**
     * Asks the running session to stop at its next page and waits until it is
     * there (or gone). Called from the start/resume coroutines, never the UI.
     */
    private suspend fun pauseActive(exceptSessionId: String) {
        val active = activeSessionId?.let { id ->
            synchronized(sessions) { sessions.firstOrNull { it.id == id } }
        }
        if (active == null || active.id == exceptSessionId || active.job?.isActive != true) return
        // Only a run that was going is adopted into the queue. A run the user
        // paused stays theirs: marking it auto-paused here made it start again
        // on its own when this one ended (1.271).
        if (!active.paused) {
            active.paused = true
            active.autoPaused = true
            updateEntryState(active.id, ActivityState.PAUSED)
            publishRuns()
        }
        while (active.job?.isActive == true && !active.atGate) delay(50)
    }

    /**
     * The pause gate inside the pipeline: blocks between pages and before the
     * batched translation, so no native session is held while paused.
     */
    private suspend fun pausePoint(session: RunSession) {
        if (!session.paused) return
        session.atGate = true
        if (activeSessionId == session.id) activeSessionId = null
        updateEntryState(session.id, ActivityState.PAUSED)
        publishRuns()
        try {
            while (session.paused && !session.stopped) delay(150)
        } finally {
            session.atGate = false
        }
        if (!session.stopped) {
            activeSessionId = session.id
            updateEntryState(session.id, ActivityState.RUNNING)
            publishRuns()
        }
    }

    /**
     * Adds one undo entry holding [project]'s pre-run scene before a
     * project-list run writes its first page. An open project uses its live
     * stack; a closed project merges any session or disk history and writes
     * the snapshot, joining a pending history write first (1.449).
     */
    private suspend fun recordRunUndo(project: Project): Boolean {
        val id = project.id
        if (_state.value.project?.id == id) {
            history.record(HistoryEntry(project, _state.value.selectedTexts.toList()))
            historyDirty = true
            syncHistory()
            return true
        }
        val existing = sessionHistory[id]?.snapshot
            ?: runCatching { historyStore.read(project)?.snapshot }.getOrNull()
            ?: HistorySnapshot()
        val snapshot = existing.withUndo(HistoryEntry(project), PERSISTED_STEPS)
        val pending = historyWriteJob
        val saved = withContext(Dispatchers.IO) {
            pending?.join()
            runCatching { historyStore.write(project, snapshot) }.getOrDefault(false)
        }
        if (saved) {
            sessionHistory.remove(id)
        } else {
            PipelineLog.line("run: could not record undo history for ${project.name}")
        }
        return saved
    }

    private fun loadProject(projectId: String): Project? {
        val open = _state.value.project
        if (open?.id == projectId) return open
        return projects.list().firstOrNull { it.id == projectId }
    }

    private suspend fun execute(session: RunSession, entry: ActivityEntry) {
        val app = getApplication<Application>()
        // A run paused while it queued must not start its model download or its
        // first page: wait here, where the engines are untouched.
        if (session.paused) pausePoint(session)
        ProcessingService.start(
            app,
            "Lemon MTL · Processing",
            titleFor(session),
            pausable = true,
            stoppable = true,
        )
        pipeline.resetProviderFailover()
        val total = session.total.coerceAtLeast(1)
        // Count only pages this run planned: a run over the current page must not
        // be credited with the rest of the project's pages.
        var done = session.plans.sumOf { plan ->
            plan.pageIds.count { id ->
                session.stages.all { session.key(plan.projectId, id, it) in session.finished }
            }
        }
        for (plan in session.plans) {
            if (session.stopped) return
            val project = loadProject(plan.projectId) ?: continue
            // A run's pages are its plan's pages. Without this filter a
            // Current-page run processed the whole project: the project's
            // pages were filtered by "not finished" only, so the bar hit
            // 100 % on the first page and stayed there while pages outside
            // the plan were worked on.
            val stages = session.stages
            val remaining = project.pages.filter { page ->
                page.id in plan.pageIds &&
                    stages.any { session.key(plan.projectId, page.id, it) !in session.finished }
            }
            // A resumed page must not repeat a stage that already finished:
            // detection would replace the saved boxes, and OCR would clear the
            // translation it just read. Pass the remaining stages per page.
            val stagesForPage: (Page) -> Set<Stage> = { page ->
                stages.filterTo(HashSet()) {
                    session.key(plan.projectId, page.id, it) !in session.finished
                }
            }
            val pages = remaining
            if (pages.isEmpty()) {
                if (!session.stopped) completePlan(session, entry, plan)
                continue
            }
            session.activePlanId = plan.projectId
            publishRuns()
            // A batch row names the project it is working on from the moment
            // its turn begins, not only on the first progress callback (1.536).
            if (session.plans.size > 1 || session.recordUndoOnRun) {
                updateActivity(entry.id) { it.copy(title = quoted(plan.projectName)) }
            }
            // The run's models are fixed when its plans are built, so check
            // each plan's own files rather than only the current Settings.
            if (!ensureModelsFor(session.stages, entry, { session.stopped }, plan.run)) {
                if (session.stopped) return
                throw IllegalStateException("The run stopped because its models are not downloaded yet. Approve the download and resume the run.")
            }
            pipeline.useRun(plan.run ?: effectiveRun(project))
            // A project-list batch run is undoable per project: record one
            // undo entry holding this project's pre-run scene before its first
            // page write. Already recorded plans are skipped on resume (1.449).
            if (
                session.recordUndoOnRun &&
                synchronized(session.undoRecorded) { plan.projectId !in session.undoRecorded }
            ) {
                if (!recordRunUndo(project)) {
                    throw IllegalStateException(
                        "Could not record an undo step for **${literalText(project.name)}**; " +
                            "the run stopped before changing its pages.",
                    )
                }
                synchronized(session.undoRecorded) { session.undoRecorded += plan.projectId }
                persistRuns()
            }
            val runResult = pipeline.run(
                project = project,
                pages = pages,
                stages = stages,
                stagesForPage = stagesForPage,
                // The box scope survives a resume; it was dropped for a
                // translation-only session, which then translated the page.
                textIds = plan.textIds,
                maskDilation = session.maskDilation,
                onProgress = { progress ->
                    // A stopped run reports nothing: the strip is settled and the
                    // notification is gone, and a late callback must not bring
                    // either back.
                    if (session.stopped) return@run
                    val fraction = progress.fraction.coerceIn(0f, 1f)
                    val overall = ((done + fraction * pages.size) / total).coerceIn(0f, 1f)
                    val progressTitle = if (session.recordUndoOnRun) {
                        // A project-list run names the project, its page place
                        // and the stage: "<project>" page n/n · <stage>.
                        val pageTotal = plan.pageIds.size.coerceAtLeast(1)
                        val pagePlace = (progress.pageId
                            ?.let { id -> plan.pageIds.indexOf(id) + 1 }
                            ?.takeIf { it > 0 }
                            ?: progress.pageIndex.coerceAtLeast(1))
                            .coerceIn(1, pageTotal)
                        "${quoted(plan.projectName)} page $pagePlace/$pageTotal · ${progress.stage.label}"
                    } else if (session.plans.size > 1) {
                        "${quoted(plan.projectName)} · ${progress.stage.label}"
                    } else {
                        "${progress.stage.label} · ${progress.message}"
                    }
                    updateActivity(entry.id) {
                        it.copy(
                            title = progressTitle,
                            progress = overall,
                        )
                    }
                    notifyProgress(
                        title = "Lemon MTL · ${progress.stage.label}",
                        text = progress.message,
                        progress = (overall * 100).toInt(),
                    )
                },
                isCancelled = { session.stopped },
                onPageUpdated = { page, stage, previous ->
                    // Only what this stage changed is merged into the page as
                    // it is on disk, so an edit typed here while the stage ran
                    // survives. The page counts finished for this stage only
                    // once it is actually written.
                    val merged = projects.savePage(plan.projectId, page, stage, previous)
                    if (merged == null) {
                        PipelineLog.line("run: ${page.label} ${stage.label} was not saved")
                        // Keep the page in the failed set so the run ends Paused
                        // and Resume retries it instead of reporting Done (1.561).
                        session.failedPages += page.id
                        // Also write the red failed-stage mark the drawer shows;
                        // if the disk is still failing this second write fails
                        // too and the paused banner stays the only sign (1.562).
                        val marked = projects.markStageFailed(plan.projectId, page.id, stage)
                        if (marked == null) {
                            PipelineLog.line("run: ${page.label} ${stage.label} failure mark was not saved")
                        } else {
                            val open = _state.value.project
                            if (open != null && open.id == plan.projectId) {
                                _state.update { state ->
                                    val current = state.project
                                    if (current == null || current.id != plan.projectId) {
                                        state
                                    } else {
                                        state.copy(
                                            project = current.copy(
                                                pages = current.pages.map {
                                                    if (it.id == marked.id) marked else it
                                                },
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        session.finished += session.key(plan.projectId, page.id, stage)
                        // A successful page resets this stage's failure streak (1.566).
                        session.stageFailures.succeeded(stage)
                    }
                    persistRuns()
                    val open = _state.value.project
                    if (merged != null && open != null && open.id == plan.projectId) {
                        _state.update { state ->
                            val current = state.project
                            if (current == null || current.id != plan.projectId) {
                                state
                            } else {
                                state.copy(
                                    project = current.copy(
                                        pages = current.pages.map { if (it.id == merged.id) merged else it },
                                    ),
                                )
                            }
                        }
                    }
                },
                onPageFailed = { page, stage, message ->
                    // The cause the pipeline named (an HTTP code, a missing
                    // model) is kept for the pause banner: "1 page failed"
                    // alone does not say what happened (1.249).
                    if (session.failureNote.isNullOrBlank()) session.failureNote = message
                    // Counted failed even when the red mark cannot be written
                    // (1.568): failedPages is every page that did not finish.
                    session.failedPages += page.id
                    // A skipped page keeps its old data; only the failure mark
                    // is written, so the drawer can name the stage in red.
                    val marked = projects.markStageFailed(plan.projectId, page.id, stage)
                    if (marked == null) {
                        PipelineLog.line("run: ${page.label} ${stage.label} failure was not saved")
                    }
                    val open = _state.value.project
                    if (marked != null && open != null && open.id == plan.projectId) {
                        _state.update { state ->
                            val current = state.project
                            if (current == null || current.id != plan.projectId) {
                                state
                            } else {
                                state.copy(
                                    project = current.copy(
                                        pages = current.pages.map { if (it.id == marked.id) marked else it },
                                    ),
                                )
                            }
                        }
                    }
                    // Enough consecutive failed pages for this stage: give the
                    // stage up for the rest of the run instead of stopping it
                    // (1.566). The pipeline skips it (and later stages) on the
                    // remaining pages; Resume retries it.
                    session.stageFailures.failed(stage)
                },
                isStageSkipped = { stage -> session.stageFailures.isSkipped(stage) },
                onStageSkipped = { stage, reason ->
                    if (session.stageFailures.giveUp(stage)) {
                        if (session.failureNote.isNullOrBlank()) session.failureNote = reason
                        PipelineLog.line(
                            "run: ${stage.label} skipped for the rest of the run: " +
                                (reason.lineSequence().firstOrNull()?.take(160) ?: "repeated failures"),
                        )
                    }
                },
                onPageSkipped = { page, stage ->
                    // A remaining page stopped at a stage already given up: it
                    // did not finish that stage, so it counts as failed just
                    // like an actual failure (1.567/1.568), and gets the same
                    // red mark when that write succeeds.
                    session.failedPages += page.id
                    val marked = projects.markStageFailed(plan.projectId, page.id, stage)
                    if (marked == null) {
                        PipelineLog.line("run: ${page.label} ${stage.label} skipped mark was not saved")
                    } else {
                        val open = _state.value.project
                        if (open != null && open.id == plan.projectId) {
                            _state.update { state ->
                                val current = state.project
                                if (current == null || current.id != plan.projectId) {
                                    state
                                } else {
                                    state.copy(
                                        project = current.copy(
                                            pages = current.pages.map {
                                                if (it.id == marked.id) marked else it
                                            },
                                        ),
                                    )
                                }
                            }
                        }
                    }
                },
                onPausePoint = { pausePoint(session) },
                timing = session.timing,
            )
            for (page in runResult.pages) {
                if (page.id in plan.pageIds) {
                    session.textBoxCounts["${plan.projectId}/${page.id}"] = page.text.size
                }
            }
            done += pages.size
            // The pages were written one by one above; flush any edit the user
            // has pending rather than replacing the state with the run's copy.
            if (_state.value.project?.id == plan.projectId) saveNow()
            // A plan with no failed page and no unfinished skipped stage is
            // done now: release its Running label, locks and read-only view
            // while the batch moves on. A plan with a failed page, or one that
            // stopped at a given-up stage, stays marked because Resume may
            // retry it (1.566).
            val skippedUnfinished = session.stageFailures.skipped().any { stage ->
                stage in session.stages && plan.pageIds.any { pageId ->
                    session.key(plan.projectId, pageId, stage) !in session.finished
                }
            }
            if (!session.stopped &&
                plan.pageIds.none { it in session.failedPages } &&
                !skippedUnfinished
            ) {
                completePlan(session, entry, plan)
            }
        }
        if (session.stopped) return
        if (_state.value.project == null) refreshProjects()
    }

    /**
     * Marks [plan] finished for this session and publishes the change: its
     * project leaves the Running indicators, drops its folder/profile locks,
     * and an open read-only view of it reloads and unlocks (1.561).
     */
    private fun completePlan(session: RunSession, entry: ActivityEntry, plan: RunPlan) {
        if (!session.completedPlans.add(plan.projectId)) return
        if (session.activePlanId == plan.projectId) session.activePlanId = null
        updateActivity(entry.id) { it.copy(locks = sessionLockKeys(session)) }
        publishRuns()
        if (_state.value.project == null) refreshProjects()
    }

    private fun finishSession(session: RunSession, state: ActivityState, detail: String = "") {
        // The app is going away: leave the run in the log so the next launch
        // offers to resume it, instead of recording it as stopped.
        if (closing) return
        val startedAt = _state.value.activity.firstOrNull { it.id == session.id }?.startedAt ?: 0L
        // A failed run keeps the pages that landed and the ones that did not:
        // removing it here made the failure message ("the saved pages stay")
        // true on disk but left no Resume, so a new run re-sent every page. It
        // waits as a paused session instead; Stop still throws it away.
        // A run that skipped pages is the same: it finished its pass, but the
        // skipped stages are unfinished, so Resume retries them. A stage given
        // up after repeated failures (1.566) also pauses the run with its own
        // note, even when no page was marked failed.
        val failedPages = session.failedPages.size
        val skipped = session.stageFailures.skipped().toList()
        val skippedNote = if (skipped.isEmpty()) {
            null
        } else {
            "${skipped.joinToString(", ") { it.label }} skipped after failures"
        }
        val pausedWithIncomplete = state == ActivityState.DONE && (failedPages > 0 || skippedNote != null)
        val resumable = (state == ActivityState.FAILED || pausedWithIncomplete) && !session.stopped
        if (!resumable) {
            val removed = synchronized(sessions) { sessions.remove(session) }
            if (!removed) return
        }
        if (activeSessionId == session.id) activeSessionId = null
        session.job = null
        if (resumable) session.paused = true
        persistRuns()
        when (state) {
            ActivityState.DONE -> {
                if (pausedWithIncomplete) {
                    val cause = session.failureNote
                        ?.lineSequence()?.firstOrNull()?.trim()?.take(160)
                    val detailText = when {
                        failedPages > 0 && skippedNote != null ->
                            "${pluralize(failedPages, "page")} failed, $skippedNote; choose **Resume** to retry"
                        failedPages > 0 ->
                            "${pluralize(failedPages, "page")} failed; choose **Resume** to retry"
                        else ->
                            "$skippedNote; choose **Resume** to retry"
                    }
                    finishActivity(session.id, ActivityState.PAUSED, detailText)
                    playCompletion("Processing paused", startedAt, failed = true)
                    val headline = when {
                        failedPages > 0 && skippedNote != null ->
                            "Paused: ${pluralize(failedPages, "page")} failed and $skippedNote. " +
                                "Choose **Resume** to retry."
                        failedPages > 0 ->
                            "Paused because ${pluralize(failedPages, "page")} failed. " +
                                "Choose **Resume** to retry."
                        else ->
                            "Paused: $skippedNote. Choose **Resume** to retry."
                    }
                    _state.value = _state.value.copy(
                        // The reason the first page failed goes on a second
                        // line: the count alone does not say whether the
                        // provider answered 503 or 404 (1.249).
                        message = Notice(if (cause.isNullOrBlank()) headline else "$headline\n$cause"),
                    )
                } else {
                    if (session.oneRunDilation && Stage.INPAINTING in session.stages) {
                        consumeOneRunDilation()
                    }
                    finishActivity(session.id, ActivityState.DONE, "")
                    _state.value.activity.firstOrNull { it.id == session.id }?.let { finished ->
                        recordRunSummary(session, finished.finishedAt, finished.durationMs)
                    }
                    playCompletion("Processing finished", startedAt)
                }
            }

            ActivityState.STOPPED -> finishActivity(session.id, ActivityState.STOPPED, "Stopped")
            else -> {
                finishActivity(session.id, ActivityState.FAILED, detail)
                notifyFailure(detail, "The run")
            }
        }
        if (synchronized(sessions) {
                sessions.none { it.job?.isActive == true && !it.paused && !it.atGate }
            } && synchronized(sessions) {
                sessions.none { it.autoPaused && !it.stopped && it.id != session.id }
            }
        ) {
            stopServiceIfIdle()
        }
        publishRuns()
        // A run that was paused only because this one took the pipeline goes on.
        // Never pick this session: it is the one that just ended, and resuming it
        // from its own completion would deadlock the next resume against a job
        // that is already over.
        val next = synchronized(sessions) {
            sessions.lastOrNull { it.autoPaused && !it.stopped && it.id != session.id }
        }
        if (next != null) {
            next.autoPaused = false
            resumeRun(next.id)
        } else {
            // A detached run's last job is over: let the reopened app take the
            // finishing screen down (and restore a failed run from the log).
            if (exportJob?.isActive != true &&
                synchronized(sessions) { sessions.none { it.job?.isActive == true && !it.paused && !it.atGate } }
            ) {
                val detached = BackgroundRuns.keepAlive
                stopServiceIfIdle()
                BackgroundRuns.workFinished()
                // This view model is gone; its log writer is only holding it in
                // memory. Give the queued final snapshot a moment to land.
                if (detached) {
                    val writer = runLogWriter
                    BackgroundRuns.launch {
                        delay(1000)
                        writer?.cancel()
                    }
                }
            }
        }
    }

    /** Saves one finished run's timings for Settings → About → Run timing summary. */
    private fun recordRunSummary(session: RunSession, finishedAt: Long, durationMs: Long) {
        val timing = session.timing
        val summary = lemon.mtl.model.RunSummary(
            at = finishedAt,
            durationMs = durationMs,
            projects = session.plans.map { it.projectName },
            textBoxes = session.textBoxCounts.values.sum(),
            detectorCount = timing.detectorCount,
            detectorMs = timing.detectorMs,
            bubbleCount = timing.bubbleCount,
            bubbleMs = timing.bubbleMs,
            maskingCount = timing.maskingCount,
            maskingMs = timing.maskingMs,
            inpaintCount = timing.inpaintCount,
            inpaintMs = timing.inpaintMs,
            ocrCount = timing.ocrCount,
            ocrMs = timing.ocrMs,
            translatorCount = timing.translatorCount,
            translatorMs = timing.translatorMs,
        )
        settings.addRunSummary(summary)
        _settings.update { it.copy(runSummaries = settings.runSummaries()) }
    }

    /** Removes every saved run timing summary. */
    fun clearRunSummaries() {
        settings.clearRunSummaries()
        _settings.update { it.copy(runSummaries = emptyList()) }
    }

    /** The strip's Pause. The page in flight finishes first. */
    fun pauseRun(entryId: String) {
        val session = synchronized(sessions) { sessions.firstOrNull { it.id == entryId } } ?: return
        if (session.job?.isActive != true) return
        session.paused = true
        session.autoPaused = false
        // Pausing ends the queue: a run that was only waiting for this one to
        // finish must not start on its own later. It keeps its Paused row and
        // its Resume button (1.271).
        synchronized(sessions) {
            sessions.forEach { if (it.id != session.id) it.autoPaused = false }
        }
        updateEntryState(session.id, ActivityState.PAUSED)
        publishRuns()
    }

    /** The strip's Pause button when it reads Paused, and the run bar's. */
    fun resumeRun(entryId: String) {
        if (BackgroundRuns.keepAlive) {
            _state.value = _state.value.copy(
                error = Notice("A background run is still finishing; wait for it to stop."),
            )
            return
        }
        val session = synchronized(sessions) { sessions.firstOrNull { it.id == entryId } } ?: return
        // A run and a page job/export share the pipeline and the repository;
        // resume must not slip past the gate runWith enforces.
        if (pageJob?.isActive == true || exportJob?.isActive == true) {
            _state.value = _state.value.copy(
                error = Notice("A page job or export is still running; wait for it to finish."),
            )
            return
        }
        if (session.job?.isActive == true) {
            // Paused at the gate, or merely marked paused while the page in
            // flight continues. Pause whoever runs now, then mark this running;
            // the gate releases on its own when it is reached.
            session.autoPaused = false
            BackgroundRuns.launch {
                runGate.withLock {
                    pauseActive(session.id)
                    if (session.stopped) return@withLock
                    // The skipped pages from the pass just finished are retried
                    // now; a page that fails again adds itself back.
                    session.failedPages.clear()
                    // A given-up stage is tried again from a fresh streak (1.566).
                    session.stageFailures.reset()
                    session.paused = false
                    activeSessionId = session.id
                    reviveActivity(session.id, ActivityState.RUNNING)
                    publishRuns()
                }
            }
            return
        }
        // The process was killed: a fresh job over the pages that are left.
        val queued = activeSessionId != null
        val entry = ActivityEntry(
            session.id,
            titleFor(session),
            state = if (queued) ActivityState.QUEUED else ActivityState.RUNNING,
            pausable = true,
            locks = sessionLockKeys(session),
        )
        if (_state.value.activity.any { it.id == session.id }) {
            reviveActivity(session.id, entry.state)
        } else {
            addActivity(entry)
        }
        session.stopped = false
        session.paused = false
        session.autoPaused = false
        session.failedPages.clear()
        session.stageFailures.reset()
        session.job = BackgroundRuns.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                startWhenFree(session)
                if (session.stopped) return@launch
                execute(session, entry)
                finishSession(session, ActivityState.DONE)
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                finishSession(session, ActivityState.STOPPED)
                throw cancel
            } catch (error: Throwable) {
                lemon.mtl.ai.PipelineLog.line("run failed: ${error.message}")
                _state.value = _state.value.copy(
                    error = Notice(error.message ?: "The run stopped unexpectedly. Open **About → Logs** for details."),
                )
                finishSession(
                    session,
                    ActivityState.FAILED,
                    error.message ?: "The run stopped unexpectedly. Open **About → Logs** for details.",
                )
            }
        }
        session.job?.start()
    }

    fun stopRun(entryId: String) {
        val session = synchronized(sessions) { sessions.firstOrNull { it.id == entryId } } ?: return
        session.stopped = true
        session.paused = false
        session.job?.cancel()
        finishSession(session, ActivityState.STOPPED)
    }

    /**
     * Stop from the finishing screen: the run belongs to the view model that
     * started it, so BackgroundRuns holds the sessions. A false return means it had
     * already ended; the screen can go.
     */
    fun stopBackgroundRun() {
        if (!BackgroundRuns.stopAll()) {
            _state.update { it.copy(backgroundRun = false, backgroundRunLabel = "") }
            ProcessingService.stop(getApplication())
        }
    }

    /**
     * The read-only banner's Stop asks first, like the run bar's: the run
     * belongs to the view model that started it, so only [stopBackgroundRun]
     * can end it, and nothing else in this app stops a run without asking.
     */
    fun requestStopBackgroundRun() {
        _state.value = _state.value.copy(stopPrompt = STOP_PROMPT_BACKGROUND)
    }

    /** The band's Stop asks first: stopping loses the place, pausing does not. */
    fun requestStop(entryId: String) {
        // A download or a page/export job has no place to lose, so it stops at
        // once. Only a run asks first.
        if (entryId == modelActivityId || entryId == pageActivityId || entryId == exportActivityId) {
            stopActivity(entryId)
            return
        }
        if (synchronized(sessions) { sessions.none { it.id == entryId } }) return
        _state.value = _state.value.copy(stopPrompt = entryId)
    }

    /** The run bar's Stop: the open project's session, confirmed first. */
    fun requestStopOpenRun() {
        _state.value.project?.id?.let { sessionFor(it) }?.let { requestStop(it.id) }
    }

    fun dismissStopPrompt() {
        _state.value = _state.value.copy(stopPrompt = null)
    }

    fun confirmStop() {
        val id = _state.value.stopPrompt ?: return
        _state.value = _state.value.copy(stopPrompt = null)
        // A run left behind by a swiped task has no session in this view model;
        // BackgroundRuns is what stops it.
        if (id == STOP_PROMPT_BACKGROUND) stopBackgroundRun() else stopRun(id)
    }

    /** The strip's Stop: a run, a page job, an export, or the model download. */
    fun stopActivity(entryId: String) {
        when (entryId) {
            modelActivityId -> {
                cancelModelDownload()
                finishActivity(entryId, ActivityState.STOPPED, "Stopped")
                modelActivityId = null
            }

            pageActivityId -> stopProjectWork()

            exportActivityId -> {
                // The job's own finally clears exportJob/exportActivityId; the
                // cancellation path does not touch the service, so stop it here
                // unless a run or a download still needs it.
                exportJob?.cancel()
                finishActivity(entryId, ActivityState.STOPPED, "Stopped")
                stopServiceIfIdle()
            }

            else -> stopRun(entryId)
        }
    }

    /**
     * Stops the foreground service only when nothing else needs it: a run or a
     * banner model download outlives an export, a page job or a closed project,
     * and stopping the shared service would take their notification with it.
     */
    private fun stopServiceIfIdle() {
        // A paused session's job is still active at its gate; that must not keep
        // the notification up once the executing run is gone.
        val runActive = synchronized(sessions) {
            sessions.any { it.job?.isActive == true && !it.paused && !it.atGate }
        }
        if (runActive || downloadJob?.isActive == true || updateInstallJob?.isActive == true) return
        ProcessingService.stop(getApplication())
    }

    /**
     * The shared native engines are in use: a session is executing right now
     * (in any project, not only the open one) or a page job/export holds them.
     * A paused session is not busy, so it can sit at its gate while a page job
     * runs.
     */
    private fun pipelineBusy(): Boolean =
        BackgroundRuns.keepAlive || importing || activeSessionId != null ||
            pageJob?.isActive == true || exportJob?.isActive == true

    private fun updateEntryState(entryId: String, state: ActivityState) {
        val now = System.currentTimeMillis()
        updateActivity(entryId) { entry ->
            if (entry.state == state) return@updateActivity entry
            var activeMs = entry.activeMs
            var activeSince = entry.activeSince
            if (entry.state == ActivityState.RUNNING && activeSince > 0L) {
                activeMs += (now - activeSince).coerceAtLeast(0L)
                activeSince = 0L
            }
            if (state == ActivityState.RUNNING && activeSince == 0L) activeSince = now
            entry.copy(state = state, activeMs = activeMs, activeSince = activeSince)
        }
        when (state) {
            ActivityState.PAUSED -> ProcessingService.setPaused(getApplication(), true)
            ActivityState.RUNNING -> ProcessingService.setPaused(getApplication(), false)
            else -> Unit
        }
    }

    /** Recomputes the run indicators and the open project's bar. */
    private fun publishRuns() {
        val indicators = HashMap<String, RunStatus>()
        synchronized(sessions) {
            for (session in sessions) {
                val sessionRunning = session.job?.isActive == true &&
                    activeSessionId == session.id &&
                    !session.paused &&
                    !session.atGate
                val status = when {
                    session.paused || session.atGate -> RunStatus.PAUSED
                    sessionRunning -> RunStatus.RUNNING
                    session.job == null -> RunStatus.PAUSED
                    else -> RunStatus.QUEUED
                }
                val currentPlanId = if (sessionRunning) {
                    val active = session.activePlanId
                    val stillActive = active != null &&
                        session.plans.any { it.projectId == active } &&
                        active !in session.completedPlans
                    if (stillActive) {
                        active
                    } else {
                        session.plans.firstOrNull { it.projectId !in session.completedPlans }?.projectId
                    }
                } else {
                    null
                }
                for (plan in session.plans) {
                    // A finished plan releases its project's Running label
                    // while the batch moves on to the next one (1.561).
                    if (plan.projectId in session.completedPlans) continue
                    // One session is one job, but only the plan whose turn it
                    // is runs now; the rest of the batch waits in queue.
                    indicators[plan.projectId] = if (sessionRunning) {
                        if (plan.projectId == currentPlanId) RunStatus.RUNNING else RunStatus.QUEUED
                    } else {
                        status
                    }
                }
            }
        }
        val running = synchronized(sessions) {
            sessions.firstOrNull {
                it.id == activeSessionId && it.job?.isActive == true && !it.paused && !it.atGate
            }
        }
        BackgroundRuns.publish(
            this,
            running,
            if (running != null) titleFor(running) else "",
            synchronized(sessions) { sessions.toList() },
        )
        val open = _state.value.project?.id
        _state.value = _state.value.copy(
            runIndicators = indicators,
            runStatus = open?.let { indicators[it] } ?: RunStatus.IDLE,
            // A small page job also holds the pipeline; keep the run guards on.
            running = (open != null && indicators.containsKey(open)) || pageJob?.isActive == true,
        )
        // A project opened read-only while its run was writing becomes editable
        // once that run pauses or finishes; reload from disk before unlocking.
        if (open != null &&
            _state.value.openedReadOnly == ReadOnlySource.RUNNING &&
            !liveRunLocked(open)
        ) {
            releaseRunReadOnly(open)
        }
    }

    /**
     * Reloads an open project that was opened read-only under a live run once
     * that run pauses, finishes or completes this project's plan, then clears
     * the read-only source. The project stays read-only until the disk read
     * lands, so a stale snapshot cannot be saved in the gap; if the read fails,
     * the read-only view is closed with an error notice instead (1.560/1.561).
     */
    private fun releaseRunReadOnly(projectId: String) {
        if (!synchronized(releasingRunReadOnly) { releasingRunReadOnly.add(projectId) }) return
        viewModelScope.launch {
            try {
                if (liveRunLocked(projectId)) return@launch
                val reloaded = reloadFinishedReadOnly(setOf(projectId))
                if (reloaded) {
                    if (!liveRunLocked(projectId)) {
                        _state.update { state ->
                            if (state.project?.id == projectId &&
                                state.openedReadOnly == ReadOnlySource.RUNNING
                            ) {
                                state.copy(openedReadOnly = null)
                            } else {
                                state
                            }
                        }
                    }
                } else {
                    // The disk read failed: never leave a stale snapshot
                    // editable under the run banner. Close the read-only view
                    // and ask for the project to be reopened (1.561).
                    val state = _state.value
                    val open = state.project
                    if (open?.id == projectId && state.openedReadOnly == ReadOnlySource.RUNNING) {
                        val name = open.name
                        closeProject()
                        _state.update {
                            it.copy(
                                error = Notice(
                                    "Could not reload **${literalText(name)}**. Reopen it from the list.",
                                ),
                            )
                        }
                    }
                }
            } finally {
                synchronized(releasingRunReadOnly) { releasingRunReadOnly.remove(projectId) }
            }
        }
    }

    /** The runs as the log stores them, newest state first. */
    private fun runsSnapshot(): List<SavedRun> = synchronized(sessions) {
        sessions.filter { it.loggable }.map { session ->
            SavedRun(
                id = session.id,
                plans = session.plans.map { plan ->
                    SavedPlan(plan.projectId, plan.projectName, plan.pageIds, plan.textIds?.toList())
                },
                stages = session.stages.map { it.name },
                finished = synchronized(session.finished) { session.finished.toList() },
                recordUndoOnRun = session.recordUndoOnRun,
                undoRecorded = synchronized(session.undoRecorded) { session.undoRecorded.toList() },
                updatedAt = System.currentTimeMillis(),
            )
        }
    }

    /**
     * Queues the resumable runs for `Lemon MTL/runs.json`.
     *
     * One writer drains a conflated channel, so an older snapshot can never
     * land after a newer one; the previous code launched a write per page and
     * let the IO threads race.
     */
    private fun persistRuns() {
        runLogWrites.trySend(runsSnapshot())
    }

    /**
     * Reads the run log at launch. A run the process died in becomes a paused
     * session: the project row shows Paused and Resume continues from the first
     * page that was not finished.
     */
    private suspend fun restoreRuns() {
        // A run left behind by a swiped task owns its log until it finishes;
        // this view model is only watching.
        if (BackgroundRuns.keepAlive) {
            publishRuns()
            return
        }
        val saved = RunLog.read(projects.storageRoot())
        if (saved.isEmpty()) {
            publishRuns()
            return
        }
        val knownProjects = projects.list()
        // A resumed run captures its guidance now, so missing named profiles
        // are restored from their project backups first (1.540).
        restoreProfilesFor(knownProjects)
        synchronized(sessions) {
            val known = knownProjects.map { it.id }.toSet()
            for (run in saved) {
                // A failed run is already a live paused session in this view
                // model; the watcher calls this again when the log still has it.
                if (sessions.any { it.id == run.id }) continue
                val stages = run.stages.mapNotNull { name -> Stage.entries.firstOrNull { it.name == name } }.toSet()
                if (stages.isEmpty()) continue
                val plans = run.plans
                    .filter { it.projectId in known }
                    .map { logged ->
                        RunPlan(
                            projectId = logged.projectId,
                            projectName = logged.projectName,
                            pageIds = logged.pages,
                            textIds = logged.textIds?.toSet(),
                            // A resumed run keeps the choices the project has
                            // now; the log does not carry them, and the
                            // project is the source of truth (1.181).
                            run = loadProject(logged.projectId)?.let { p -> effectiveRun(p) },
                            profileLocks = loadProject(logged.projectId)?.let { p -> profileLocksFor(p) } ?: emptySet(),
                        )
                    }
                if (plans.isEmpty()) continue
                val oneRun = _settings.value.maskDilationOneRun
                val pending = _settings.value.maskDilationPending.takeIf { oneRun && it >= 0 }
                val session = RunSession(
                    id = run.id,
                    plans = plans,
                    stages = stages,
                    recordUndoOnRun = run.recordUndoOnRun,
                    paused = true,
                    maskDilation = pending ?: _settings.value.maskDilation,
                    oneRunDilation = oneRun,
                )
                synchronized(session.undoRecorded) {
                    session.undoRecorded += run.undoRecorded
                }
                for (entry in run.finished) {
                    val slashes = entry.count { it == '/' }
                    if (slashes >= 2) {
                        session.finished += entry
                    } else if (slashes == 1) {
                        // A log from before 1.60 marked the whole page after its
                        // first stage; treat it as every stage of that run done,
                        // which is exactly what the old build believed.
                        val projectId = entry.substringBefore('/')
                        val pageId = entry.substringAfter('/')
                        for (stage in stages) {
                            session.finished += session.key(projectId, pageId, stage)
                        }
                    }
                }
                val remaining = plans.sumOf { plan ->
                    plan.pageIds.count { id ->
                        stages.any { session.key(plan.projectId, id, it) !in session.finished }
                    }
                }
                // Every selected stage of every planned page is in the log:
                // there is nothing to resume.
                if (remaining == 0) continue
                sessions += session
                // The strip shows what the log remembered: Resume picks it up.
                addActivity(
                    ActivityEntry(
                        session.id,
                        titleFor(session),
                        state = ActivityState.PAUSED,
                        pausable = true,
                        locks = sessionLockKeys(session),
                    ),
                )
            }
        }
        persistRuns()
        publishRuns()
    }

    private fun pagesForScope(
        project: Project,
        scope: Scope,
        textIds: Set<String>?,
    ): List<Page> = RunScope.pages(
        project = project,
        page = _state.value.page,
        scope = scope,
        selectedPages = _state.value.selectedPages,
        selectedTexts = textIds.orEmpty(),
    )

    /** The wide button's Pause half. */
    fun pauseOpenRun() {
        _state.value.project?.id?.let { sessionFor(it) }?.let { pauseRun(it.id) }
    }

    /** The wide button when it reads Paused, and the strip's play. */
    fun resumeOpenRun() {
        _state.value.project?.id?.let { sessionFor(it) }?.let { resumeRun(it.id) }
    }

    /**
     * Cancels the project's small work — a page job, the metered prompt — and
     * leaves runs and a banner model download alone. Leaving a project keeps
     * its run going; opening another project pauses it instead.
     */
    private fun stopProjectWork() {
        promptGate?.complete(false)
        promptGate = null
        pageJob?.cancel()
        pageJob = null
        pageActivityId?.let { finishActivity(it, ActivityState.STOPPED, "Stopped") }
        pageActivityId = null
        publishRuns()
    }

    fun removeRegion(boxes: List<Pair<Box, Float>>) {
        val project = _state.value.project ?: return
        val page = _state.value.page ?: return
        if (boxes.isEmpty()) return
        if (blockReadOnly(project.id)) return
        val locks = lockKeys(listOf(project.id))
        if (blockLocked("inpainting it", locks)) return
        if (pipelineBusy()) {
            _state.value = _state.value.copy(
                error = Notice("A run, import or export is still active; wait for it to finish."),
            )
            return
        }
        recordUndo()
        val entry = ActivityEntry(newId("a"), "Removing region", state = ActivityState.RUNNING, locks = locks)
        addActivity(entry)
        pageActivityId = entry.id
        _state.value = _state.value.copy(running = true)
        // A page job runs the app's inpainting choice (1.210).
        pipeline.useRun(effectiveRun(project))
        pageJob = viewModelScope.launch {
            try {
                val mask = Pipeline.maskFromStrokes(page.width, page.height, boxes)
                val result = runCatching {
                    val updated = pipeline.removeRegion(project.id, page, mask)
                    // A successful fill also marks the inpainted area white in
                    // the stored mask (1.542), so the mask layer shows it in red
                    // when visible and page Inpainting sees those cells (trimmed
                    // to text boxes). A failed/no-op fill leaves the mask alone.
                    if (updated.cleanupFile != page.cleanupFile) {
                        val maskFile = withContext(Dispatchers.IO) {
                            MaskPainter.paint(projects, project.id, updated, boxes)
                        }
                        if (maskFile != null) updated.copy(maskFile = maskFile) else updated
                    } else {
                        updated
                    }
                }
                result.onSuccess { updated -> applyPage(updated, entry.id) }
                    .onFailure { error ->
                        if (error is kotlinx.coroutines.CancellationException) return@onFailure
                        val message = error.message ?: "Inpainting failed. Open **About → Logs** for details."
                        failActivity(entry.id, message)
                        notifyFailure(message, "Inpainting")
                    }
            } finally {
                if (pageActivityId == entry.id) pageActivityId = null
                pageJob = null
                settleActivity(entry.id)
            }
        }
    }

    fun inpaintPage(page: Page) {
        val project = _state.value.project ?: return
        if (blockReadOnly(project.id)) return
        val locks = lockKeys(listOf(project.id))
        if (blockLocked("inpainting it", locks)) return
        if (pipelineBusy()) {
            _state.value = _state.value.copy(
                error = Notice("A run, import or export is still active; wait for it to finish."),
            )
            return
        }
        recordUndo()
        val entry = ActivityEntry(
            newId("a"),
            "Inpainting **${literalText(page.label)}**",
            state = ActivityState.RUNNING,
            locks = locks,
        )
        addActivity(entry)
        pageActivityId = entry.id
        _state.value = _state.value.copy(running = true)
        pipeline.useRun(effectiveRun(project))
        pageJob = viewModelScope.launch {
            try {
                val result = runCatching {
                    pipeline.inpaintPage(project.id, page) { fraction ->
                        updateActivity(entry.id) { it.copy(progress = fraction) }
                    }
                }
                result.onSuccess { updated -> applyPage(updated, entry.id); playCompletion("Inpainting finished", entry.startedAt) }
                    .onFailure { error ->
                        if (error is kotlinx.coroutines.CancellationException) return@onFailure
                        val message = error.message ?: "Inpainting failed. Open **About → Logs** for details."
                        failActivity(entry.id, message)
                        notifyFailure(message, "Inpainting")
                    }
            } finally {
                if (pageActivityId == entry.id) pageActivityId = null
                pageJob = null
                settleActivity(entry.id)
            }
        }
    }

    private fun applyPage(page: Page, activityId: String) {
        _state.value = _state.value.copy(
            project = _state.value.project?.let { current ->
                current.copy(pages = current.pages.map { if (it.id == page.id) page else it })
            },
            running = false,
        )
        finishActivity(activityId, ActivityState.DONE, "")
        saveNow()
    }

    private fun failActivity(activityId: String, message: String) {
        _state.value = _state.value.copy(running = false, error = Notice(message))
        finishActivity(activityId, ActivityState.FAILED, message)
    }

    /** Drops detection results and the cleanup overlay so the page can be re-run. */
    fun clearPageAnalysis(pageId: String) {
        mutatePage(pageId) {
            it.copy(
                regions = emptyList(),
                text = emptyList(),
                cleanupFile = null,
                cleanupCleared = emptyList(),
                maskFile = null,
                status = PageStatus.PENDING,
            )
        }
        _state.value = _state.value.copy(selectedTexts = emptySet())
    }

    fun removeCleanup(pageId: String) {
        mutatePage(pageId) { it.copy(cleanupFile = null, cleanupCleared = emptyList()) }
    }

    // ---- export -----------------------------------------------------------

    /** [format] and [scope] come straight from the export sheet. */
    fun export(
        format: ExportFormat,
        exportScope: ExportScope,
        imageFormat: lemon.mtl.export.ExportImageFormat = lemon.mtl.export.ExportImageFormat.PNG,
        quality: Int = 90,
        includeHistory: Boolean = false,
    ) {
        val project = _state.value.project ?: return
        // A preview (archived, recycle bin) only reads the project, and an
        // export only reads it too: allowed there. A run writing the project
        // is not - that would race the export against its page saves.
        if (project.id in _state.value.readOnlyProjects) {
            _state.update { it.copy(readOnlyPrompt = true) }
            return
        }
        val folderLocks = lockKeys(listOf(project.id)) + folderLockKeys(listOf(projects.directory(project.id)))
        if (blockLocked("exporting it", folderLocks)) return
        val locks = folderLocks + profileLocksFor(project)
        if (exportJob?.isActive == true || exportWriting) {
            _state.value = _state.value.copy(error = Notice("An export is running; wait for it to finish."))
            return
        }
        if (pipelineBusy()) {
            _state.value = _state.value.copy(
                error = Notice("A run, page job or import is still active; wait for it to finish."),
            )
            return
        }
        val pages = ExportSelection.pages(project, _state.value.page, _state.value.selectedPages, exportScope)
        if (pages.isEmpty()) {
            _state.value = _state.value.copy(error = Notice("There is nothing to export for **${exportScope.label}**."))
            return
        }
        // What was actually exported is what the sheet reopens with.
        if (_settings.value.exportFormat != format.name ||
            _settings.value.exportImageFormat != imageFormat.name ||
            _settings.value.exportQuality != quality ||
            _settings.value.exportHistory != includeHistory
        ) {
            updateSettings {
                it.copy(
                    exportFormat = format.name,
                    exportImageFormat = imageFormat.name,
                    exportQuality = quality,
                    exportHistory = includeHistory,
                )
            }
        }
        val entry = ActivityEntry(
            newId("a"),
            "Exporting ${pluralize(pages.size, "page")} as **${format.label}**",
            state = ActivityState.RUNNING,
            locks = locks,
        )
        addActivity(entry)
        exportActivityId = entry.id
        ProcessingService.start(
            getApplication(),
            "Lemon MTL · Export",
            "${pluralize(pages.size, "page")} as **${format.label}**",
        )
        exportJob = viewModelScope.launch {
            exportWriting = true
            try {
                // The folder's copy is written when the project closes, so an
                // export taken mid-session carries the live stacks instead.
                val archiveHistory = if (format == ExportFormat.ZIP && includeHistory) {
                    historySnapshot()
                } else {
                    HistorySnapshot()
                }
                val group = withContext(Dispatchers.IO) {
                    // A preview's project lives under Archived/ or Trash/, where
                    // the ordinary lookup finds no group; its parent folder
                    // still names one (1.523).
                    projects.groupOf(project.id) ?: projects.groupOfPreview(project.id)
                }
                val exportName = if (format == ExportFormat.CSV) {
                    csvProjectBaseName(project.name, group)
                } else {
                    project.name
                }
                val previewExport = _state.value.openedReadOnly != null &&
                    _state.value.project?.id == project.id
                val result = runCatching {
                    exports.export(
                        project,
                        pages,
                        format,
                        imageFormat,
                        quality,
                        archiveHistory,
                        exportName,
                        group,
                        restoreProfiles = !previewExport,
                    ) { fraction ->
                        updateActivity(entry.id) { it.copy(progress = fraction) }
                        notifyProgress(
                            title = "Lemon MTL · Export",
                            text = "**${format.label}** · ${(fraction * 100).toInt()}%",
                            progress = (fraction * 100).toInt(),
                        )
                    }
                }
                refreshProfilesAfterExport()
                result.onSuccess { summary ->
                    stopServiceIfIdle()
                    playCompletion("Export finished", entry.startedAt)
                    finishActivity(
                        entry.id,
                        ActivityState.DONE,
                        literalText(summary.destination),
                        title = "Exported ${pluralize(summary.files.size, "file")}",
                    )
                }.onFailure { error ->
                    if (error is kotlinx.coroutines.CancellationException) return@onFailure
                    stopServiceIfIdle()
                    finishActivity(
                        entry.id,
                        ActivityState.FAILED,
                        error.message ?: "The export failed. Check that the destination is writable and try again.",
                    )
                    playChime()
                    _state.value = _state.value.copy(
                        error = Notice(error.message ?: "The export failed. Check that the destination is writable and try again."),
                    )
                }
            } finally {
                exportWriting = false
                if (exportActivityId == entry.id) exportActivityId = null
                exportJob = null
                settleActivity(entry.id)
            }
        }
    }

    /**
     * Exports every ticked project's pages with one activity and one foreground
     * service. The project list is the scope, so there is no page picker: each
     * project contributes all of its pages.
     */
    fun exportProjects(
        projectIds: Set<String>,
        format: ExportFormat,
        imageFormat: lemon.mtl.export.ExportImageFormat = lemon.mtl.export.ExportImageFormat.PNG,
        quality: Int = 90,
        includeHistory: Boolean = false,
    ) {
        if (projectIds.isEmpty()) return
        if (blockReadOnly(*projectIds.toTypedArray())) return
        val selectedProjects = _state.value.projects.filter { it.id in projectIds }
        val folderLocks = lockKeys(projectIds) +
            folderLockKeys(selectedProjects.map { projects.directory(it.id) })
        if (blockLocked("exporting them", folderLocks)) return
        val locks = folderLocks + _state.value.projects
            .filter { it.id in projectIds }
            .flatMap { profileLocksFor(it) }
        if (exportJob?.isActive == true || exportWriting) {
            _state.value = _state.value.copy(error = Notice("An export is running; wait for it to finish."))
            return
        }
        if (pipelineBusy()) {
            _state.value = _state.value.copy(
                error = Notice("A run, page job or import is still active; wait for it to finish."),
            )
            return
        }
        if (_settings.value.exportFormat != format.name ||
            _settings.value.exportImageFormat != imageFormat.name ||
            _settings.value.exportQuality != quality ||
            _settings.value.exportHistory != includeHistory
        ) {
            updateSettings {
                it.copy(
                    exportFormat = format.name,
                    exportImageFormat = imageFormat.name,
                    exportQuality = quality,
                    exportHistory = includeHistory,
                )
            }
        }
        val entry = ActivityEntry(
            newId("a"),
            "Exporting ${pluralize(projectIds.size, "project")} as **${format.label}**",
            state = ActivityState.RUNNING,
            locks = locks,
        )
        addActivity(entry)
        exportActivityId = entry.id
        ProcessingService.start(
            getApplication(),
            "Lemon MTL · Export",
            "${pluralize(projectIds.size, "project")} as **${format.label}**",
        )
        exportJob = viewModelScope.launch {
            exportWriting = true
            try {
                val result = runCatching {
                    exportProjectsNow(projectIds.toList(), format, imageFormat, quality, includeHistory) { fraction ->
                        updateActivity(entry.id) { it.copy(progress = fraction) }
                        notifyProgress(
                            title = "Lemon MTL · Export",
                            text = "**${format.label}** · ${(fraction * 100).toInt()}%",
                            progress = (fraction * 100).toInt(),
                        )
                    }
                }
                refreshProfilesAfterExport()
                result.onSuccess { summary ->
                    stopServiceIfIdle()
                    playCompletion("Export finished", entry.startedAt)
                    finishActivity(
                        entry.id,
                        ActivityState.DONE,
                        literalText(summary.destination),
                        title = "Exported ${pluralize(summary.files.size, "file")}",
                    )
                }.onFailure { error ->
                    if (error is kotlinx.coroutines.CancellationException) return@onFailure
                    stopServiceIfIdle()
                    finishActivity(
                        entry.id,
                        ActivityState.FAILED,
                        error.message ?: "The export failed. Check that the destination is writable and try again.",
                    )
                    playChime()
                    _state.value = _state.value.copy(
                        error = Notice(error.message ?: "The export failed. Check that the destination is writable and try again."),
                    )
                }
            } finally {
                exportWriting = false
                if (exportActivityId == entry.id) exportActivityId = null
                exportJob = null
                settleActivity(entry.id)
            }
        }
    }

    /** One export per project, one summary for the batch; projects with no pages are skipped. */
    private suspend fun exportProjectsNow(
        ids: List<String>,
        format: ExportFormat,
        imageFormat: lemon.mtl.export.ExportImageFormat,
        quality: Int,
        includeHistory: Boolean,
        onProgress: (Float) -> Unit,
    ): ExportSummary = withContext(Dispatchers.IO) {
        val written = ArrayList<String>()
        var destination = ""
        var done = 0
        // One used-name set per destination folder: a chapter in another group
        // no longer clashes with a same-named one, only a real clash inside one
        // group gets " (2)".
        val usedExportNames = HashMap<String, HashSet<String>>()
        for (id in ids) {
            val project = projects.read(id) ?: continue
            if (project.pages.isEmpty()) continue
            val before = done
            val group = projects.groupOf(id)
            val baseName = if (format == ExportFormat.CSV) {
                csvProjectBaseName(project.name, group)
            } else {
                project.name
            }
            val exportName = lemon.mtl.export.uniqueProjectExportName(
                baseName,
                // The folder is the sanitised group name, so the dedupe key is
                // too: two groups that differ only in a refused character share
                // one folder and must not both claim a name (1.509). The root
                // is its own key, not "Lemon MTL", which a group could be
                // named (1.511).
                usedExportNames.getOrPut(
                    group?.let { lemon.mtl.export.safeFolderName(it) }.orEmpty(),
                ) { HashSet() },
            )
            // These projects are closed. The folder is the copy that survives a
            // restart; a project left in this session may have its stacks only
            // in memory (persistence off), so that copy is preferred.
            val stored = if (format == ExportFormat.ZIP && includeHistory) {
                sessionHistory[id]?.snapshot
                    ?: historyStore.read(project)?.snapshot
                    ?: HistorySnapshot()
            } else {
                HistorySnapshot()
            }
            val summary = exports.export(
                project,
                project.pages,
                format,
                imageFormat,
                quality,
                stored,
                exportName,
                group,
            ) { fraction ->
                onProgress((before + fraction) / ids.size)
            }
            written += summary.files
            destination = summary.destination
            done++
        }
        if (written.isEmpty()) {
            throw IllegalStateException("The ticked projects have no pages to export. Tick a project with pages first.")
        }
        ExportSummary(written.size, destination, written)
    }

    // ---- update -----------------------------------------------------------

    /**
     * Asks GitHub for the newest release. On launch only a newer version is
     * surfaced; a manual check also reports "up to date" or a failed attempt.
     */
    fun checkForUpdate(manual: Boolean = false) {
        if (_update.value.checking) return
        _update.value = UpdateState(checking = true)
        val app = getApplication<Application>()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                // Clean up on launch and on every check: the old public
                // Updates folder is removed, and only the newest release's
                // complete APK or resume part may stay in private storage.
                UpdateDownloader.cleanupForLaunch(app, BuildConfig.VERSION_NAME)
                val checked = UpdateChecker.check(BuildConfig.VERSION_NAME)
                when (checked) {
                    is UpdateResult.Available -> UpdateDownloader.cleanupForCheck(
                        app,
                        BuildConfig.VERSION_NAME,
                        checked.latest,
                        checked.assetSize,
                    )
                    UpdateResult.Current -> UpdateDownloader.cleanupForCheck(
                        app,
                        BuildConfig.VERSION_NAME,
                        latest = null,
                        expected = 0,
                    )
                    UpdateResult.Failed -> Unit
                }
                checked
            }
            _update.value = when (result) {
                is UpdateResult.Available -> {
                    // An ignored release stays quiet on launch. The About button
                    // is an explicit question, so a manual check still shows it.
                    if (!manual && settings.ignoredUpdate == result.latest) {
                        UpdateState()
                    } else {
                        UpdateState(
                            available = result,
                            downloaded = UpdateDownloader.complete(
                                UpdateDownloader.dir(app),
                                result.latest,
                                result.assetSize,
                            ) != null,
                        )
                    }
                }
                UpdateResult.Current -> UpdateState(status = if (manual) "Up to date." else null)
                UpdateResult.Failed -> UpdateState(status = if (manual) "Could not check for updates." else null)
            }
        }
    }

    /** "Ignore this update": this tag stays quiet until a newer one is out. */
    fun ignoreUpdate() {
        val latest = _update.value.available?.latest ?: return
        settings.ignoredUpdate = latest
        _update.value = _update.value.copy(available = null, downloadProgress = null, notice = null)
    }

    /** "Remind me later": this launch only; the next launch asks again. */
    fun dismissUpdate() {
        _update.value = _update.value.copy(available = null, downloadProgress = null, notice = null)
    }

    /**
     * Downloads the release APK once, then hands it to Android's installer.
     *
     * The file lives in the app's private `filesDir/Updates/` and is resumed,
     * not re-fetched: a cancelled installer, a dismissed window or a killed
     * app leaves the APK (or its `.part`) in place, and the button reads
     * *Update downloaded, install now* until it is installed. The installer is
     * the user's confirmation step; the app never replaces itself quietly.
     * "Install unknown apps" has to be allowed for Lemon MTL first, so that
     * check opens the system page and says why.
     */
    fun downloadAndInstallUpdate() {
        val available = _update.value.available ?: return
        val app = getApplication<Application>()
        val dir = UpdateDownloader.dir(app)
        val existing = UpdateDownloader.complete(dir, available.latest, available.assetSize)
        if (existing != null) {
            _update.update { it.copy(downloaded = true, notice = null) }
            if (!ApkInstaller.canInstall(app)) {
                _update.update {
                    it.copy(notice = "Allow Lemon MTL to install apps, then tap **Install now** again.")
                }
                ApkInstaller.openInstallPermission(app)
                return
            }
            if (!ApkInstaller.install(app, existing)) {
                _update.update { it.copy(notice = "No app could open the installer. Tap **Install now** again.") }
            }
            return
        }
        if (updateInstallJob?.isActive == true) return
        if (!ApkInstaller.canInstall(app)) {
            _update.update {
                it.copy(notice = "Allow Lemon MTL to install apps, then tap **Download and install now** again.")
            }
            ApkInstaller.openInstallPermission(app)
            return
        }
        ProcessingService.start(app, "Lemon MTL · Update", "Downloading **${available.latest}**", stoppable = false)
        val startedAt = System.currentTimeMillis()
        updateInstallJob = viewModelScope.launch {
            try {
                _update.update { it.copy(downloadProgress = 0f, notice = null) }
                var lastNotice = -1
                val file = runCatching {
                    withContext(Dispatchers.IO) {
                        UpdateDownloader.download(
                            dir = dir,
                            version = available.latest,
                            url = available.assetUrl.ifBlank { UpdateChecker.APK_URL },
                            expected = available.assetSize,
                        ) { fraction ->
                            _update.update { it.copy(downloadProgress = fraction) }
                            val percent = (fraction * 100).toInt()
                            // A notification per 5 %, not per 64 KB chunk.
                            if (percent / 5 != lastNotice) {
                                lastNotice = percent / 5
                                notifyProgress(
                                    "Lemon MTL · Update",
                                    "Downloading **${available.latest}** · $percent%",
                                    percent,
                                )
                            }
                        }
                    }
                }.getOrElse { error ->
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    _update.update {
                        it.copy(
                            downloadProgress = null,
                            notice = "Download paused: ${error.message ?: "check the connection"}. " +
                                "Tap **Download and install now** to resume.",
                        )
                    }
                    playChime()
                    return@launch
                }
                _update.update { it.copy(downloadProgress = null, downloaded = true) }
                // The installer is an activity, and Android refuses one from a
                // background app. It also only opens while the update window is
                // still up: a window the user dismissed or ignored means "later",
                // not "install the moment this finishes".
                val windowOpen = _update.value.available?.latest == available.latest
                if (windowOpen && AppVisibility.visible) {
                    if (!ApkInstaller.install(app, file)) {
                        _update.update { it.copy(notice = "The update is downloaded; tap **Install now**.") }
                    }
                } else {
                    playCompletion("Update **${available.latest}** downloaded", startedAt)
                }
            } finally {
                updateInstallJob = null
                stopServiceIfIdle()
            }
        }
    }

    // ---- settings ---------------------------------------------------------

    private var instructionsJob: Job? = null
    /** The newest write of a chapter's own profile, joined before a run (1.235). */
    private var projectInstructionsJob: Job? = null
    /** The newest write of the chapter's second profile, joined with it (1.329). */
    private var secondInstructionsJob: Job? = null
    /** A `This project` profile switch whose scene write is still in flight (1.415). */
    private var profileSwitchJob: Job? = null
    /** Opportunistic filing of legacy own guidance on open, joined before a run (1.415). */
    private var adoptGuidanceJob: Job? = null
    /**
     * Serialises guidance file writes, so the write a reload waits for is the
     * last one, not whichever IO thread finished first (1.235). Kotlin's mutex
     * is fair: writers take it in the order they asked.
     */
    private val instructionWrites = kotlinx.coroutines.sync.Mutex()

    fun updateSettings(transform: (SettingsState) -> SettingsState) {
        val previous = _settings.value
        val requested = transform(previous)
        // Switching the primary to a candidate already in the fallback list
        // swaps their places instead of duplicating it (1.540).
        val oldPrimary = ProviderFallback(previous.provider, previous.geminiModel)
        val newPrimary = ProviderFallback(requested.provider, requested.geminiModel)
        val next = if (oldPrimary != newPrimary) {
            val swapped = Providers.swapPrimaryWithFallback(oldPrimary, newPrimary, requested.fallbackEntries)
            if (swapped != requested.fallbackEntries) requested.copy(fallbackEntries = swapped) else requested
        } else requested
        if (next.instructions != previous.instructions && previous.instructionProfile.isNotBlank() &&
            blockLocked("editing the profile", profileLockKeys(setOf(previous.instructionProfile)))
        ) {
            return
        }
        // Settings on `None` has no profile file to hold guidance, so its text
        // stays blank (1.573).
        val normalized = if (next.instructionProfile.isBlank() && next.instructions.isNotEmpty()) {
            next.copy(instructions = "")
        } else {
            next
        }
        val instructionsChanged = normalized.instructions != previous.instructions
        val activeProfile = normalized.instructionProfile
        val activeText = normalized.instructions
        val withMeta = if (instructionsChanged && activeProfile.isNotBlank()) {
            normalized.copy(
                instructionWords = normalized.instructionWords + (activeProfile to wordCount(activeText)),
                instructionRevision = previous.instructionRevision + 1,
            )
        } else {
            normalized
        }
        _settings.value = withMeta
        // Only what changed is written: a field that updates per keystroke used
        // to rewrite every preference (and the instructions file) each time.
        if (next.theme != previous.theme) settings.theme = next.theme
        if (next.palette != previous.palette) settings.palette = next.palette
        if (next.settingsTab != previous.settingsTab) settings.settingsTab = next.settingsTab
        if (next.projectSort != previous.projectSort) {
            settings.projectSortName = next.projectSort.name
            // Re-order what is already in hand: a trip to disk would only read
            // the same projects back, and the list would jump a frame later.
            _state.update {
                it.copy(
                    projects = next.projectSort.sorted(it.projects),
                    groups = next.projectSort.sortedGroups(it.groups),
                )
            }
        }
        if (next.archiveSort != previous.archiveSort) settings.archiveSortName = next.archiveSort.name
        if (next.adoptSort != previous.adoptSort) settings.adoptSortName = next.adoptSort.name
        if (next.trashSort != previous.trashSort) settings.trashSortName = next.trashSort.name
        if (next.instructionTrashSort != previous.instructionTrashSort) {
            settings.instructionTrashSortName = next.instructionTrashSort.name
        }
        if (next.instructionSort != previous.instructionSort) {
            settings.instructionSortName = next.instructionSort.name
        }
        if (next.fontSort != previous.fontSort) settings.fontSortName = next.fontSort.name
        if (next.sourceLanguage != previous.sourceLanguage) settings.sourceLanguage = next.sourceLanguage
        if (next.targetLanguage != previous.targetLanguage) settings.targetLanguage = next.targetLanguage
        if (instructionsChanged) {
            settings.instructions = activeText
            if (activeProfile.isNotBlank()) {
                // The shared cache moves at once so every project pinned to this
                // profile sees the edit without a reload (1.573). An explicit edit
                // is allowed to replace a profile whose last read failed;
                // automatic writes never do.
                val previousText = synchronized(profileTexts) { profileTexts[activeProfile] }
                val previouslyFailed = profileFailed(activeProfile)
                clearProfileFailure(activeProfile)
                synchronized(profileTexts) { profileTexts[activeProfile] = activeText }
                // The field is the one setting typed character by character; the
                // profile file is written once the typing pauses.
                instructionsJob?.cancel()
                instructionsJob = viewModelScope.launch {
                    delay(300)
                    val result = withContext(Dispatchers.IO) {
                        instructionWrites.withLock {
                            projects.writeInstructionsResult(activeProfile, activeText, createIfMissing = false)
                        }
                    }
                    if (result != InstructionWrite.WRITTEN) {
                        synchronized(profileTexts) {
                            if (profileTexts[activeProfile] == activeText) {
                                if (previousText != null) {
                                    profileTexts[activeProfile] = previousText
                                } else {
                                    profileTexts.remove(activeProfile)
                                }
                            }
                        }
                        if (previouslyFailed) {
                            synchronized(profileTexts) { profileReadFailures.add(activeProfile) }
                        }
                        reportProfileWriteFailure(result)
                    }
                }
            }
        }
        if (next.instructionProfile != previous.instructionProfile) {
            settings.instructionProfile = next.instructionProfile
        }
        if (next.untitledProfileCounter != previous.untitledProfileCounter) {
            settings.untitledProfileCounter = next.untitledProfileCounter
        }
        if (next.provider != previous.provider ||
            next.fallbackEntries != previous.fallbackEntries ||
            next.fallbackEnabled != previous.fallbackEnabled
        ) {
            settings.setProviderSelection(
                next.provider,
                next.fallbackEntries,
                next.fallbackEnabled,
            )
        }
        if (next.customEndpoints != previous.customEndpoints) {
            settings.setCustomEndpoints(next.customEndpoints)
        }
        if (next.favoriteProviders != previous.favoriteProviders) {
            settings.favoriteProviders = next.favoriteProviders.joinToString(",")
        }
        if (next.geminiKey != previous.geminiKey) settings.setKey(next.provider, next.geminiKey)
        if (next.geminiModel != previous.geminiModel) settings.setModel(next.provider, next.geminiModel)
        if (next.geminiModels != previous.geminiModels) settings.setModels(next.provider, next.geminiModels)
        if (next.providerBaseUrl != previous.providerBaseUrl) {
            settings.setBase(next.provider, next.providerBaseUrl)
        }
        if (next.allowInsecureSsl != previous.allowInsecureSsl) {
            settings.setInsecureSsl(next.provider, next.allowInsecureSsl)
        }
        if (next.favoriteModels != previous.favoriteModels) {
            settings.setFavoriteModels(next.provider, next.favoriteModels)
        }
        if (next.reasoning != previous.reasoning) settings.setReasoning(next.provider, next.reasoning)
        if (next.notificationSound != previous.notificationSound) {
            settings.notificationSound = next.notificationSound
        }
        if (next.notificationVolume != previous.notificationVolume) {
            settings.notificationVolume = next.notificationVolume
        }
        if (next.sendPageImage != previous.sendPageImage) settings.sendPageImage = next.sendPageImage
        if (next.showSourceIfEmpty != previous.showSourceIfEmpty) {
            settings.showSourceIfEmpty = next.showSourceIfEmpty
        }
        if (next.textThreshold != previous.textThreshold) settings.textThreshold = next.textThreshold
        if (next.bubbleThreshold != previous.bubbleThreshold) settings.bubbleThreshold = next.bubbleThreshold
        if (next.panelThreshold != previous.panelThreshold) settings.panelThreshold = next.panelThreshold
        if (next.detectorModel != previous.detectorModel) {
            settings.detectorModel = next.detectorModel
            // The banner and the download list follow the selection: switching
            // to a detector that is not installed should say so at once.
            refreshModelState()
        }
        if (next.ocrModel != previous.ocrModel) {
            settings.ocrModel = next.ocrModel
            refreshModelState()
        }
        if (next.inpaintModel != previous.inpaintModel) {
            settings.inpaintModel = next.inpaintModel
            refreshModelState()
        }
        if (next.maskModel != previous.maskModel) {
            settings.maskModel = next.maskModel
            refreshModelState()
        }
        if (next.maskDilation != previous.maskDilation) {
            settings.maskDilation = next.maskDilation
        }
        if (next.maskDilationOneRun != previous.maskDilationOneRun) {
            settings.maskDilationOneRun = next.maskDilationOneRun
        }
        if (next.maskDilationPending != previous.maskDilationPending) {
            settings.maskDilationPending = next.maskDilationPending
        }
        if (next.arrowStep != previous.arrowStep) {
            settings.arrowStep = next.arrowStep
        }
        if (next.rotateStep != previous.rotateStep) {
            settings.rotateStep = next.rotateStep
        }
        if (next.fontSizeStep != previous.fontSizeStep) {
            settings.fontSizeStep = next.fontSizeStep
        }
        if (next.fontSizePivot != previous.fontSizePivot) {
            settings.fontSizePivot = next.fontSizePivot
        }
        if (next.borderWidthStep != previous.borderWidthStep) {
            settings.borderWidthStep = next.borderWidthStep
        }
        if (next.autoSecondaryProfile != previous.autoSecondaryProfile) {
            settings.autoSecondaryProfile = next.autoSecondaryProfile
        }
        if (next.bubbleModel != previous.bubbleModel) {
            settings.bubbleModel = next.bubbleModel
            refreshModelState()
        }
        if (next.autoFitToBubble != previous.autoFitToBubble) {
            settings.autoFitToBubble = next.autoFitToBubble
            // The bubble model is only needed when the pass is on, so the
            // missing-model count changes with the toggle.
            refreshModelState()
        }
        if (next.bubbleFitPercent != previous.bubbleFitPercent) {
            settings.bubbleFitPercent = next.bubbleFitPercent
        }
        if (next.threadMode != previous.threadMode) settings.threadModeName = next.threadMode.name
        if (next.persistHistory != previous.persistHistory) {
            settings.persistHistory = next.persistHistory
            if (next.persistHistory) {
                // Turning it on mid-project must still write what is already on
                // the undo stack; a close with nothing recorded would otherwise
                // save nothing and the arrows would come back empty. A redo
                // stack alone counts too: a restored session can hold one.
                if (history.undoDepth > 0 || history.redoDepth > 0) historyDirty = true
            } else {
                // Stop writing, but do not delete anything now: history is
                // purged when the app is closed entirely, not on a toggle.
                historyDirty = false
            }
        }
        if (next.exportHistory != previous.exportHistory) settings.exportHistory = next.exportHistory
        if (next.fontStack != previous.fontStack) {
            // The state holds the derived chain (favourites + tail + system);
            // only the tail is stored, or an unstarred favourite would stay in
            // the fallback chain for ever.
            val tail = next.fontStack.filter { it !in next.favoriteFonts && it != Fonts.SYSTEM }
            settings.fontStack = tail.joinToString(",")
        }
        if (next.brushSize != previous.brushSize) settings.brushSize = next.brushSize
        if (next.eraserSize != previous.eraserSize) settings.eraserSize = next.eraserSize
        if (next.removeSize != previous.removeSize) settings.removeSize = next.removeSize
        if (next.brushColor != previous.brushColor) settings.brushColor = next.brushColor
        if (next.exportTreeUri != previous.exportTreeUri) settings.exportTreeUri = next.exportTreeUri
        if (next.exportFormat != previous.exportFormat) settings.exportFormat = next.exportFormat
        if (next.exportImageFormat != previous.exportImageFormat) {
            settings.exportImageFormat = next.exportImageFormat
        }
        if (next.exportQuality != previous.exportQuality) settings.exportQuality = next.exportQuality
        if (next.exportArchiveAsZip != previous.exportArchiveAsZip) {
            settings.exportArchiveAsZip = next.exportArchiveAsZip
        }
        if (next.removeOriginalName != previous.removeOriginalName) {
            settings.removeOriginalName = next.removeOriginalName
        }
        if (next.exportNameDigits != previous.exportNameDigits) {
            settings.exportNameDigits = next.exportNameDigits
        }
        if (next.forceTextStyle != previous.forceTextStyle) settings.forceTextStyle = next.forceTextStyle
        if (next.defaultFont != previous.defaultFont) settings.defaultFont = next.defaultFont
        if (next.defaultTextColor != previous.defaultTextColor) {
            settings.defaultTextColor = next.defaultTextColor
        }
        if (next.defaultBorderColor != previous.defaultBorderColor) {
            settings.defaultBorderColor = next.defaultBorderColor
        }
        if (next.defaultBorderWidth != previous.defaultBorderWidth) {
            settings.defaultBorderWidth = next.defaultBorderWidth
        }
        if (next.minFontSize != previous.minFontSize) settings.minFontSize = next.minFontSize
        if (next.removeCombinedBoxes != previous.removeCombinedBoxes) {
            settings.removeCombinedBoxes = next.removeCombinedBoxes
        }
        if (next.combinedBoxCoverage != previous.combinedBoxCoverage) {
            settings.combinedBoxCoverage = next.combinedBoxCoverage
        }
        if (next.keepScreenOn != previous.keepScreenOn) {
            settings.keepScreenOn = next.keepScreenOn
        }
        if (next.skipFailedPages != previous.skipFailedPages) {
            settings.skipFailedPages = next.skipFailedPages
        }
        if (next.showTextBorders != previous.showTextBorders) {
            settings.showTextBorders = next.showTextBorders
        }
        if (next.cleanupOpacityView != previous.cleanupOpacityView) {
            settings.cleanupOpacityView = next.cleanupOpacityView
        }
        if (next.maskOpacityView != previous.maskOpacityView) {
            settings.maskOpacityView = next.maskOpacityView
        }
        if (next.cleanupOpacityEraser != previous.cleanupOpacityEraser) {
            settings.cleanupOpacityEraser = next.cleanupOpacityEraser
        }
        if (next.cleanupOpacityRemove != previous.cleanupOpacityRemove) {
            settings.cleanupOpacityRemove = next.cleanupOpacityRemove
        }
        if (next.maskOpacityEraser != previous.maskOpacityEraser) {
            settings.maskOpacityEraser = next.maskOpacityEraser
        }
        if (next.maskOpacityRemove != previous.maskOpacityRemove) {
            settings.maskOpacityRemove = next.maskOpacityRemove
        }
        if (next.favoriteFonts != previous.favoriteFonts) {
            settings.favoriteFonts = next.favoriteFonts.joinToString(",")
        }
        if (next.localFonts != previous.localFonts) {
            settings.localFonts = next.localFonts.joinToString("\n") {
                "${it.id}|${it.label}|${it.file}"
            }
            val fonts = next.localFonts
            viewModelScope.launch(Dispatchers.IO) { projects.writeFontManifest(fonts) }
        }
        FontCatalog.update(next.localFonts)
        // The open project is not touched: guidance, like the language pair, is
        // the chapter's once chosen, and a chapter that follows Settings
        // resolves `settings.instructions` at run time. Copying the Settings
        // text into the scene here overwrote a chapter that had guidance of its
        // own with whatever was typed in Settings → Translation (1.205).
    }

    /** Writes the active instructions profile now, skipping the typing debounce. */
    private fun writeInstructionsNow() {
        val state = _settings.value
        // Settings on `None` has no profile file to flush (1.573).
        if (state.instructionProfile.isBlank()) return
        // A profile that failed to read is never written back with stale or
        // empty text; a missing one is not recreated by a close-time flush.
        if (profileFailed(state.instructionProfile)) return
        val profileKey = PROFILE_LOCK_PREFIX + state.instructionProfile
        val locked = _state.value.activity.any {
            (it.state == ActivityState.RUNNING || it.state == ActivityState.QUEUED) &&
                profileKey in it.locks
        }
        if (locked) {
            PipelineLog.line("instructions: ${state.instructionProfile} is in use; not saving on exit")
            return
        }
        val saved = runCatching {
            projects.writeInstructions(
                state.instructionProfile,
                state.instructions,
                createIfMissing = false,
            )
        }.getOrDefault(false)
        if (!saved) {
            PipelineLog.line("instructions: could not save ${state.instructionProfile} on exit")
        }
    }

    /** Clears the export folder and gives up the persisted URI grant with it. */
    fun resetExportFolder() {
        val previous = _settings.value.exportTreeUri
        updateSettings { it.copy(exportTreeUri = "") }
        if (previous.isNotBlank()) {
            runCatching {
                getApplication<Application>().contentResolver.releasePersistableUriPermission(
                    android.net.Uri.parse(previous),
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
        }
    }

    private fun translator(): Translator {
        val provider = _settings.value.provider
        val local = _settings.value.customEndpoints.firstOrNull { it.id == provider }?.local == true
        return Translation.create(
            provider,
            _settings.value.geminiKey.cleanCredential(),
            _settings.value.geminiModel,
            _settings.value.providerBaseUrl.cleanCredential(),
            session = settings.opencodeSession(),
            local = local,
            insecureSsl = local && _settings.value.allowInsecureSsl,
        )
    }

    /** Reloads SettingsState from preferences, keeping runtime instruction state. */
    private fun applyProviderState() {
        val previous = _settings.value
        _settings.value = readSettings().copy(
            instructionProfiles = previous.instructionProfiles,
            instructionProfilesLoaded = previous.instructionProfilesLoaded,
            instructionTrash = previous.instructionTrash,
            instructionImportPending = previous.instructionImportPending,
            instructionImportDismissed = previous.instructionImportDismissed,
            instructionRevision = previous.instructionRevision,
            instructionCreated = previous.instructionCreated,
        )
        reloadInstructions()
    }

    /**
     * Picks the main provider from the main window. The saved fallback rows
     * and whether fallback is enabled stay as they are; re-selecting the
     * current provider is a no-op and the window still closes.
     */
    fun selectProvider(id: String) {
        val clean = id.trim()
        if (clean.isEmpty()) return
        val state = _settings.value
        if (clean == state.provider) return
        // Picking a provider + its model that already sits in the fallback list
        // swaps the old primary into that slot instead of duplicating it (1.540).
        val oldPrimary = ProviderFallback(state.provider, state.geminiModel)
        val newPrimary = ProviderFallback(clean, settings.model(clean))
        val fallbacks = Providers.swapPrimaryWithFallback(oldPrimary, newPrimary, state.fallbackEntries)
        settings.setProviderSelection(clean, fallbacks, state.fallbackEnabled)
        applyProviderState()
    }

    /** Toggles fallback. Off resets the primary to the default provider with its default model. */
    fun setFallbackEnabled(enabled: Boolean) {
        val state = _settings.value
        if (enabled) {
            val primary = state.provider.ifBlank { Provider.DEFAULT.id }
            settings.setProviderSelection(primary, state.fallbackEntries, true)
        } else {
            settings.setModel(Provider.DEFAULT.id, Provider.DEFAULT.defaultModel)
            settings.setProviderSelection(Provider.DEFAULT.id, state.fallbackEntries, false)
        }
        applyProviderState()
    }

    /** Adds a fallback step with its own model; the same provider may appear again. */
    fun addFallbackProvider(providerId: String, model: String) {
        val state = _settings.value
        val entry = ProviderFallback(providerId.trim(), model.trim())
        if (entry.providerId.isEmpty() || entry in state.fallbackEntries) return
        settings.setProviderSelection(state.provider, state.fallbackEntries + entry, state.fallbackEnabled)
        applyProviderState()
    }

    fun removeFallbackProvider(entry: ProviderFallback) {
        val state = _settings.value
        if (entry !in state.fallbackEntries) return
        settings.setProviderSelection(
            state.provider,
            state.fallbackEntries.filterNot { it == entry },
            state.fallbackEnabled,
        )
        applyProviderState()
    }

    fun reorderFallbackProviders(entries: List<ProviderFallback>) {
        val state = _settings.value
        val current = state.fallbackEntries
        val ordered = entries.filter { it in current }.distinct()
        val next = ordered + current.filterNot { it in ordered }
        if (next == current) return
        settings.setProviderSelection(state.provider, next, state.fallbackEnabled)
        applyProviderState()
    }

    /** Replaces one saved fallback's model after its config window saves. */
    fun updateFallbackProvider(previous: ProviderFallback, model: String) {
        val state = _settings.value
        val index = state.fallbackEntries.indexOf(previous)
        if (index < 0) return
        val next = state.fallbackEntries.toMutableList()
        next[index] = previous.copy(model = model.trim())
        settings.setProviderSelection(state.provider, next.distinct(), state.fallbackEnabled)
        applyProviderState()
    }

    /** The stored configuration for one provider, read when its config modal opens. */
    fun providerSetup(id: String): ProviderSetup = ProviderSetup(
        key = settings.key(id),
        model = settings.model(id),
        baseUrl = settings.base(id),
        models = settings.models(id),
    )

    /**
     * Saves the key, model and (for a custom endpoint) base URL selected in the
     * config modal. [updateProviderModel] is false when the modal is adding a
     * fallback for the main provider itself, so the fallback's model does not
     * overwrite the main provider's model.
     */
    fun saveProviderConfiguration(
        id: String,
        key: String,
        model: String,
        baseUrl: String,
        models: List<String>,
        updateProviderModel: Boolean,
    ) {
        val cleanKey = key.cleanCredential()
        val cleanModel = model.trim()
        val cleanBase = baseUrl.cleanCredential()
        settings.setKey(id, cleanKey)
        if (updateProviderModel) settings.setModel(id, cleanModel)
        settings.setModels(id, models)
        if (Providers.needsBaseUrl(id)) settings.setBase(id, cleanBase)
        val state = _settings.value
        if (state.provider == id) {
            // The main provider's model changed: a matching fallback row swaps
            // with the old primary instead of duplicating the new one (1.540).
            val fallbacks = if (updateProviderModel) {
                val swapped = Providers.swapPrimaryWithFallback(
                    ProviderFallback(state.provider, state.geminiModel),
                    ProviderFallback(id, cleanModel),
                    state.fallbackEntries,
                )
                if (swapped != state.fallbackEntries) {
                    settings.setProviderSelection(state.provider, swapped, state.fallbackEnabled)
                }
                swapped
            } else {
                state.fallbackEntries
            }
            _settings.value = state.copy(
                geminiKey = cleanKey,
                geminiModel = if (updateProviderModel) cleanModel else state.geminiModel,
                geminiModels = models,
                providerBaseUrl = if (Providers.needsBaseUrl(id)) cleanBase else state.providerBaseUrl,
                fallbackEntries = fallbacks,
            )
        }
    }

    /** Fetches a provider's live model list with the key/base typed in its config modal. */
    suspend fun fetchProviderModels(id: String, key: String, baseUrl: String): Result<List<String>> =
        runCatching {
            val local = _settings.value.customEndpoints.firstOrNull { it.id == id }?.local == true
            Translation.create(
                id,
                key.cleanCredential(),
                settings.model(id),
                baseUrl.cleanCredential(),
                session = settings.opencodeSession(),
                local = local,
                insecureSsl = local && settings.insecureSsl(id),
            ).listModels()
        }

    /** Starred models for any provider id, for the provider config window. */
    fun providerFavorites(id: String): Set<String> = settings.favoriteModels(id)

    /** Toggles a model favourite for [id] and refreshes it when [id] is the main provider. */
    fun toggleFavoriteModelFor(id: String, model: String) {
        val favorites = settings.favoriteModels(id)
        val next = if (model in favorites) favorites - model else favorites + model
        settings.setFavoriteModels(id, next)
        if (_settings.value.provider == id) {
            _settings.value = _settings.value.copy(favoriteModels = next)
        }
    }

    fun toggleFavoriteModel(model: String) {
        toggleFavoriteModelFor(_settings.value.provider, model)
    }

    fun testProvider(onResult: (String) -> Unit) {
        viewModelScope.launch {
            val result = runCatching { translator().test() }
            onResult(result.getOrElse { "The connection test failed: ${it.message ?: "unknown error"}" })
        }
    }

    /** Fetches the model list and keeps it, so the picker is filled next launch. */
    fun listModels(onResult: (List<String>, String?) -> Unit) {
        viewModelScope.launch {
            val result = runCatching { translator().listModels() }
            result.onSuccess { models ->
                if (models.isNotEmpty()) updateSettings { it.copy(geminiModels = models) }
                onResult(models, null)
            }.onFailure { error ->
                onResult(_settings.value.geminiModels, error.message ?: "Could not load the model list. Type a model name or try again.")
            }
        }
    }

    // ---- undo / redo ------------------------------------------------------

    fun undo() {
        val project = _state.value.project ?: return
        if (blockReadOnly(project.id)) return
        // A job is writing files: an undo here would save a pre-job snapshot
        // over the pages it just stored (1.528).
        if (_state.value.busy) {
            _state.value = _state.value.copy(
                error = Notice("A process is still running. Wait for it to finish before undoing."),
            )
            return
        }
        val current = HistoryEntry(project, _state.value.selectedTexts.toList())
        val previous = history.undo(current) ?: return
        historyDirty = true
        _state.value = _state.value.copy(
            project = keepRunSettings(previous.project),
            selectedTexts = previous.selected.toSet(),
        )
        syncHistory()
        saveNow()
    }

    fun redo() {
        val project = _state.value.project ?: return
        if (blockReadOnly(project.id)) return
        // Same rule as undo (1.528).
        if (_state.value.busy) {
            _state.value = _state.value.copy(
                error = Notice("A process is still running. Wait for it to finish before redoing."),
            )
            return
        }
        val current = HistoryEntry(project, _state.value.selectedTexts.toList())
        val next = history.redo(current) ?: return
        historyDirty = true
        _state.value = _state.value.copy(
            project = keepRunSettings(next.project),
            selectedTexts = next.selected.toSet(),
        )
        syncHistory()
        saveNow()
    }

    // ---- internals --------------------------------------------------------

    /**
     * A project coming back from the undo stack, with the Processing sheet's
     * settings kept (1.187).
     *
     * The language, the instructions and the run choices are settings: they are
     * saved outside the undo stack, so undoing an edit must not flip a chapter
     * back to the language (or the models, or the guidance) it had when that
     * edit was recorded. The last-open stamp and the translated mark travel
     * with them for the same reason - neither is part of the scene.
     */
    private fun keepRunSettings(restored: Project): Project {
        val now = _state.value.project ?: return restored
        return restored.copy(
            lastUsedAt = now.lastUsedAt,
            translated = now.translated,
            targetLanguage = now.targetLanguage,
            instructions = now.instructions,
            run = now.run,
        )
    }

    private fun recordUndo() {
        _state.value.project?.let { record(HistoryEntry(it, _state.value.selectedTexts.toList())) }
        syncHistory()
    }

    /** One edit on the undo stack, which now differs from what the folder holds. */
    private fun record(entry: HistoryEntry) {
        history.record(entry)
        historyDirty = true
    }

    private fun syncHistory() {
        _state.value = _state.value.copy(
            undoDepth = history.undoDepth,
            redoDepth = history.redoDepth,
        )
    }

    private fun mutateProject(transform: (Project) -> Project): Project? {
        val project = _state.value.project ?: return null
        if (blockReadOnly(project.id)) return null
        record(HistoryEntry(project, _state.value.selectedTexts.toList()))
        val updated = transform(project)
        _state.value = _state.value.copy(project = updated)
        syncHistory()
        scheduleSave(updated)
        return updated
    }

    private fun mutatePage(pageId: String, transform: (Page) -> Page) {
        mutateProject { project ->
            project.copy(pages = project.pages.map { if (it.id == pageId) transform(it) else it })
        }
    }

    /** Applies an edit to the active page; [live] edits skip the undo record. */
    private fun mutateActivePage(live: Boolean = false, transform: (Page) -> Page) {
        val pageId = _state.value.activePageId ?: return
        val project = _state.value.project ?: return
        if (blockReadOnly(project.id)) return
        if (!live) record(HistoryEntry(project, _state.value.selectedTexts.toList()))
        val updated = project.copy(pages = project.pages.map { if (it.id == pageId) transform(it) else it })
        _state.value = _state.value.copy(project = updated, undoDepth = history.undoDepth, redoDepth = history.redoDepth)
        scheduleSave(updated)
    }

    private fun scheduleSave(project: Project) {
        if (isReadOnly(project.id)) return
        val id = project.id
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(350)
            // Write the newest state for the same project: a snapshot taken
            // before a run's page arrived would undo that page when it fired.
            val current = _state.value.project
            writeProject(if (current?.id == id) current else project)
        }
    }

    fun saveNow() {
        val project = _state.value.project ?: return
        if (isReadOnly(project.id)) return
        saveJob?.cancel()
        saveProject(project)
    }

    private fun saveProject(project: Project) {
        saveJob = viewModelScope.launch { writeProject(project) }
    }

    /** Writes the scene; a failure is reported once instead of crashing. */
    private suspend fun writeProject(project: Project) {
        // A background run owns its read-only project's scene, and an
        // archived/trash preview belongs to its source folder (1.490): saving
        // this process's snapshot would overwrite one or write into the other.
        if (isReadOnly(project.id)) return
        withContext(Dispatchers.IO) {
            runCatching { projects.save(project) }.onFailure { error ->
                PipelineLog.line("save ${project.name} failed: ${error.message}")
                _state.update { state ->
                    if (state.error == null) {
                        state.copy(error = Notice("Could not save the project: ${error.message}. Check that phone storage has free space."))
                    } else {
                        state
                    }
                }
            }
        }
    }

    private fun addActivity(entry: ActivityEntry) {
        // Progress callbacks arrive from the pipeline's threads: a read-copy-
        // write could lose a page update made on the main thread at the same
        // moment, so every activity edit is an atomic CAS.
        if (!BackgroundRuns.keepAlive) registerProcessingControls()
        val now = System.currentTimeMillis()
        val started = if (entry.state == ActivityState.RUNNING && entry.activeSince == 0L) {
            entry.copy(activeSince = now)
        } else {
            entry
        }
        _state.update { state -> state.copy(activity = state.activity + started) }
    }

    private var lastNotificationAt = 0L

    /**
     * Notification updates are throttled: OCR and inpainting report hundreds of
     * tiny increments, and each one would otherwise cross a binder.
     */
    private fun notifyProgress(title: String, text: String, progress: Int) {
        val now = System.currentTimeMillis()
        if (now - lastNotificationAt < 500) return
        lastNotificationAt = now
        ProcessingService.update(getApplication(), title, text, progress)
    }

    /** The chime the user picked in Settings > Theme, played on completion (1.424). */
    private fun playCompletion(
        message: String = "Processing finished",
        startedAt: Long = System.currentTimeMillis(),
        failed: Boolean = false,
    ) {
        val elapsed = System.currentTimeMillis() - startedAt
        if (CompletionChime.shouldPlay(AppVisibility.visible, elapsed, failed)) playChime()
        // A background run gets a silent notification too; a muted chime is
        // otherwise the only signal, and there is none.
        if (!AppVisibility.visible) {
            runCatching { ProcessingService.notice(getApplication(), message) }
        }
    }

    private fun playChime() {
        runCatching {
            CompletionSound.play(
                getApplication(),
                _settings.value.notificationSound,
                _settings.value.notificationVolume,
            )
        }
    }

    /**
     * A stage that failed says so: the chosen chime always, because a failure
     * while the phone is out of reach is exactly the case that needs a sound,
     * and the notice (silent, same channel as a finish) when the app is away.
     * The text says which happened; the chime only says "look at me".
     */
    private fun notifyFailure(detail: String, what: String) {
        playChime()
        if (AppVisibility.visible) return
        val reason = detail.trim().ifBlank { "open Lemon MTL to see what happened." }
        runCatching {
            ProcessingService.notice(getApplication(), "$what failed: $reason")
        }
    }

    private fun updateActivity(id: String, transform: (ActivityEntry) -> ActivityEntry) {
        _state.update { state ->
            state.copy(activity = state.activity.map { if (it.id == id) transform(it) else it })
        }
    }

    /** Pending 6 s removals, so a resumed entry cannot be removed mid-run. */
    private val activityDismissals = java.util.concurrent.ConcurrentHashMap<String, Job>()

    /**
     * The inverse a result row can run while it is still up (1.530). Keyed by
     * entry id, so no new stack is needed and dismissing or expiring the row
     * drops its undo with it.
     */
    private val activityUndo = java.util.concurrent.ConcurrentHashMap<String, () -> Unit>()

    /**
     * Puts a finished entry back to work. The failure's delayed removal is
     * cancelled, and a terminal entry restarts from zero; a paused one keeps
     * the progress it already had.
     */
    private fun reviveActivity(id: String, state: ActivityState) {
        activityDismissals.remove(id)?.cancel()
        val now = System.currentTimeMillis()
        updateActivity(id) { entry ->
            val terminal = entry.state == ActivityState.FAILED ||
                entry.state == ActivityState.DONE ||
                entry.state == ActivityState.STOPPED
            val base = if (terminal) {
                entry.copy(
                    state = state,
                    detail = "",
                    progress = 0f,
                    startedAt = now,
                    durationMs = 0L,
                    activeMs = 0L,
                    activeSince = 0L,
                    finishedAt = 0L,
                )
            } else {
                entry.copy(state = state, detail = "")
            }
            base.copy(
                activeSince = if (state == ActivityState.RUNNING) now else base.activeSince,
                activeMs = base.activeMs,
            )
        }
        when (state) {
            ActivityState.RUNNING -> ProcessingService.setPaused(getApplication(), false)
            ActivityState.PAUSED -> ProcessingService.setPaused(getApplication(), true)
            else -> Unit
        }
    }

    /**
     * Ends an entry. [title] replaces the label it started with, which is how
     * an import turns "Importing…" into "Imported" or "Import failed" instead
     * of raising a banner over the list (1.264).
     */
    private fun finishActivity(
        id: String,
        state: ActivityState,
        detail: String,
        title: String? = null,
    ) {
        val now = System.currentTimeMillis()
        updateActivity(id) { entry ->
            val current = if (entry.state == ActivityState.RUNNING && entry.activeSince > 0L) {
                (now - entry.activeSince).coerceAtLeast(0L)
            } else {
                0L
            }
            val activeMs = entry.activeMs + current
            entry.copy(
                state = state,
                detail = detail,
                title = title ?: entry.title,
                durationMs = activeMs,
                activeMs = activeMs,
                activeSince = 0L,
                finishedAt = now,
                progress = 1f,
            )
        }
        activityDismissals.remove(id)?.cancel()
        val job = viewModelScope.launch {
            delay(6000)
            // A result row's Undo expires with the row (1.534): every finished
            // entry goes through here, not only the old addNote timer.
            undoOnActivityExpiry(id)
            // A line revived by Resume is RUNNING/QUEUED again; the old failure
            // timer must not take the bar away from the run it came back from.
            _state.update { current ->
                current.copy(
                    activity = current.activity.filterNot {
                        it.id == id && (it.state == ActivityState.DONE ||
                            it.state == ActivityState.FAILED ||
                            it.state == ActivityState.STOPPED)
                    },
                )
            }
            activityDismissals.remove(id)
            activityUndo.remove(id)
        }
        activityDismissals[id] = job
    }

    /**
     * A name as an activity row shows it. Every row that names one project quotes
     * it, so a name that holds a verb ("Backup deleted") cannot read as the news
     * itself, and a rename cannot change the sentence around it (1.273).
     */
    private fun quoted(name: String): String = "\"${literalText(name)}\""

    /**
     * Opens a tracked operation row (1.534): it starts RUNNING with a progress
     * bar and no Stop (these jobs have no cancel handle), and [finishNote]
     * turns the same row into its Done/Failed result with the old lead line,
     * undo slot and six-second dismissal. Any action that posts a Done row
     * runs through this, so no completed job stays silent while it works.
     */
    private fun startNote(title: String, locks: Set<String> = emptySet()): String {
        val entry = ActivityEntry(
            newId("a"),
            title,
            state = ActivityState.RUNNING,
            progress = 0f,
            stoppable = false,
            pausable = false,
            locks = locks,
        )
        addActivity(entry)
        return entry.id
    }

    /** Reports a tracked operation's progress; the bar never moves backwards. */
    private fun noteProgress(id: String, fraction: Float) {
        val next = fraction.coerceIn(0f, 0.99f)
        updateActivity(id) { entry ->
            if (entry.progress >= next) entry else entry.copy(progress = next)
        }
    }

    /** Per-item progress for a batch: [done] finished out of [total], plus [inner]. */
    private fun noteFraction(id: String, done: Int, total: Int, inner: Float = 0f) {
        if (total > 0) noteProgress(id, (done + inner) / total)
    }

    /**
     * Ends a tracked row: DONE (or FAILED) with [title] as the result line and
     * [undo] offered for six seconds, exactly as the old one-off note did.
     */
    private fun finishNote(
        id: String,
        title: String,
        failed: Boolean = false,
        undo: (() -> Unit)? = null,
    ) {
        if (undo != null) activityUndo[id] = undo
        finishActivity(id, if (failed) ActivityState.FAILED else ActivityState.DONE, "", title)
        if (undo != null) updateActivity(id) { it.copy(undoable = true) }
    }

    /** Ends a tracked row as failed, keeping its result line visible. */
    private fun failNote(id: String, title: String) = finishNote(id, title, failed = true)

    /**
     * Posts a one-off result to the activity bar instead of a banner over the
     * list (1.265): a no-op note or a validation refusal. Work that changes
     * files opens a row with [startNote], shows progress and ends with
     * [finishNote] (1.534). A result clears itself after six seconds.
     */
    private fun addNote(title: String, failed: Boolean = false, undo: (() -> Unit)? = null) {
        finishNote(startNote(title), title, failed, undo)
    }

    /**
     * The one-step undo on a result row (1.530): runs the inverse the row was
     * given and retires it, so the same result cannot be undone twice.
     *
     * Nothing new is invented here - a delete's inverse is [restoreTrash] and an
     * archive's is [restoreArchived], the same paths the bin and the archive
     * window call, which is why a one-tap undo cannot replay a stale scene.
     * A job running now refuses it, on the same rule as the editor's arrows
     * (1.528): the folder has to be still before it moves again.
     */
    fun undoActivity(id: String) {
        val action = activityUndo.remove(id) ?: return
        if (_state.value.busy) {
            // Put it back, so the row still offers the tap once the job ends.
            activityUndo[id] = action
            _state.value = _state.value.copy(
                error = Notice("A process is still running. Wait for it to finish before undoing."),
            )
            return
        }
        dismissActivity(id)
        action()
    }

    /** An entry left up too long loses its undo: the row is about to vanish. */
    private fun undoOnActivityExpiry(id: String) {
        if (activityUndo.remove(id) == null) return
        _state.update { state ->
            state.copy(
                activity = state.activity.map {
                    if (it.id == id) it.copy(undoable = false) else it
                },
            )
        }
    }

    /**
     * A job's `finally`: an entry still RUNNING means its job was cancelled
     * without a finish path, and a strip line that never leaves is worse than
     * one that says Stopped.
     */
    private fun settleActivity(id: String) {
        val entry = _state.value.activity.firstOrNull { it.id == id } ?: return
        if (entry.state == ActivityState.RUNNING) finishActivity(id, ActivityState.STOPPED, "Stopped")
    }

    fun dismissActivity(id: String) {
        activityDismissals.remove(id)?.cancel()
        // A row the user closed cannot be undone from (1.530).
        activityUndo.remove(id)
        _state.update { state -> state.copy(activity = state.activity.filterNot { it.id == id }) }
    }

    /** Consumes [expected] only if it is still the current message notice (1.471). */
    fun consumeMessage(expected: Notice) {
        _state.update { state ->
            state.copy(message = clearIfSame(state.message, expected))
        }
    }

    /** Consumes [expected] only if it is still the current error notice (1.471). */
    fun consumeError(expected: Notice) {
        _state.update { state ->
            state.copy(error = clearIfSame(state.error, expected))
        }
    }

    /**
     * Atomically clears the exact notices the banner tracked when it was
     * dismissed (`BannerState.latestMessage`/`latestError`), so an older
     * hidden notice does not linger and a notice arriving after that snapshot
     * survives (1.471, 1.472).
     */
    fun dismissNotices(expectedMessage: Notice?, expectedError: Notice?) {
        _state.update { state ->
            state.copy(
                message = clearIfSame(state.message, expectedMessage),
                error = clearIfSame(state.error, expectedError),
            )
        }
    }

    fun pageBitmap(page: Page): Bitmap? {
        val project = _state.value.project ?: return null
        return projects.pageBitmap(project.id, page)
    }

    fun cleanupBitmap(page: Page): Bitmap? {
        val project = _state.value.project ?: return null
        return projects.cleanupBitmap(project.id, page)
    }

    /** The page's mask, for the Properties mask layer's eye. */
    fun maskBitmap(page: Page): Bitmap? {
        val project = _state.value.project ?: return null
        return projects.maskBitmap(project.id, page)
    }

    fun logs(): List<String> = PipelineLog.snapshot()

    /**
     * Writes the undo stack into the project folder, when persistence is on.
     *
     * Called when a project closes, when the app is backgrounded (so a kill
     * while backgrounded loses at most the last second) and by the export
     * sheet's "include undo history". A stack that did not change writes
     * nothing, so passing through Settings and back costs no I/O.
     */
    fun saveHistory() {
        val project = _state.value.project ?: return
        if (isReadOnly(project.id)) return
        if (!_settings.value.persistHistory) return
        if (clearingHistory) return
        if (!historyDirty) return
        historyDirty = false
        val snapshot = historySnapshot()
        historyWriteJob = viewModelScope.launch(Dispatchers.IO) {
            runCatching { historyStore.write(project, snapshot) }.onFailure { error ->
                historyDirty = true
                PipelineLog.line("history: could not write ${project.name}: ${error.message}")
            }
        }
    }

    /**
     * Deletes every saved undo history folder on disk and clears what would
     * write one back: the open project's undo stack, the closed projects kept
     * in this session, and the dirty flag (1.368). A Toast says it finished.
     */
    fun clearUndoHistoryFiles() {
        if (clearingHistory) return
        // Clearing walks every history folder, so every active project is in
        // use for as long as it runs (1.536).
        val locks = lockKeys(
            _state.value.projects.map { it.id },
            _state.value.groups.map { it.name },
        )
        if (blockLocked("clearing the undo history", locks)) return
        val note = startNote("Clearing undo history files", locks)
        clearingHistory = true
        historyClearGeneration++
        val previousUndo = history.undoEntries()
        val previousRedo = history.redoEntries()
        val previousDirty = historyDirty
        val previousSession = HashMap(sessionHistory)
        history.clear()
        historyDirty = false
        sessionHistory.clear()
        syncHistory()
        val pending = historyWriteJob
        historyClearJob = viewModelScope.launch {
            val folders = withContext(Dispatchers.IO) {
                runCatching {
                    pending?.join()
                    projects.clearHistoryFiles { f -> noteProgress(note, f) }
                }.getOrElse { error ->
                    PipelineLog.line("history: clear failed (${error.message})")
                    -1
                }
            }
            clearingHistory = false
            if (folders < 0) {
                finishNote(note, "Could not clear the undo history files", failed = true)
                // The disk clear failed; put back the live and session stacks
                // it was about to clear, keeping any edits made meanwhile (1.400).
                val newUndo = history.undoEntries()
                val newRedo = history.redoEntries()
                // No edit/undo happened while the clear ran? Keep the redo
                // stack too; a new edit clears redo by design.
                val redoToRestore = if (historyDirty) newRedo else previousRedo + newRedo
                history.restore(previousUndo + newUndo, redoToRestore)
                previousSession.forEach { (id, kept) -> sessionHistory.putIfAbsent(id, kept) }
                historyDirty = previousDirty || historyDirty ||
                    previousUndo.isNotEmpty() || previousRedo.isNotEmpty()
                syncHistory()
                _state.value = _state.value.copy(error = Notice("Could not clear the undo history files."))
                Toast.makeText(getApplication(), "Could not clear the undo history files", Toast.LENGTH_SHORT).show()
            } else {
                finishNote(note, "Cleared undo history files")
                Toast.makeText(getApplication(), "Undo history cleared", Toast.LENGTH_SHORT).show()
            }
            // An edit made while the clear was running gets its fresh history.
            if (historyDirty) saveHistory()
        }
    }

    /**
     * Flushes the open project and the undo histories on the calling thread.
     *
     * `onStop` is the last callback before Android may kill a background
     * process; the async writers above have no guarantee to finish. The project
     * save and the history folders are small enough to write here. Any writer
     * already in flight is waited for first, so an older snapshot cannot land
     * after this one.
     */
    fun flushForBackground() {
        val pendingSave = saveJob
        kotlinx.coroutines.runBlocking {
            kotlinx.coroutines.withTimeoutOrNull(2_000) { pendingSave?.join() }
        }
        val pendingHistory = historyWriteJob
        val pendingHistoryClear = historyClearJob
        kotlinx.coroutines.runBlocking {
            kotlinx.coroutines.withTimeoutOrNull(2_000) { pendingHistory?.join() }
            kotlinx.coroutines.withTimeoutOrNull(2_000) { pendingHistoryClear?.join() }
        }
        val project = _state.value.project?.takeIf { !isReadOnly(it.id) }
        if (project != null) {
            runCatching { projects.save(project) }.onFailure { error ->
                PipelineLog.line("save ${project.name} failed on stop: ${error.message}")
            }
        }
        if (!_settings.value.persistHistory) return
        if (clearingHistory) return
        if (project != null && historyDirty) {
            val snapshot = historySnapshot()
            runCatching { historyStore.write(project, snapshot) }
                .onSuccess { historyDirty = false }
                .onFailure { error ->
                    PipelineLog.line("history: could not write ${project.name} on stop: ${error.message}")
                }
        }
        for (kept in sessionHistory.values) {
            runCatching { historyStore.write(kept.project, kept.snapshot) }
                .onFailure { error ->
                    PipelineLog.line(
                        "history: could not write ${kept.project.name} on stop: ${error.message}",
                    )
                }
        }
    }

    /** The newest steps of both stacks: what a folder keeps. */
    private fun historySnapshot(): HistorySnapshot = HistorySnapshot(
        undo = history.undoEntries().takeLast(PERSISTED_STEPS),
        redo = history.redoEntries().takeLast(PERSISTED_STEPS),
    )

    /**
     * Writes the projects left earlier in this session, when persistence is on.
     *
     * Called when the app is backgrounded. A project closed a moment ago may
     * still have its folder write in flight, and a process kill would lose it;
     * the session map is the copy that can be written again here.
     */
    fun saveSessionHistories() {
        if (!_settings.value.persistHistory) return
        val pendingClear = historyClearJob
        historyWriteJob = viewModelScope.launch(Dispatchers.IO) {
            // A clear in flight owns these folders; write only once it has
            // finished, and take the map then so a failed clear's restored
            // entries are included (1.400).
            pendingClear?.join()
            if (clearingHistory) return@launch
            val kept = sessionHistory.values.toList()
            if (kept.isEmpty()) return@launch
            for (entry in kept) {
                runCatching { historyStore.write(entry.project, entry.snapshot) }
                    .onFailure { error ->
                        PipelineLog.line(
                            "history: could not write ${entry.project.name}: ${error.message}",
                        )
                    }
            }
        }
    }

    override fun onCleared() {
        // The view-model scope is already cancelled here, so a launched save
        // would never run; write directly. Closing the TFLite interpreters
        // while a native inference is still returning would crash, so they are
        // left to the process when a run was interrupted. The run log is left
        // as it is: the app went away, it did not stop the run.
        val active = synchronized(sessions) {
            sessions.firstOrNull {
                it.id == activeSessionId && it.job?.isActive == true && !it.paused && !it.atGate
            }
        }
        // A run left behind by a swiped task keeps executing in BackgroundRuns. This
        // view model either owns it (active) or was only watching it after a
        // relaunch (keepAlive). Either way the service must stay up.
        val keep = active != null || BackgroundRuns.keepAlive
        val wasRunning = synchronized(sessions) { sessions.any { it.job?.isActive == true } }
        if (active != null) BackgroundRuns.detach(this)
        if (!keep) {
            closing = true
            cancelled = true
            synchronized(sessions) { for (session in sessions) session.job?.cancel() }
        }
        // A paused or queued session is not executing; it keeps its log entry
        // for the next launch, and this view model is gone.
        // The log writer is only kept when this view model owns the executing
        // run; otherwise it would hold a cleared view model for the life of the
        // process.
        if (active == null) runLogWriter?.cancel()
        pageJob?.cancel()
        exportJob?.cancel()
        BackgroundRuns.unwatch(runWatch)
        if (!keep) lemon.mtl.service.ProcessingControls.unregister(this)
        if (!keep) ProcessingService.stop(getApplication())
        clearPendingReplace()
        settings.close()
        // A read-only project belongs to the background run; this view model's
        // snapshot predates its page writes.
        _state.value.project?.takeIf { !isReadOnly(it.id) }
            ?.let { runCatching { projects.save(it) } }
        runCatching { writeInstructionsNow() }
        // The activity is finishing, so this is a full close: with persistence
        // off the stacks go, as on an explicit Close Lemon MTL; with it on, any
        // project closed earlier in the session is written out before the map
        // dies with the scope. A clear in flight owns the files; do not write
        // history back over it (1.400).
        if (!clearingHistory) {
            if (!_settings.value.persistHistory) {
                // A read-only project's history belongs to the background run,
                // or to the archived/trashed folder a preview opened: clearing
                // it here would delete that project's saved undo steps
                // (1.492, fixed in 1.495).
                val ids = sessionHistory.keys.toSet() +
                    listOfNotNull(_state.value.project?.takeIf { !isReadOnly(it.id) }?.id)
                for (id in ids) runCatching { historyStore.clear(id) }
            } else {
                for (kept in sessionHistory.values) {
                    runCatching { historyStore.write(kept.project, kept.snapshot) }
                        .onFailure { error ->
                            PipelineLog.line(
                                "history: could not write ${kept.project.name} on exit: ${error.message}",
                            )
                        }
                }
            }
        }
        sessionHistory.clear()
        if (!keep && !wasRunning) pipeline.close()
        super.onCleared()
    }
}

/** Steps kept in the project folder: 20 is about 300 KB gzipped for a 24-page chapter. */
private const val PERSISTED_STEPS = 20
