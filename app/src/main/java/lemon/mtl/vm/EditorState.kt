package lemon.mtl.vm

import lemon.mtl.ai.CustomEndpoint
import lemon.mtl.ai.GeminiTranslator
import lemon.mtl.ai.Provider
import lemon.mtl.ai.ProviderCandidate
import lemon.mtl.ai.ProviderFallback
import lemon.mtl.ai.Providers
import lemon.mtl.ai.ThreadMode
import lemon.mtl.data.AdoptSort
import lemon.mtl.data.ArchiveSort
import lemon.mtl.data.ProjectRepository
import lemon.mtl.data.InstructionTrashSort
import lemon.mtl.model.ProjectGroup
import lemon.mtl.model.ProjectSort
import lemon.mtl.data.TrashSort
import lemon.mtl.domain.DEFAULT_UNION_COVERAGE
import lemon.mtl.domain.Notice
import lemon.mtl.model.ActivityEntry
import lemon.mtl.model.ActivityState
import lemon.mtl.model.Fonts
import lemon.mtl.model.FontSizePivot
import lemon.mtl.model.FontSort
import lemon.mtl.model.InstructionSort
import lemon.mtl.model.Page
import lemon.mtl.model.Project
import lemon.mtl.model.Scope
import lemon.mtl.model.Stage
import lemon.mtl.model.TextDefaults
import lemon.mtl.model.TextLayer

/** Canvas tools, in the order the bottom bar shows them. */
enum class Tool(val label: String) {
    SELECT("Select"),
    TEXT("Text"),
    BRUSH("Brush"),
    ERASER("Eraser"),
    PICKER("Colour picker"),
    REMOVE("Remove"),
    /** Delete-text-box mode from the run bar's broom button (1.390). */
    BROOM("Broom"),
}

/** A run's state for the open project, or for a project row on the list. */
enum class RunStatus { IDLE, QUEUED, RUNNING, PAUSED }

/** Where a project opened read-only was inspected from (1.490). */
enum class ReadOnlySource {
    ARCHIVED,
    RECYCLE_BIN,

    /**
     * Opened while this session's run is still writing it (1.560). Unlike the
     * other two this clears once the run pauses or finishes and the open scene
     * has been reloaded from disk, so an old snapshot is never saved over it.
     */
    RUNNING,
}

/** Everything the editor screen draws from. */
data class UiState(
    val loading: Boolean = true,
    val projects: List<Project> = emptyList(),
    /** Project groups in Projects/, with their independent translated marks (1.480). */
    val groups: List<ProjectGroup> = emptyList(),
    /** Group name currently open in the project list, or null for root (1.480). */
    val openGroup: String? = null,
    /**
     * A project just created or imported, for the list to scroll to (1.187):
     * a new row lands above whatever the list was showing, and without this it
     * is invisible while the banner says it was made.
     */
    val revealProjectId: String? = null,
    /** Projects waiting in Trash, newest first; see TrashDialog. */
    val trash: List<ProjectRepository.Trashed> = emptyList(),
    /** Finished projects kept in Archived, newest first; see ArchivedDialog. */
    val archived: List<ProjectRepository.Archived> = emptyList(),
    /** Folders in `Projects/` that are not projects yet; see AdoptDialog. */
    val strays: List<ProjectRepository.Adoptable> = emptyList(),
    /** A CSV opened with the app, waiting for the renamer (1.513). */
    val renameCsv: Map<String, String>? = null,
    /** Projects a background run is writing; the editor is view-only for them. */
    val readOnlyProjects: Set<String> = emptySet(),
    /** Set while the open project is being previewed from Archived or the Recycle bin (1.490). */
    val openedReadOnly: ReadOnlySource? = null,
    /** The group a previewed project came from, for the export card (1.524). */
    val openedReadOnlyGroup: String? = null,
    /** An edit was attempted on a read-only project; show the warning. */
    val readOnlyPrompt: Boolean = false,
    /**
     * A switch away from `This project` could not save its guidance to the
     * Recycle bin: the target profile name, shown with the switch-anyway warning.
     */
    val switchProfilePrompt: String? = null,
    val project: Project? = null,
    val activePageId: String? = null,
    /** Pages ticked in the drawer; saved with the project (1.221). */
    val selectedPages: Set<String> = emptySet(),
    val selectedTexts: Set<String> = emptySet(),
    /** A font/border number field has the keyboard; keep the box in view. */
    val sizeEditing: Boolean = false,
    /** Peek at the artwork: text and cleanup overlays are not drawn. */
    val hideAllLayers: Boolean = false,
    /** The persistent mask eye in Properties: a view aid, never an export; only setMaskVisible changes it. */
    val showMask: Boolean = false,
    val tool: Tool = Tool.SELECT,
    /** The open chapter's scope; saved with it (1.218). Current page otherwise. */
    val scope: Scope = Scope.PAGE,
    val stages: Set<Stage> = setOf(
        Stage.DETECTION,
        Stage.MASKING,
        Stage.OCR,
        Stage.INPAINTING,
        Stage.TRANSLATION,
    ),
    val activity: List<ActivityEntry> = emptyList(),
    val running: Boolean = false,
    /** The open project's run, for the wide Run/Pause button. */
    val runStatus: RunStatus = RunStatus.IDLE,
    /** Projects that have a run, for the row indicator on the project list. */
    val runIndicators: Map<String, RunStatus> = emptyMap(),
    /** A run waiting for the "Stop processing?" confirmation. */
    val stopPrompt: String? = null,
    /**
     * A run left behind by a swiped task is still executing: the root shows the
     * finishing screen instead of the editor until it ends. [backgroundRunLabel]
     * is its notification title.
     */
    val backgroundRun: Boolean = false,
    val backgroundRunLabel: String = "",
    val undoDepth: Int = 0,
    val redoDepth: Int = 0,
    val message: Notice? = null,
    val error: Notice? = null,
    /**
     * Remote models (detection, masking, OCR, inpainting and bubble) this
     * install still has to download. Zero when every file is present; the
     * editor works either way. The models are app-wide, so this matches
     * [settingsMissingModels], which fills the Settings slot.
     */
    val missingModels: Int = 0,
    val missingModelBytes: Long = 0,
    /** The same count for the default choice of each stage, for the banner (1.537). */
    val defaultMissingModels: Int = 0,
    val defaultMissingBytes: Long = 0,
    /** The same count for Settings' pickers; the models are app-wide (1.210). */
    val settingsMissingModels: Int = 0,
    val settingsMissingBytes: Long = 0,
    /** Every choice in every stage, for the Download all button. */
    val missingAllModels: Int = 0,
    val missingAllBytes: Long = 0,
    /** 0..1 while a model download runs; null when idle. */
    val modelDownload: Float? = null,
    val modelDownloadLabel: String = "",
    /**
     * True while any model transfer is running, including one a run started.
     * The project page's banner hides for the duration: two progress bars for
     * one download read as two downloads.
     */
    val modelFetching: Boolean = false,
    /** The "download over mobile data?" confirmation is open. */
    val modelPrompt: Boolean = false,
    /** The project page's model banner was dismissed for this launch. */
    val modelBannerDismissed: Boolean = false,
    /**
     * Find & replace is waiting on this choice after one or more fonts could
     * not be downloaded: the font labels to name in the prompt, or null when
     * no prompt is open (1.465).
     */
    val findReplaceFontPrompt: List<String>? = null,
    /** The CSV import is waiting on the fill-empty/overwrite choice (1.475). */
    val csvImportPrompt: CsvImportPrompt? = null,
    /** The Replace images confirmation with its proposed page-to-file mapping (1.547). */
    val replaceImagePrompt: ReplaceImagePrompt? = null,
) {
    val page: Page? get() = project?.pages?.firstOrNull { it.id == activePageId }
    val selectedLayers: List<TextLayer> get() = page?.text?.filter { it.id in selectedTexts } ?: emptyList()

    /**
     * Any job that is reading or writing the app's files: a run (owned here or
     * by a swiped-away task), a page job, an export, an import, a download
     * (1.528).
     *
     * Undo and redo are refused and their arrows dim while this is true. An
     * undo rewrites the open scene from a snapshot taken before the job began
     * and saves it, which would write over the pages a run had just stored -
     * data loss, not a stale view. One derived flag instead of the commands
     * asking they-be-different questions, so the arrows and the refusal cannot
     * disagree. A paused run is not busy: it is waiting, and nothing is being
     * written.
     */
    val busy: Boolean get() {
        if (backgroundRun || running) return true
        // A step that has not started yet writes to no file, but it will within
        // a frame, and an undo landing in between is the race this guards.
        return activity.any {
            it.state == ActivityState.RUNNING || it.state == ActivityState.QUEUED ||
                it.state == ActivityState.PAUSED
        }
    }

    /** Undo is offered only when there is a step to take and nothing is writing. */
    val canUndo: Boolean get() = undoDepth > 0 && !busy

    /** Redo, on the same rule as [canUndo]. */
    val canRedo: Boolean get() = redoDepth > 0 && !busy
}

/** The projects whose CSV import needs the fill-empty/overwrite choice (1.475). */
data class CsvImportPrompt(val projectNames: List<String>)

/** One target page in the Replace images confirmation (1.547). */
data class ReplaceImageEntry(val pagePosition: Int, val pageLabel: String, val fileName: String)

/** The proposed mapping waiting for the user to confirm image replacement (1.547). */
data class ReplaceImagePrompt(
    val entries: List<ReplaceImageEntry>,
    /** "by page id", "by page name" or "in page order". */
    val modeLabel: String,
    /** True when at least one replacement image has different final dimensions (1.549). */
    val dimensionsDiffer: Boolean = false,
    /**
     * True when dimensions differ and every differing image has the same
     * aspect ratio and can be scaled (1.549; unreadable picks are refused
     * before this prompt exists, 1.550).
     */
    val canScale: Boolean = false,
)

/** Persisted preferences, mirrored into Compose state. */
data class SettingsState(
    val theme: String = "system",
    val palette: String = "ocean",
    /** Last Settings tab opened, as a `SettingsTab` name; defaults to Pipeline (1.553). */
    val settingsTab: String = "PIPELINE",
    /** How the project list is ordered; see [ProjectSort]. */
    val projectSort: ProjectSort = ProjectSort.NEWEST,
    /** How the Archived window is ordered; see [ArchiveSort]. */
    val archiveSort: ArchiveSort = ArchiveSort.LAST_ARCHIVED,
    /** How the Adopt window is ordered; see [AdoptSort]. */
    val adoptSort: AdoptSort = AdoptSort.NAME_ASC,
    /** How the project Recycle bin is ordered; see [TrashSort]. */
    val trashSort: TrashSort = TrashSort.NEWEST_DELETED,
    /** How the instruction-profile Recycle bin is ordered; see [InstructionTrashSort]. */
    val instructionTrashSort: InstructionTrashSort = InstructionTrashSort.NEWEST_DELETED,
    /** How the instructions-profile window is ordered; see [InstructionSort]. */
    val instructionSort: InstructionSort = InstructionSort.NAME_ASC,
    /** How the custom-font list is ordered; see [FontSort]. */
    val fontSort: FontSort = FontSort.FAVOURITES,
    val sourceLanguage: String = "Japanese",
    val targetLanguage: String = "English",
    val instructions: String = "",
    /** The instructions profile the text above belongs to. */
    val instructionProfile: String = "Default",
    /** Profiles on disk, by name; the modal lists these. */
    val instructionProfiles: List<String> = emptyList(),
    /**
     * True once the profiles folder has been read at least once (1.376). Before
     * that an empty list means "still loading", not "no profiles".
     */
    val instructionProfilesLoaded: Boolean = false,
    /** Words in each profile, by name, for the profiles window (1.247). */
    val instructionWords: Map<String, Int> = emptyMap(),
    /** Creation time of each profile file, by name; orders newest/oldest (1.414). */
    val instructionCreated: Map<String, Long> = emptyMap(),
    /** The counter behind a new profile's `untitled N`; never reset (1.335). */
    val untitledProfileCounter: Int = 0,
    /** Guidance files the first-grant copy could not move (1.230). */
    val instructionImportPending: List<String> = emptyList(),
    /** The pending-import line was dismissed for this session (1.230). */
    val instructionImportDismissed: Boolean = false,
    /** Deleted profiles in `Trash/Instructions`, for the profiles window (1.222). */
    val instructionTrash: List<ProjectRepository.TrashedInstruction> = emptyList(),
    /**
     * Bumped whenever the profiles folder is read and its text moved (1.235).
     * `profileTexts` is a plain map, so a chapter that points at a profile of
     * its own would otherwise keep the old text on screen when that file was
     * edited outside the app: the map changed, but no state did.
     */
    val instructionRevision: Int = 0,
    val geminiKey: String = "",
    val geminiModel: String = Provider.DEFAULT.defaultModel,
    val geminiModels: List<String> = emptyList(),
    /** Off, low, medium, high or max; Off sends no reasoning setting. */
    val reasoning: String = "off",
    /**
     * The primary provider whose key, model and base URL the fields above hold.
     */
    val provider: String = Provider.DEFAULT.id,
    /** Fallback steps tried after the primary while fallback is enabled. */
    val fallbackEntries: List<ProviderFallback> = emptyList(),
    /** Whether the saved fallback chain is active; saved entries stay when off. */
    val fallbackEnabled: Boolean = false,
    /** Endpoints the user made, in creation order: each is a full provider. */
    val customEndpoints: List<CustomEndpoint> = emptyList(),
    /** Starred provider ids, custom ones included; the picker lists them first. */
    val favoriteProviders: Set<String> = emptySet(),
    /** Base URL used by the Custom provider. */
    val providerBaseUrl: String = "",
    /** Skip HTTPS verification for the selected local endpoint (1.251). */
    val allowInsecureSsl: Boolean = false,
    val favoriteModels: Set<String> = emptySet(),
    /** Completion chime: system sound URI or `default`, and 0..1 volume. */
    val notificationSound: String = "default",
    val notificationVolume: Float = 0.8f,
    val sendPageImage: Boolean = false,
    /**
     * Draw an untranslated layer's source text instead of leaving the box blank.
     * It changes what the canvas and the export show, not the stored scene.
     */
    val showSourceIfEmpty: Boolean = false,
    val textThreshold: Float = 0.25f,
    val bubbleThreshold: Float = 0.5f,
    val panelThreshold: Float = 0.4f,
    /** Which detection model the pipeline builds; an id from [lemon.mtl.ai.StageModels]. */
    val detectorModel: String = "",
    /** Which OCR model the pipeline builds; an id from [lemon.mtl.ai.StageModels]. */
    val ocrModel: String = "",
    /** Which inpainting model the pipeline builds; an id from [lemon.mtl.ai.StageModels]. */
    val inpaintModel: String = "",
    /** Empty means the detector draws its own mask. */
    val maskModel: String = "",
    /** Extra mask growth, in page pixels; 0 keeps the lettering-tight mask. */
    val maskDilation: Int = 0,
    /** The run sheet's "one run": the pending dilation is used once, then reset. */
    val maskDilationOneRun: Boolean = true,
    /** The armed one-run value; -1 means none, and 0 is a real "off". */
    val maskDilationPending: Int = -1,
    /** How far one arrow moves the selected text boxes, in page pixels. */
    val arrowStep: Int = 5,
    /** How far one rotate press turns the selected text boxes, in degrees. */
    val rotateStep: Int = 5,
    /** Points one font size press moves (1.526). */
    val fontSizeStep: Int = 1,
    /** Which edge a font-size change keeps fixed. */
    val fontSizePivot: FontSizePivot = FontSizePivot.CENTER,
    /** Points one outline width press moves (1.526). */
    val borderWidthStep: Int = 1,
    /** Use a profile whose name starts the project name as its secondary profile. */
    val autoSecondaryProfile: Boolean = false,
    /** Which balloon model the auto-fit pass uses; empty is the default model. */
    val bubbleModel: String = "",
    /** One-time auto-fit of a translated box to its balloon. */
    val autoFitToBubble: Boolean = true,
    /** The text box's size as a percentage of the balloon, 50..150. */
    val bubbleFitPercent: Float = 90f,
    val threadMode: ThreadMode = ThreadMode.OFF,
    /**
     * Keep the undo stack in the project folder, so undo and redo survive
     * closing the app. Off by default: it is the project's disk that grows.
     */
    val persistHistory: Boolean = false,
    /** The project archive's "include undo history"; the sheet reopens with it. */
    val exportHistory: Boolean = false,
    val fontStack: List<String> = Fonts.STACK,
    val brushSize: Float = 48f,
    /** The eraser and the remove brush each keep their own (1.343). */
    val eraserSize: Float = 48f,
    val removeSize: Float = 48f,
    val brushColor: Long = 0xFFFFFFFF,
    val exportTreeUri: String = "",
    /** The export sheet reopens with the last format, pixels and quality. */
    val exportFormat: String = "IMAGES",
    val exportImageFormat: String = "PNG",
    val exportQuality: Int = 90,
    /** Write a Comic archive as a .zip; the contents are unchanged. */
    val exportArchiveAsZip: Boolean = false,
    /** Name exported images by page order — no original page name after the number. */
    val removeOriginalName: Boolean = false,
    /** Digits in the page number: 0–4; 0 drops the number and keeps the page name. */
    val exportNameDigits: Int = 3,
    val forceTextStyle: Boolean = true,
    /** The face new text starts in; `Fonts.CCWILDWORDS_LOWER` until changed. */
    val defaultFont: String = Fonts.CCWILDWORDS_LOWER,
    val defaultTextColor: Long = 0xFF000000,
    val defaultBorderColor: Long = 0xFFFFFFFF,
    val defaultBorderWidth: Float = 4f,
    /** Readability floor for auto-fit; 0 keeps the built-in 9 px floor. */
    val minFontSize: Float = 20f,
    /** Draw an outline around every textbox, not only the selected one. */
    val showTextBorders: Boolean = false,
    /**
     * Drop a detected text box that is just the union of two others — `鉛筆`
     * and `くるま` next to `鉛筆くるま`. On by default: the union box is OCR'd
     * as one long line and translated as one, which is never what the page says.
     */
    val removeCombinedBoxes: Boolean = true,
    /** How much of a combined box the smaller pieces must fill for removal. */
    val combinedBoxCoverage: Float = DEFAULT_UNION_COVERAGE,
    /** Hold the display awake while a run or export is working. Off by default. */
    val keepScreenOn: Boolean = false,
    /**
     * Keep going when a stage fails on one page: mark that page and run the
     * next one. On by default; off makes the first failure stop the run.
     */
    val skipFailedPages: Boolean = true,
    /** How strongly the eye's own slider draws the cleanup layer; 0.8 by default. */
    val cleanupOpacityView: Float = 0.8f,
    /** The eye card's own mask level, while it is open (1.349). */
    val maskOpacityView: Float = 0.5f,
    /**
     * The cleanup layer's own level for each filling tool (1.347); the mask
     * below has one too, so the two layers are independent.
     */
    val cleanupOpacityEraser: Float = 0.8f,
    val cleanupOpacityRemove: Float = 0.8f,
    /**
     * The red mask's own level for each filling tool (1.324).
     */
    val maskOpacityEraser: Float = 0.5f,
    /** The same for the remove (inpaint) brush, a level of its own (1.324). */
    val maskOpacityRemove: Float = 0.5f,

    /** Fonts starred in the font picker; they sort to the top. */
    val favoriteFonts: Set<String> = emptySet(),
    /** Font files the user imported. */
    val localFonts: List<lemon.mtl.model.LocalFont> = emptyList(),
    /** Completed runs, newest first, for About → Run timing summary. */
    val runSummaries: List<lemon.mtl.model.RunSummary> = emptyList(),
) {
    /** The active provider chain: primary, then fallbacks only while enabled. */
    val providerChain: List<ProviderCandidate>
        get() = Providers.effectiveChain(provider, fallbackEntries, fallbackEnabled)

    /** Provider ids in the active chain. */
    val providerOrder: List<String>
        get() = providerChain.map { it.providerId }

    /** Saved fallback provider ids, in order. */
    val fallbackProviders: List<String>
        get() = fallbackEntries.map { it.providerId }

    /** What the renderer is told to force, if anything. */
    val textDefaults: TextDefaults
        get() = TextDefaults(
            enabled = forceTextStyle,
            color = defaultTextColor,
            borderColor = defaultBorderColor,
            borderWidth = defaultBorderWidth,
            minFontSize = minFontSize,
            showSourceIfEmpty = showSourceIfEmpty,
        )

    /** The size the paint tool in hand draws with; each keeps its own (1.343). */
    fun brushSizeFor(tool: Tool): Float = when (tool) {
        Tool.ERASER -> eraserSize
        Tool.REMOVE -> removeSize
        else -> brushSize
    }
}
