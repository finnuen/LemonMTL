# AGENTS.md

Lemon MTL for Android: an Android app based on the koharu manga-translation editor.
The editor, the font stack and the renderer are in the APK; every model is a
download, fetched the first time a stage needs it (about 10 MB for AnimeText
YOLO12N, 7 MB for CharSpot nano and 9 MB for Hayai Inpaint Nano - a bigger
model of any stage is a bigger download, and the comic text mask adds 55 MB).
Translation goes through the provider chosen in Settings.
No desktop shell, no companion server.

The app id is `lemon.mtl` and the version line restarted at 1.0 when the app was
renamed. Upstream names stay where they identify upstream products or files: the
`Koharu Layout RF-DETR Seg 2XL` model, `koharu-layout-rfdetr-seg-2xl`, and the
`koharu.rs` / `mayocream/koharu` references. Do not rename those.

## Build, run, test

```powershell
$env:JAVA_HOME="$env:LOCALAPPDATA\Programs\jdk21"
$env:PATH="$env:JAVA_HOME\bin;$env:PATH"

.\gradlew.bat :app:testDebugUnitTest           # pure-logic tests, seconds
.\gradlew.bat -PnoGeminiKey :app:connectedDebugAndroidTest # instrumented tests on a device: inpainting, model fallback, text layout
.\gradlew.bat -PnoGeminiKey :app:assembleDebug # no credential in the APK
```

Output: `app/build/outputs/apk/debug/LemonMTL_v<version>.apk`.
`-PnoGeminiKey` is the release build; a key in `keys.properties` is only for
private builds. Install with:

```powershell
adb install -r -t app\build\outputs\apk\debug\LemonMTL_v<version>.apk
adb shell am start -n lemon.mtl/.MainActivity
```

**Every finished build is copied to the Desktop** as
`E:\User\Desktop\LemonMTL_v<version>.apk`, so the file to sideload is one
click away instead of inside `app\build`. Copy it after `assembleDebug` (and
after `assembleRelease`, which writes to the same name) and say where it went.
**The copy meant to go over an existing install is the release build**: a
debug APK carries the Android debug key, and Android answers *App not
installed as package conflicts with an existing package* when it is offered
over a release-signed install. `keys.properties` must be present, so
`assembleRelease` signs with the same key as every published version; only a
device with no release build on it may take a debug APK.

The APK is about 107 MB; the device adds whatever the chosen pipeline downloads
(about 37 MB for the default set, the 11 MB bubble model included). An emulator
with a 6 GB data partition can still run out of space after a few reinstalls;
`adb shell pm trim-caches 1G` is
usually enough to get one more install.

### Models are not in the repository

`assets/models` carries no weights: LaMa, the detection graphs, the OCR graphs and
the comic text mask are all downloads. Its only files are the Hayai reader's
tokenizer and position table (2 MB, bundled). The
index is `assets/models_remote.json`; its shared `base` is
[huggingface.co/finnuen/lemon-mtl-models](https://huggingface.co/finnuen/lemon-mtl-models)
- the five AnimeText sizes, both CharSpot readers, the PaddleOCR tiers, the
bubble detectors, the layout model, LaMa, Hayai inpainting and
`comic_text_mask_384.onnx` were mirrored there (same bytes, same SHA-256), so a
release does not depend on ModelScope or another author's branch moving. An
entry may also carry `fallbacks` (a list of `{repo, path}` or `{base, path}`
sources tried in order after its primary when a download fails or fails
verification), and only byte-identical upstreams may be listed. The AnimeText
sizes fall back to ModelScope `deepghs/AnimeText_yolo`; CharSpot, PaddleOCR,
Hayai, LaMa and the bubble detectors fall back to their upstream Hugging Face
repositories; `layout.tflite`, `comic_text_mask_384.onnx` and
`paddle_v6_dict_18708.json` have no byte-identical upstream and fall back only
to the release copies. Every entry ends its list with the release assets of
`finnuen/lemon-mtl-models` on GitHub and then GitLab, so a lost mirror or
upstream still has a copy under finnuen's own accounts. `ModelSources.kt`
resolves each entry's ordered URLs and
`ModelLibrary` checks size and SHA-256 on every source before keeping it;
`tools/build_model_manifest.mjs` validates the catalogue and prints the
sources and sizes; it does not rewrite the file.
`hf` comes from `uv tool install huggingface_hub`
(`%USERPROFILE%\.local\bin`), and `hf auth login` uses the browser device flow.

A debug build can be pointed at a local copy instead of Hugging Face, which is
how the download path is tested without waiting on the real CDN:

```powershell
node tools/model_server.mjs "$env:USERPROFILE\Models"   # :8080
.\gradlew.bat -PnoGeminiKey -PmodelBaseUrl=http://10.0.2.2:8080/ :app:assembleDebug
```

`10.0.2.2` is the host from inside the emulator. The downloaded files are named
by hash, so switching the base URL does not invalidate them. With a local base
the app stays local: an entry's own `repo`/`base` and its `fallbacks` are
ignored, so a file missing from the local folder fails instead of quietly
arriving from Hugging Face or ModelScope.

### Release signing

`assembleRelease` signs with the key named in `keys.properties`; without it the
build stops before writing an uninstallable APK rather than producing an
unsigned one. The key lives **outside the repository** (`lemon-mtl-release.jks`,
alias `lemonmtl`), and its path and passwords are the four `release.*` lines in
`keys.properties`:

```
release.storeFile=...
release.keyAlias=lemonmtl
release.storePassword=...
release.keyPassword=...
```

Back the `.jks` up somewhere that is not this machine. It is the app's identity:
lose it and the next release is a different app to every phone that installed
the last one, so updates stop working. `appVersion` is still the only number to
edit — `versionCode` is derived from it (`1.0` -> 10000, `1.2.3` -> 10203), so a
release cannot be cut with a stale code.

Toolchain: Gradle 8.14.8, AGP 8.13.2, Kotlin 2.2.21, `compileSdk`/`targetSdk`
36. The APK ships `arm64-v8a` and `x86_64` only (`ndk.abiFilters`), which keeps
the native libraries from LiteRT and ONNX Runtime to two copies.

Runtime log: `adb logcat -s LemonMTL`, and a file per launch —
`Lemon MTL/logs/run-YYMMDD-HHMMSS.log`, the ten newest kept. About → Logs opens
the current one and its folder (`data/LogFiles.kt`).

## Release notes

`RELEASENOTE.md` at the project root is the body of the next release. It is local
only - never commit it. The body is a bullet list, one bullet per change: a bold
headline on its own line, the explanation on the next line indented two spaces
under the bullet (with no blank line between them), and a blank line between
bullets. Lines are never wrapped mid-sentence.

Write it against the last published release (the `1.365` tag for the 1.366-1.415 cycle):
a fix to a feature added after that release is not a bullet of its own, because
the user never saw the broken version. Fold the final behaviour into the
feature's bullet instead. For example, hiding dates outside date sorts and
keeping project rows stable and centred are one feature bullet, not separate
fixes. Feature and control names in release notes keep backticks, which render
as inline code, matching README.md and AGENTS.md.

`CHANGELOG.md` collects those notes, newest first, one section per version: a
`## Lemon MTL v<version>` line, then that release's bullets in the same format
(bullet on its own line, two-space indented description directly below). It also carries
the build that is not released yet, at the top, so a release prepends its note
and leaves the rest alone. The checksum, the size and the two helper links stay
on the release page and are not part of the changelog section.

## Where things live

| Path | Job |
|---|---|
| `app/build.gradle.kts` | version (both fields), Gemini key injection, output name, `noCompress` for any embedded weight or font asset |
| `assets/models` | no weights: every model is a download, resolved through `ModelLibrary` and checked by size and SHA-256; only the Hayai tokenizer and position table live here |
| `assets/models_remote.json` | the downloaded files' names, sizes and SHA-256, validated by `tools/build_model_manifest.mjs`; each entry may name its own Hugging Face repo (`repo` + `path`), a mirror (`base`), and a `fallbacks` list (`repo`+`path` or `base`+`path`) tried in order by `ModelSources.kt`, each checked by size and SHA-256 |
| `model/ModelLibrary.kt` | downloads those models into `Lemon MTL/Models`, verifies size and hash, reports what is missing |
| `ai/StageModels.kt` | the selectable detection, bubble, OCR, inpainting and masking models: id, stage, engine kind, files, note, licence; the Settings pickers and the download check read it |
| `ai/PageDetector.kt`, `ai/PageOcr.kt` | the two seams `Pipeline` builds against, and the result types they return |
| `ai/AnimeTextDetector.kt` | YOLO12 text-block detection: letterbox, box decode, NMS |
| `ai/BubbleDetector.kt` | the balloon seam and its two engines: the comic text/bubble RT-DETR int8 and the speech-bubble YOLO11n segmenter (boxes only) |
| `ai/CharSpotOcr.kt` | character-spotting OCR: grid preprocessing and the vocabulary read-back |
| `ai/PaddleOcr.kt` | PP-OCRv6: the line detector once per page, CTC per line, lines mapped into the detector's blocks by `domain/OcrLines` |
| `model/Scene.kt` | `Project`, `Page`, `Region`, `TextLayer`, `Typography`; `TextLayer.autoFrame` decides balloon-fitting, `bubbleApplied` marks a box fitted from its balloon, `bubbleBox` is the hidden 100 % bubble frame Apply restores from, and `maskBox` is the hidden detector box; `Page.imageRevision` bumps when a page image is replaced in place so bitmap caches reload (1.547) |
| `model/KoharuFonts.kt` | koharu family/weight/italic ↔ the exact `FontLibrary` face (bundled ids or `hf:`); CJK system families fall back to Adobe Heiti, an unknown face to CC Wild Words |
| `model/ProjectGroup.kt` | a group folder's metadata view (`ProjectGroup`: name from folder, translated, createdAt, lastUsedAt, projectIds, total pages) and `ProjectSort.sortedGroups` (groups sort like projects, pages summed across contained projects) |
| `model/FontLibrary.kt` | the font library: the dataset index, search, on-demand download into `Lemon MTL/Fonts/`, preview cache, `revision` the canvas watches |
| `assets/font_catalog.json` | the library's 1,019 names and sizes, generated by `tools/build_font_catalog.mjs`; no font bytes |
| `model/TextDefaults.kt` | forced colours and border; the global minimum size is a one-time Settings action, not a render floor |
| `domain/` | pure Kotlin: `BoxMath`, `Frames` (`bubbleFrame` gives the bubble fit its 100 % rectangle), `BubbleFit` (the hidden 100 % bubble frame and percentage scaling Detection applies and Apply re-fits), `FontSteps` (the font-size stepper; default one point, Settings supplies `fontSizeStep` since 1.526), `LayerEdits`, `Selection`, `History`, `StageMerge` (what a stage may overwrite), `Untitled` (the import counter), `PageOrder` (the page drawer's moves over the ticked pages), `PageNames` (page image filename shapes and page-id parsing; JVM-tested), `PageImageMapping` (replace-image mapping: page id, unique label, natural order; JVM-tested), `PageScale` (scales page boxes, regions, cleanup rectangles and typography when an image is replaced at another same-ratio resolution; JVM-tested), `FolderLocks` (normalized folder lock keys and path-boundary overlap; JVM-tested), `ScrollBar` (the scroll thumb's geometry, JVM-tested), `GroupSummary` (`groupLanguageSummary`: one target language keeps its full name, several become sorted uppercase BCP-47 tags like `EN, ES, PT-BR`) |
| `domain/Markup.kt` | `literalText` escapes user-supplied names/text before `**...**` copy interpolation or display; `plainCopy` strips markers for notifications and logs |
| `vm/RunSession.kt` | a run's plans, stage flags, per-stage finished keys, completed plans and profile locks (1.539, completed plans 1.561) |
| `vm/BackgroundRuns.kt` | the app-scoped run job/log writer, the swipe hand-off, and Stop for a detached run |
| `render/PageRenderer.kt` | artwork + cleanup + text into one bitmap |
| `render/TextFit.kt` | exact-size box fitting, the one-time minimum, the project bubble re-fit, the crop (bubble boxes crop too, keeping their hidden `bubbleBox`) and the grow-to-fit rule |
| `render/TextLayoutEngine.kt` | wrap and binary-search the font size; the engine's 9 px readability floor |
| `ai/` | detection, OCR, inpainting, `Provider`/`Translation` and the three translator clients, `Pipeline` |
| `ai/TextMaskModel.kt` | `comic-text-mask` on ONNX Runtime: one 384 px letterboxed crop per text box, thresholded into the page mask |
| `ai/InpaintTiles.kt` | mask components and the 512-crop plan (per panel); pure functions, JVM-tested |
| `data/` | `SettingsRepository` (all saved preferences), `SettingsMirror` (their phone-storage copy), `UpdateChecker` (GitHub releases), `ProjectRepository` (projects and one-level groups under `Projects/`: group metadata `.group.json`, move/ungroup/into archived groups/disband/duplicate/archive/restore, Trash/Archived entries for projects and groups, reading a group's child projects for the Archived/Recycle bin group view, and the temporary read-only folder mapping for previewing an archived/trashed project), `ImportRepository`, `KoharuImport` (`.khr` reader), `StrokePainter` |
| `data/SceneSplit.kt` | format 2 of a project folder: `textboxes/<pageId>.json` per page (page id checked, 8 MB cap) and literal profile backups plus `.profile-slots.json` (always written, 1.551/1.552) in the project's own `Instructions/` folder, hydrated on read and written with the scene; stale side files are deleted after the scene write (1.551); JVM-tested |
| `data/HistoryStore.kt` | a project's undo history on disk: `history/index.json` and `s-<hash>.json.gz` plus the current-scene snapshot (1.551), written on close and read on open; its references include cleanup, mask and page-image names so `sweep` keeps files undo needs |
| `data/HistoryCodec.kt` | one entry as gzipped JSON, its content-addressed name, and the index that orders both stacks and names the current-scene snapshot (1.551) |
| `data/LogFiles.kt` | About → Logs: the current run log through the `FileProvider`, and its folder in the Files app |
| `domain/HistoryEntry.kt` | a snapshot: the whole scene plus the text boxes that were selected |
| `export/` | `ExportManager`, `ExportTypes` (format/scope/image format), `ExportSelection`, `ExportLocation`, `ExportNaming` (page file names plus `uniqueProjectExportName` so duplicate non-CSV or colliding output names in one batch get ` (2)` destinations), `CsvProjectNames` (`csvProjectBaseName` / `csvNameMatchesProject`: grouped CSV exports are `<group> -- <project>.csv` and match either that or the bare legacy name inside the group), `KoharuProjectWriter` (`.khr` writer) |
| `assets/koharu_meta.json` | koharu's `meta` block (per-kernel, per-script faces), copied from a real project and written verbatim into an export |
| `tools/inpaint_lab.ps1` | pushes a page, a mask and a model into the app's private files for `InpaintModelsTest`; the way an inpainting model is judged |
| `app/src/androidTest/.../InpaintModelsTest.kt` | runs every selectable inpainter over that page and mask and writes `out-<model>.png` |
| `app/src/androidTest/.../ModelFallbackTest.kt` | the download loop against a local socket: a 404 source, then a complete file with the wrong hash, then the good bytes; checks that only the verified file is kept and progress never goes backwards |
| `service/ProcessingService.kt` | foreground service + progress notification + wake lock |
| `service/CompletionSound.kt` | the completion chime (`MediaPlayer`, chosen system sound and volume) |
| `vm/LemonViewModel.kt` | every command; `vm/EditorState.kt` holds `UiState`, `SettingsState`, `Tool` |
| `ui/editor/Canvas.kt` | binds the canvas package to the view model; the page is clipped to its bounds, and `CanvasLoupeOverlay` draws the glasses above the activity strip |
| `ui/editor/canvas/` | viewport, gestures, live interaction state, double-buffered composite, selection chrome |
| `ui/editor/ToolRail.kt` | the bottom bar (tools + zoom) and the brush strip |
| `ui/editor/ExportSheet.kt` | pages, format, save location, export |
| `ui/editor/PageRail.kt` | the pages drawer: numbers, thumbnails, ticks, page menu; its two summary lines come from `domain/PageSummary.kt` - `<w> × <h> · n text layers`, then `Translated/Partially translated · Cleanup layer` only when there is something to say - and a red `<stages> stage failed` line follows them when `Page.failedStages` is set (`Page.OCR_PARTIAL` renders as `OCR stage partially failed`, 1.560); the menu's *Dismiss error* clears that mark; the page menu also offers *Replace image…*, *Replace images on N selected pages…* and *Replace all images…*, and draws the mapping confirmation from `UiState.replaceImagePrompt` (1.547) |
| `ui/start/StartScreen.kt` | the project list: create, batch import, ticks, export, sort; groups first at root (`GroupRow`), group navigation/back, direct `Move to a group` picker (`Move to a group` / `Move N projects to a group` below `Archive`, existing groups and `Create new group`), `Group actions` menu (`Delete`, `Archive`, `Disband`, translated, `Find & replace`, `Duplicate`, `Rename`), separate group/project tick sets with mixed menus labelled `N entries`, and a combined `Select…` range |
| `ui/start/ProjectExportSheet.kt` | the project-list export sheet: format, save location, image format |
| `ui/components/RowActionMenu.kt` | the row-level three-dot menu (`Restore`, `Delete forever`, …) shared by Archived and both Recycle bin windows |
| `ui/start/ArchivedDialog.kt` | the archived projects and groups: restore, tap a group row to enter it and restore individual projects, and tap a project row to open it read-only (1.489, 1.490) |
| `ui/start/TrashDialog.kt` | the deleted projects and groups: restore, delete forever, empty the bin, tap a group row to enter it and restore or delete individual projects, and tap a project row to open it read-only (1.489, 1.490) |
| `ui/start/AdoptDialog.kt` | the Adopt window: folders in `Projects/` that are not projects yet (root or inside a group), ticked and imported in place - an image folder as a project, image subfolders as a group with one project each (1.512, 1.513). A container can be entered and its children adopted **to the root** with no group made (1.525). A folder holding `pages/` but no `project.json` reads `scene missing · n pages` in red and is recovered instead of adopted, at the root, inside a group or inside an entered container (1.551; container recovery moves it out to the root, 1.552): `Adopt`/`Adopt selected` (when entries are ticked) route damaged entries to recovery in the same activity row, with `Recover` labels when every target is damaged; no ticks keeps `Adopt all` (1.525-1.527, 1.540, 1.551) |
| `ui/start/AdvancedRenameDialog.kt` | the advanced rename window and its `[Advanced…]` link under a rename field: the rule stack over the ticked entries with an old → new preview (1.513) |
| `data/AdoptSort.kt` | the Adopt window's orders (name, pages, modified time), persisted in `adopt_sort` (1.513) |
| `domain/RenameRules.kt` | the advanced renamer's pure rule stack - base, find & replace, removed words, prefix/suffix, numbering, CSV overrides - and `RenameTarget` (1.513) |
| `ui/settings/InstructionTrashDialog.kt` | the deleted guidance profiles, opened over the profiles window |
| `ui/settings/SettingsScreen.kt` | tabs: theme, pipeline (threading, models + the detector's thresholds, masking), provider, translation (profiles), fonts, about; reopens on the last tab used (`settings_tab`, default Pipeline; 1.553), and the missing-model banner's `Choose models` selects Pipeline explicitly (and saves it as the last tab); the scroll content keeps a fixed gap below the tabs and bottom padding, and Gestures puts each gesture above its indented explanation (1.402) |
| `ui/settings/ProviderPicker.kt`, `ProviderFallbackDialog.kt`, `ProviderAddDialog.kt`, `ProviderConfigDialog.kt`, `ApiKeyField.kt` | the single-select provider window with `Provider fallback`, the numbered fallback chain of provider+model entries (tap edit, hold-drag reorder, trash remove, enable/disable), the add-provider list (every provider, so the same provider can return with another model), the API-key/base-URL/model picker that fetches `/models` live, and the shared API-key vault that locks/masks the key when unfocused with a prefix-aware indicator and blocks Copy/Cut |
| `ui/components/` | one control per file: buttons, text fields, number/hex fields, dropdown, radio row, colour row, labels, toggle; `DragSelect.kt` is the long-press slide selection; `ScrollIndicator.kt` is the thin scroll thumb every scrolling window draws; `ReservedHeightBox.kt` reserves a hidden row line's height while centring the visible content; `BoldText.kt` is the app's `Text` wrapper whose String and AnnotatedString overloads both hide paired `**...**` markers and render their contents in bold while mirroring Material3's `autoSize` and `inlineContent` parameters |
| `ui/icons/EraserIcon.kt` | the eraser glyph, a filled block with a sleeve gap and baseline like the Material tools; tinted by `Icon(tint = ...)` |
| `ui/icons/BroomIcon.kt` | the broom glyph shown by the run bar when no text box is selected (`Broom mode`, 1.390) |

## What must keep working

- **User-facing copy.** Write short, concrete sentences in plain English: name
  the subject instead of "it", "one" or "something", and say what failed and
  what the user can try next. In visible sentences and messages, mark named
  features, screens, controls, actions, files and interpolated project/profile
  names with paired `**...**` markers (for example `**Recycle bin**`,
  `**Settings → Pipeline**`, `**${literalText(name)}**`) so they render in bold
  without showing markers. Interpolated user data and any user content passed
  directly to `Text` must go through `domain/Markup.kt`'s `literalText(...)`, so
  a name or translation containing `**` keeps its asterisks; `ProcessingService`
  notifications and `PipelineLog` run `plainCopy` automatically. Leave
  standalone button, tab, menu-item, field and dialog-title labels plain, and
  keep `contentDescription` plain. Use the same label in code, docs and release
  notes; never rename a control in prose alone.
  `ui/components/BoldText.kt` provides the app's `Text`, which hides paired
  `**...**` markers and renders their contents in bold. Both overloads parse
  markers: the `AnnotatedString` one remaps the caller's spans, paragraph styles
  and annotations to the stripped text and preserves inline content; both expose
  Material3's `autoSize` parameter, and the `AnnotatedString` overload exposes
  `inlineContent` too (1.401). Markdown documents
  (README, release notes, AGENTS) keep backticks for code, feature and control
  names, where they render as inline code; `MarkdownText` renders those
  backticked spans in the update window as monospace inline code on a neutral
  translucent background, including backticks nested inside a bold headline
  (1.401). It draws its already-parsed `AnnotatedString` through Material3's
  `Text` so bold markers cannot be parsed twice.
- **Background processing.** A run or export starts `ProcessingService` (FGS +
  partial wake lock) and stops it on success, failure, Stop and close-project.
  The process must survive Home, screen-off and Doze. Do not move the work back
  into the activity without replacing that service, or Android will kill a
  two-minute OCR pass. **A swiped task no longer cancels a run**: the run job
  and the run-log writer live on `BackgroundRuns` (an app-scoped coroutine
  scope), so `onTaskRemoved` keeps the service while a run is executing. **A
  reopened app keeps the list usable.** `BackgroundRuns.projectIds()` names the
  projects the run is writing; the new view model puts them in
  `UiState.readOnlyProjects`, marks their rows *Running*, and shows a banner
  with *Stop run*. The banner reads *Run in progress (page 7 of 30)* over *This
  project is read-only until it finishes.*, its percentage and hairline rule
  come from the detached run's own finished keys
  (`BackgroundRuns.progressFor`), and its *Stop run* is a filled red button that
  asks first (1.276-1.281). Opening one gives a view-only editor (pan, zoom, selection;
  no move/resize/text/strokes/inpaint/undo/pages/import/export): every edit
  entry point calls `blockReadOnly`, which sets `readOnlyPrompt` and the
  *Read-only project* dialog. `deletePage`/`deletePages` take the
  `mutateProject` result and return on null, so a refused delete changes no tick,
  moves no page and posts no "Deleted" note (1.267). Other projects stay fully editable. The run's
  page writes and the reopened app's reads do not race because `openProject`
  skips `touch`, profile restore, history restore and the sweep for a read-only
  project, and `writeProject`, `closeProject` and `shutdown` refuse to save its
  stale snapshot. `Stop run` cancels the detached run; *Close Lemon MTL* kills the
  process and leaves the log as a paused run (the next launch offers Resume).
  When the run finishes, `workFinished` reloads the open scene from disk and
  restores the saved per-project undo history. Only runs are kept: a
  paused/queued run, an export, a page job and an import still stop with the
  task. The service's `onTaskRemoved` keeps the service only while
  `BackgroundRuns.executing`, and `stopServiceIfIdle` ignores a paused session's
  waiting job so a user-paused run cannot keep the notification forever.
  **A project opened while its run is still writing it is read-only too** (1.560). `liveRunLocked(projectId)` is true while a session for that project has an active job and is not at a pause gate - running, queued, or paused in flight until it reaches the gate - and its plan is not in `completedPlans`. `openProject` then sets `UiState.openedReadOnly = ReadOnlySource.RUNNING`, skips touch, profile restore and history keeping, and the editor draws the same *Run in progress* banner with *Stop run*; every edit entry point refuses through `blockReadOnly`, and `saveNow`/`writeProject`/`closeProject` write nothing. That *Stop run* asks first and stops the open project's session (the whole batch session, since a batch is one session). `openProject` reads the scene fresh from disk under the repository lock whenever the project still has a session (running, paused or with a finished plan), and the `liveSession` refresh reads it once more on open. When the run pauses, finishes, or completes that project's plan, `publishRuns` sees `liveRunLocked` false and calls `releaseRunReadOnly`: it cancels pending saves and history reads, reloads the scene from disk through `reloadFinishedReadOnly` (identity-guarded so an edit cannot be overwritten), restores the saved per-project undo history, and only then clears `openedReadOnly`. If that reload fails while the project is still open, `releaseRunReadOnly` closes the read-only view and shows `Could not reload **<name>**. Reopen it from the list.` instead of unlocking a stale snapshot (1.561). A paused session at its gate stays editable, as before.
  **A finished plan releases its project before the batch ends** (1.561). `execute` adds the project to `RunSession.completedPlans` after a plan whose pages have no failed page and no unfinished skipped stage (and on the `pages.isEmpty()` skip for a resumed plan), then updates the activity entry's locks with `sessionLockKeys` (which skips completed plans) and calls `publishRuns`. `publishRuns` skips completed plans in `runIndicators`, `liveRunLocked` ignores them, `titleFor` skips them, `sessionFor` ignores them (so deleting or archiving a finished project does not stop the rest of the batch), and `BackgroundRuns.projectIds()`/`progressFor` leave them out. A plan with a failed page, or one that stopped at a given-up stage, is not completed because Resume may retry it. `completedPlans` is in-memory only; a restored session clears its finished plans as `execute` passes them on Resume.
  **The notification is immediate.** `setForegroundServiceBehavior(
  FOREGROUND_SERVICE_IMMEDIATE)` on API 31+ stops the system holding the FGS
  notification back for several seconds. **Wi-Fi stays awake too**: a
  `WIFI_MODE_FULL_HIGH_PERF` lock is held beside the wake lock, because the
  screen-off radio otherwise naps between translation requests.
  **Battery optimisation** is the user's switch: Settings → About → Processing
  has *Allow background use* (`BackgroundPerformance`), which opens the system
  allow-list dialog (or the list itself on a ROM without it). The About card
  re-reads the state on resume; the manifest declares
  `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`. OEM battery managers still have the
  last word.
- **Archived and Recycle bin projects open read-only** (1.490). Tapping a project row in `ArchivedDialog` or `TrashDialog` (top-level or inside an entered group; groups still open into their child list) calls `vm.openArchivedReadOnly`/`vm.openTrashedReadOnly`. `ProjectRepository.openReadOnly(folder)` reads the scene without moving it and registers the folder in `readOnlyFolder`; `directory(projectId)` checks that mapping first, so `pageFile`, `pageBitmap`, `cleanupBitmap` and `maskBitmap` resolve the archived/trash folder without creating anything under `Projects/`. `UiState.openedReadOnly` (`ReadOnlySource.ARCHIVED`/`RECYCLE_BIN`) makes `isReadOnly` and `blockReadOnly` treat the open project as view-only alongside `readOnlyProjects`; `openProject` skips `touch`, profile restore, history restore and `sweep` for it (a missing named profile is not restored from backup during a preview); `closeProject` clears `openedReadOnly` and calls `projects.closeReadOnly(id)`, and `scheduleSave`, `saveNow` and `writeProject` refuse writes while read-only. The editor banner reads *Archived project* or *Project in Recycle bin* with a restore hint and no Stop-run control; the *Read-only project* dialog names the source and says editing is disabled until the project is restored. The read-only banner of a project opened under a queued run reads `In queue` instead of `Run in progress (page n/n)` (1.577); `BackgroundRuns.RunProgress.queued` carries the same state for a detached run. Pages, zoom, pan, page navigation and selection still work; every scene edit is refused (most controls show the *Read-only project* prompt, while the stage and language controls just do nothing).
- **Keep screen on while processing.** `settings.keepScreenOn`
  (`keep_screen_on`, off by default) is the Settings → Pipeline toggle.
  `LemonApp` adds `FLAG_KEEP_SCREEN_ON` only while `UiState.activity` holds a
  RUNNING or QUEUED entry and the toggle is on, and clears it when the work
  ends; `onDispose` clears it on leaving the composition. It is a window flag,
  not a wake lock: it does nothing while the app is not visible, and a paused
  run does not hold the display awake.
- **A late progress update must not resurrect the service.** `update()` checks
  the companion's `alive` flag and `onStartCommand` refuses an `ACTION_UPDATE`
  when the instance never reached `startForeground` (it calls `stopSelf`). A
  native pass can report after Stop; before this guard such a callback started
  the service again and reposted a finished run's "Detecting … (7/7)"
  notification, which then stayed forever. Stopping also ignores a stopped
  session's progress in `execute`'s callback, so nothing is posted at all.
- **Every weight is a download.** The APK carries none, so a fresh install
  fetches only what the chosen pipeline runs: 10 MB for AnimeText YOLO12N, 7 MB
  for CharSpot nano, 9 MB for Hayai Inpaint Nano, and 55 MB more if the comic
  text mask draws the hole (a bigger model is a bigger download: YOLO12X is
  226 MB, CharSpot small 42 MB). Auto-fit to bubble adds 11 MB for the comic
  bubble detector or 12 MB for YOLO11n, and only while the toggle is on and
  detection is part of the run. `assets/models_remote.json` is the index - name,
  label, size, SHA-256, stages, where it comes from and any fallback sources -
  and `ModelLibrary` downloads the missing files the first time a run needs
  them, trying each source in order and verifying size and SHA-256 before
  moving on. `ModelSources.kt` builds those URLs from `base`/`repo`/`path` and
  `fallbacks`, appending `?download=true` only for `.json`. A source that
  serves a complete file with the wrong hash has its `.part` deleted before the
  next source is tried; a network failure keeps the `.part` so the next source
  resumes with `Range`. Files are named by
  content (`animetext_yolo12l-a5bf5754.onnx`), so a newer model is a different
  name and nothing silently overwrites. **A file counts as present only when its
  length matches the index**: a transfer cut off mid-way used to be accepted by
  name and failed inside the model. The upstream OCR repo replaced its files once
  (the old catalog listed 137,923,271 bytes for a prefill the CDN served at
  112,231,104), which made every download fail its size check - regenerate the
  catalog with `tools/build_model_manifest.mjs` when a repo moves.
  **Every model stage but translation is selectable.** `ai/StageModels.kt`
  is the one list of choices: each names its id (stored in preferences),
  stage, display name, the manifest files it needs, what it is good at and its
  licence. `Pipeline` switches on the choice's `kind` to build the engine, so
  adding a model is a choice, its manifest entries and a branch — nothing else.
  `PageDetector`/`PageOcr`/`InpaintEngine` are the seams.
  **Masking is its own choice and its own stage.** Settings → Pipeline
  carries a *Masking* row beside Detection (`StageModels.MASKERS`, preference
  `mask_model`) with two answers: *From the detector* (the default) and
  *Comic text mask*. The default uses whatever the detector supplies — the
  layout model's instance masks, or the ink inside AnimeText's boxes — and
  costs no download and no extra pass, so a fresh install behaves as it
  always did. Since 1.81 the run sheet lists **Masking as stage 2**, and since
  1.169 the order everywhere - the sheet, the bar, Settings, and the work itself
  - is detection, masking, inpainting, OCR, translation. Detection only places
  boxes and writes the detector's mask;
  `Pipeline.mask` builds the page mask from those boxes with the selected
  masker, so it can run again without detecting. With *From the detector* it
  keeps the mask detection wrote (a re-run is a no-op); with the comic model
  it reads each box and falls back to ink for a box the model answered as
  empty. The 55 MB masker is downloaded only when *Masking* is selected.
  **A text-box scope re-masks only its boxes.** `RunScope.stages` drops only
  Detection for `SELECTED_TEXT`; with Masking ticked, `Pipeline.maskBoxes`
  runs the chosen masker on the selected boxes and stamps its answer into the
  page's stored mask **inside those boxes' rectangles only**, so a broken box
  is fixed and its neighbours keep the mask they had. A page with no mask yet
  builds the whole page, exactly as the page-wide stage does. *From the
  detector* has no instance plane for a hand-drawn box, so there the box's own
  ink is the mask. Masking alone in that scope changes nothing on the page but
  the mask, so the Properties sheet's **Mask** layer has an eye that draws it
  as a tinted wash (`ui/editor/canvas/MaskOverlay.kt`); it is a view aid and
  never part of an export. The fill that follows reads the patched mask
  trimmed to the selected boxes, not the boxes' ink. Mask files are named
  `<pageId>-<millis>.png` like cleanup overlays, so undo points at the mask it
  replaced and the canvas redraws the eye when a new one lands.
  **Mask dilation is a fill-time choice.** Settings → Pipeline carries a
  *Mask dilation* slider under *Masking* (`mask_dilation`, 0–12 page pixels,
  default 0). The masking drop-up in the run sheet carries the same slider
  with a *one run* checkbox (`mask_dilation_one_run`, checked by default):
  checked, the slider arms `mask_dilation_pending` for the next run only, and
  a successful fill that includes Inpainting unchecks the box and drops the
  value back to the global one; unchecked, the slider edits the global
  setting. The armed value is stored in preferences, so a run killed before it
  finished keeps it; `RunSession.maskDilation` fixes it for the session (every
  page and every queued project) and `Pipeline.run` hands it to `inpaintPage`
  and `inpaintLayers`. It grows the mask the inpainter receives after the mask
  is loaded and before the engine's trim, so it applies to both maskers, to
  the detector's stored mask and to a box-scope fill; it is not written into
  the stored mask, so filling a page twice does not compound the growth. One
  mask cell is two page pixels, which is why the slider steps in twos. The
  trim still clips to the boxes (4 px pad), so most of what the slider adds is
  inside a box; above 0 it can also reach balloon outlines and panel rules,
  which is the trade. A brush stroke's own mask is untouched.
  **The layout model used to be a masker and was removed in 1.59.** `maskOnly`
  skipped only the region and typography assembly, so it ran the same nine
  passes and cost within a few seconds of detecting with it (65–77 s on the
  emulator): pairing it with AnimeText paid for detection twice. Its extra
  coverage outside the boxes was trimmed away anyway (`keepInside`), and on
  11.jpg it missed four boxes and marked a blob of rock. It is still a
  Detection option, where its 65 s buys boxes as well.
  **Comic text mask is the second choice, and the cheapest good mask.** It is a
  384 px UNet (resnet18) that answers "text or not" for one crop, so it is not
  a `PageDetector` at all: `ai/TextMaskModel.kt` runs it on each text box with
  12 % context, letterboxed, and stamps the answer back into a page mask at
  `TextMask.SCALE`. Measured on 11.jpg on the emulator: 10 boxes in 8.8 s end
  to end (the graph opens in 3.6 s), 14,272 mask cells, and **no box fell back
  to ink** — the three `110キ` the layout model missed came back covered. It
  cannot find text outside the boxes — the layout model's one real failure on
  that page was a blob over the rock at the bottom right. A hand-drawn box is a
  text box too, so box-scope masking works on selected/hand-drawn boxes; the
  model note says so (1.400).
  **ONNX, not TFLite.** Upstream's `model.pt` is TorchScript with /255, the
  ImageNet normalisation and the sigmoid baked in, and `torch.onnx.export(_,
  _, dynamo=False)` copies it faithfully: ONNX Runtime agrees with Torch to
  1.2e-5 on a 384 crop. TFLite would need TensorFlow in the toolchain and a
  second runtime in the APK to gain nothing. **Dynamic int8 is a trap on this
  graph**: 57 MB becomes 14 MB, a crop goes from 95 ms to 1,488 ms (desktop
  CPU), and the output disagrees with fp32 by 0.87. Ship fp32.
  **A box the segmentation did not see falls back to ink, per box.** AnimeText
  finds small print the layout model misses — the three `110キ` on 11.jpg were
  found by neither the whole-page pass nor any tile — so "model mask or
  nothing" would leave that lettering behind and the fill would skip it.
  `maskFromSegmentation` counts each box's dark cells (luma < 100) and how many
  the mask covers; under half means the model did not read that box, and its ink
  is stamped through `TextMask.build(inkBoxes = …)` and unioned in. On 11.jpg
  the comic mask needed no fallback at all; the rule is there for a box the
  model answers as empty — a blank crop, a box around nothing but art — so that
  no box loses its lettering.
  **The mask is white on black, not white on transparent.** `TextMask.build`
  answers with an opaque black page and white where the hole is, and
  `InpaintEngine` reads a cell as masked through `Color.red(...) >= 127`. A
  coverage test on `pixel != 0` therefore counts the black background and
  reports every box seen — which is what the fallback did first, and why 11.jpg
  came out with no mask at all on the three `110キ`. Any code that reads a mask
  bitmap tests the red channel, never non-zero.
  **A mask is trimmed to the boxes on the page.** `inpaintPage` runs
  `MaskTrim.keepInside`, so a mask cell no text box claims is dropped before
  any fill: deleting a box must not let its old lettering be painted. A brush
  stroke passes its own mask and a page with no boxes drops the mask entirely.
  **Nothing is bundled:** every weight, LaMa included, is a download, so the
  APK carries no model and a fresh install fetches only the stages it can run
  (37 MB for the default set; the APK itself is about 107 MB). That is why
  `refreshModelState` counts only the **selected** models' files.
  **`isDefault` decides what an unset preference runs**, not "the first entry":
  the detection list is ordered largest first, so the first entry would fetch
  236 MB on a fresh install. The defaults are the smallest of each family -
  AnimeText YOLO12N, the comic text bubble detector, the detector's own mask,
  CharSpot nano and Hayai Inpaint Nano (1.66; 1.59-1.65 defaulted to YOLO12L and
  CharSpot small) - and Threading starts at Off, one core. A stored choice
  always wins, so an install that had picked LaMa keeps LaMa.
  **The missing-model banner offers both defaults and a selected download** (1.537).
  The project list's "these are missing" banner appears while the selected
  models are not all on the phone. `UiState.defaultMissingModels` /
  `defaultMissingBytes` count the `isDefault` choice of each stage
  (`StageModels.defaultFiles(autoFitToBubble)`), separate from the selected
  missing count. If defaults are also missing, the banner shows
  `Download defaults · n MB` (left, primary: selects the default ids and
  downloads the missing default files immediately via
  `requestDefaultModelDownload`) and `Choose models` (outline, opens Settings -
  Settings opens on the Pipeline tab, which has its own Download button with
  the selected files' size and progress, and a run still fetches what it needs
  on its own; Settings otherwise reopens on the last tab used, 1.553). If defaults are already complete and only the selected models
  are missing, it shows `Use defaults` (`useDefaultModels`, selects the
  defaults with nothing to download) and `Download models · n MB`
  (`requestModelDownload`, the missing selected files). When the selected
  models are all downloaded there is no banner, even if defaults are missing.
  Both downloads keep the same metered confirmation, progress strip, cancel and
  notification path; `PrimaryButton`/`OutlineButton` have `compact` for the
  two side-by-side buttons.
  **A stage's model is picked in a window, not a menu** (`StageModelPicker`,
  the font picker's pattern): a menu item has room for one line, and each entry
  needs a name, its size and whether it is on the phone. The list shows all of
  that, ticks the selected one, and gives every **downloaded** entry a delete
  button — 226 MB on a phone is worth being able to reclaim. Deleting is refused
  while a run is active (`pipelineBusy`), because the next session open would
  fail on a missing file, and `ModelLibrary.deleteFiles` also removes a `.part`
  of the same model, so a cancelled download does not survive as litter. A file
  another fully downloaded choice still names is kept: the PaddleOCR small and
  medium tiers share `paddle_v6_dict_18708.json`, and deleting one tier must
  not make the other re-download it. The last installed tier removes it.
  - **AnimeText YOLO12X / L / M / S / N** (`AnimeTextDetector`,
    `deepghs/AnimeText_yolo`) are the five sizes of one model, listed largest
    first. All are text-block only: no bubbles, panels, sound effects or
    instance masks, so the fill runs from the ink inside each box and a balloon
    is framed as a plain box. **Each size carries its own score threshold**
    (0.425, 0.426, 0.299, 0.272, 0.251 from the model card, `scoreThreshold` on
    the choice): one value for all of them floods the small ones with false
    boxes or starves the large ones, and 0.25 on L let a 0.27 false box over
    artwork in. The graph takes a dynamic square input and returns
    `[1, 5, anchors]`, so the letterbox inverse and the NMS live in the app; one
    pass at half the page's longest side, clamped to 640..1280.
    Served from **ModelScope**, not Hugging Face: the HF repo is gated
    (`gated: auto`) and answers 403 to an unauthenticated fetch, and the SHA-256
    in the index was taken from the ModelScope files the app actually pulls.
    **Its weights are GPL-3.0**, which is why they are downloaded and never
    bundled.
    **It reports a union box now and then** — `鉛筆` and `くるま` inline, plus a
    third box `鉛筆くるま` over both — so `dropDuplicates` runs `domain/unionBoxIndices`
    on the decoded hits before anything downstream sees them (the same rule the
    layout model's `mergeText` uses: two smaller boxes ≥90 % inside, together
    ≥75 % of it by default). It is `Settings → Pipeline → Remove combined text
    boxes` (`removeCombinedBoxes`, on by default) with a `Coverage needed`
    slider (`combined_box_coverage`, 50-95 %, default 75 %, lower removes
    more borderline combined boxes). `AnimeTextDetector` gates the drop with
    the toggle, and both detectors pass the coverage into `unionBoxIndices`.
    The detector key includes the toggle and the coverage, so changing either
    rebuilds the detector. Dropping the union never loses lettering: by
    definition two surviving boxes cover it. Measured on 18.jpg: 21 boxes
    detected, 3 unions dropped, 18 kept.
    **It also doubles a text box inside a square balloon** — one box hugging the
    lettering, one on the balloon — so `singleContainerIndices` drops the
    container: exactly one box inside it, ≥90 % contained, under 85 % of its
    area. **The small one is the one kept**, because it hugs the lettering (what
    OCR and the ink mask want) and the font floor keeps the translation
    readable. Keeping the balloon box was the first idea and is wrong: it
    typesets into empty space, and it would have fought the union rule, which
    drops the box *around* two pieces — a container holding two pieces would
    have lost the pieces to one rule and the container to the other, leaving
    neither. `singleContainerIndices` therefore skips the union rule's dropped
    indices and only fires on a single child. Measured on 07.jpg: 15 boxes
    detected, 3 containers and 2 unions dropped, 10 kept — one box per square
    balloon.
  - **PaddleOCR (PP-OCRv6) is the second reader, and the multilingual one.**
    Unlike CharSpot it is *line* based: `PaddleOcr` runs the tier's detection
    graph once over the page (960 px longest side, ImageNet normalisation)
    and gets line boxes from the DB output (threshold 0.2, component score
    ≥ 0.45, a 1.4 unclip approximated by a bounding box), then reads each line
    with the recognition graph (48 px tall, width by aspect, `(x/255-0.5)/0.5`,
    greedy CTC). A line taller than wide is turned upright first, and the lines
    that fall inside one of the app's blocks are joined in reading order by
    `domain/OcrLines`: columns right to left, rows top to bottom. A block the
    line detector missed is read whole, so nothing is left blank.
    Two tiers, each a detection + recognition pair plus one dictionary: small
    (30 MB, 18,708 characters: kana, kanji, Latin, 50 languages) and medium
    (133 MB, the most accurate). **The 6 MB tiny tier was removed in 1.67**:
    its 6,904-character dictionary holds no kana, so it cannot read Japanese at
    all and was never usable on manga. The files stay in the models repository
    as a record; the app's index no longer names them.
    **Measured on 11.jpg**, a vertical Japanese page: the balloons read
    recognisably (`はああ…`, `火って`, `暖かいんだなあ`, `松の実を`, `焼くだけ`),
    the two-line captions partially, and `110キ` as digits and one stray
    kanji; a long column can be split into two lines by the detector. It is
    a general-page reader, not a manga one: CharSpot stays the default and
    reads Japanese manga better.
  - **Manga OCR CharSpot small and nano** (`CharSpotOcr`,
    `muscgab/manga-ocr-charspot-*`) spot characters and return a learned reading
    order, with no decoder: one crop is one session call. The ONNX holds the
    whole pipeline (boxes, NMS, furigana removal, ordering), so the app only
    preprocesses — the crop scaled to the largest 14 px grid inside the cell
    budget, padded with the median of its own border, raw 0-255 — and reads
    `ids` back through the vocabulary. `vocabPad` is the `n_cls` from its
    `config.json`: the character list is padded with blanks to that length and
    the tate-chu-yoko `!?` glyphs follow, so an id above the list is only
    readable if the padding length is known. Japanese only, and
    **CC BY-NC-SA 4.0**, so it is downloaded, not bundled. The two variants
    differ in size and cell budget (256 small, 196 nano), nothing else.
  - **Hayai OCR v2.7 Supernova is selectable again** (`OcrEngine`, `OcrText`,
    `hayai-v27`, 191 MB): the INT4 prefill + INT8 decode pair from
    `JustANormalTinkerer/hayai-ocr-v2.7-supernova-onnx`, one SigLIP2 NaFlex
    prefill per bubble and a token-by-token decode with a KV cache, about
    **1 s a box** on the emulator. It reads Korean as well as Japanese, so it
    is the reader for a Korean chapter (measured on a Korean sample: both
    lines came back correctly). Up to eight crops with the same patch grid
    run as one batch, so the decode is one call per token rather than one per
    crop; mixed grids stay sequential. The tokenizer and position table are
    bundled (`assets/models/hayai_tokenizer.json`, `pos_embedding.npy`), not
    downloaded; the two graphs are mirrored in `finnuen/lemon-mtl-models` with
    the same SHA-256, so every weight downloads from the shared base. `OcrText`
    holds the first-token rule:
    the prefill's logits are the first text token, and appending only the
    decode output dropped one or two characters from every line. Dropped from
    the choices in 1.44 and removed from the code in 1.60; restored as a
    choice in 1.146. Apache-2.0.
  - **Hayai Inpaint Nano is the default inpainter; LaMa is the slow, clean one.**
    `lama_512_int8.onnx` is INT8 weight-only (see the LaMa bullet under *What must
    keep working*); `hayai_inpaint_nano_512.onnx` is 1.78 M parameters and 8.8 MB,
    takes `img` + `hole_mask` as two tensors, composites its own result and runs
    about eight times faster (measured 4.6 s against 37.1 s on 09.jpg's four
    tiles). It blurs a screentone where LaMa continues the dots, which the
    picker's note says; 1.59 made it `isDefault` anyway, because a chapter of
    ordinary balloons does not care and the wait is the thing people notice.
    The input packing is
    one branch in `runTile`. **MI-GAN was offered in 1.42 and withdrawn:** it is a
    Places2 *photo* inpainter, so on 18.jpg's tall narration box it filled blank
    paper with a saturated yellow object (#EBE136) — correct behaviour for a
    photograph, wrong for manga. Its branch was removed in 1.60; the measurement
    is in *Known debts* so it is not re-added without one. AOT-GAN was tried and is
    not offered: Qualcomm ships it as a zip holding a 0.6 MB graph plus a 58 MB
    external weight file, the checkpoint is CelebAHQ, and it produced
    colour-fringed smears on the same page.
  The app must stay **usable without them**: pages, text boxes, fonts, strokes,
  imports and exports never touch a model, and the project page's banner says so.
  A run calls `ensureModelsFor` first (progress in its own activity, in the
  foreground service); on a metered connection that waits for the confirmation
  dialog, and a refusal stops the run with an explanation instead of spending
  the download silently. Only the **selected** models' files are counted as
  missing — switching the dropdown changes the banner at once — and the banner's
  X hides it for that launch only.
  **A banner download is not project work.** It runs in the view model, so it
  survives opening and closing a project: `openProject` keeps its activity
  entry (the editor strip shows it, with Stop), and `closeProject` calls
  `stopProjectWork()` rather than `stop()`, so the transfer and its
  notification continue and the banner comes back with live progress. Only
  Stop, the banner's Cancel and Close Lemon MTL end it. `ensureModelsFor` joins
  an active download before checking what is missing, so a run cannot start a
  second transfer of the same graph.
  **One progress bar, and a transfer that resumes.** The banner is the
  "these are missing" notice, so it is hidden while any transfer runs: the
  activity strip is the progress UI, and two bars for one transfer read as two
  downloads. `modelDownload` is the banner's own transfer; `modelFetching` is
  what `ensureModelsFor` sets for one a run started, because the banner
  otherwise stood there under the run's "Downloading Layout model 42 %" strip.
  It comes back when the transfer stops if anything is still missing, and
  both paths clear their flag in a `finally` that calls
  `refreshModelState()`, so the count is real
  (the layout graph can finish while the OCR graph fails). `ModelLibrary`
  keeps the `.part` when a transfer fails or is cancelled and the next attempt
  asks only for the missing bytes with `Range`; a *short read* is another
  attempt too, because a CDN can end a transfer cleanly at a lower length than
  the index states; the old code called that success, failed the size check and
  deleted the part. `downloadRunning` (not `downloadJob.isActive`) gates a
  second start: `cancel()` makes the Job inactive while the IO thread is still
  writing, and two writers interleaved a 112 MB part that then failed
  verification.
- **Bubble detection is attached to detection, and the slider sizes the box
  right after it.** Settings → Pipeline carries a *Bubble detection* row
  (`StageModels.BUBBLE_DETECTORS`, preference `bubble_model`): *From the
  detector* (free), *Comic text bubble detector* (`ogkalu`'s RT-DETR int8
  export, 640 px, 11 MB, the default since 1.126) or *Speech bubble YOLO11n*
  (`huyvux3005`'s Manga109 segmenter, 1600 px, 12 MB). The comic model is the
  default because the default detector is AnimeText, which has no bubbles. It
  is not a stage: `Pipeline.detect`
  runs it once after the text detector, only while *Auto-fit to bubble* is on,
  and only then is its file counted as missing. A dedicated model **replaces**
  the detector's `BUBBLE` regions and `linkBubbles` re-points every text box at
  the smallest balloon containing its centre; a model error is logged and the
  detector's own bubbles stay, so detection still finishes. The engines are
  `ai/BubbleDetector.kt`: RT-DETR takes `images` + `orig_target_sizes`, returns
  page-pixel `boxes`, and keeps label 0; YOLO reads `output0` only (the mask
  prototypes are unused), square-letterboxes with grey 114, and inverts the
  padding. The toggle, the 50-150 % *Text box size* slider and *Apply to this
  project* live in Settings → Fonts above Custom fonts, so the setting is next
  to the minimum size it has to defer to. The toggle starts **on at 90 %** since
  1.126; `auto_fit_to_bubble` and `bubble_fit_percent` store it, and a saved
  value wins. The card says the fit fixes most balloons, not every one: a curved
  outline, a long word or a merged pair can still leave some space.
  **The visible box and the hidden boxes are separate.** Detection writes the
  tight text box to `TextLayer.maskBox` (the internal `detectionBox` helper)
  and keeps that box for masking, inpainting and OCR. Right after the bubble
  detector links the boxes, `BubbleFit.fitDetected` saves the 100 % balloon
  inner frame (`Frames.bubbleFrame`, the same 8 % inset and polygon inscribe
  the renderer uses) hidden in `TextLayer.bubbleBox`, and replaces the visible
  `box` of each lone dialogue box with the slider percentage of that frame
  (50–150 % scales it about its centre). The visible box is pinned
  (`autoFrame = false`) and marked `bubbleApplied`. A shared balloon, a
  non-dialogue box and a fixed-size box are left alone. Masking and box-scope
  masking use `detectionBox` and preserve the hidden box instead of overwriting
  it with the visible balloon box; OCR reads crops and its direction from
  `detectionBox`; the inpaint ink fallback, trim and cleanup areas use it too.
  **The box auto-trims on unfocus, and Apply restores from the hidden bubble
  frame.** `TextFit.tighten` crops every box including `bubbleApplied` ones
  (1.429), so translation, deselection, the drag release and the inline editor
  close trim a bubble-sized box to its text just like an ordinary one; the
  layer copy keeps `bubbleBox` and `maskBox`. Text auto-fits inside the frame.
  The minimum font size still wins: a translation that would draw below it
  grows the frame past the percentage (the same `TextFit.boxForSize` rule as
  before), and Auto leaves the fit alone. There is no post-translation bubble
  pass any more: moving the slider saves the value for the next Detection run,
  and `TextFit.applyBubbleFit` behind *Apply to this project* reads
  `BubbleFit.baseFrame` (`layer.bubbleBox`, falling back to
  `Frames.bubbleFrame` on older scenes, and stamping it back), scales it to the
  current percentage, and re-fits all bubble boxes in the open project in one
  undo step. `TextFit.tighten` then runs on the same eligible IDs (1.430), so
  Apply immediately trims the re-fitted boxes back to their text at the new
  fitted size, ending in the same trimmed state as an unfocus. It does not
  depend on the trimmed or moved visible box, the current `page.regions` or
  `bubbleId`, so a saved bubble frame restores the box even after `bubbleId`
  is gone. The button opens a confirmation dialog
  naming the project and percentage before the re-fit runs; Cancel leaves every
  box unchanged. While `Auto-fit to bubble` is off, the *Text box size* slider
  and *Apply to this project* are disabled and dimmed, the card says to turn
  the toggle on, and `applyBubbleFitToProject` is a no-op if called directly. A
  blank box takes the scaled frame too; a text-bearing box also honors the
  minimum. A copy made with *Copy* clears `bubbleApplied`, `bubbleId` and
  `bubbleBox` (as well as `maskBox`), so it is an ordinary auto-fit box again.
  A shared balloon returns null and is left alone, because fitting two boxes
  to the whole balloon would overlap them. Measured on a 1407x2000 page:
  RT-DETR found 10 balloons in one pass and YOLO11n 7, and at 81 % with a 28 px
  minimum the boxes were exactly 81 % of the balloon except one that the
  minimum grew by 20 %.
- **Projects live in phone storage.** `ProjectRepository.root()` is
  `Lemon MTL/Projects` when "All files access" is granted and the private
  stand-in otherwise; the first public access copies legacy projects across
  (copy, never move), and `adoptStrays()` moves folders an earlier build left in
  `Lemon MTL/` itself into `Projects/` (only a folder holding a `project.json` is
  a project — `Exports`, `Fonts`, `Trash` and `Archived` stay put).
  **Page files carry their order** (1.529, reshaped 1.531, `pg-` back 1.536):
  `pages/<0000>-<page id>.<ext>` - `0003-pg-a1b2c3d4.png` for page id
  `pg-a1b2c3d4`. `domain/PageNames` reads four shapes:
  `0003-pg-a1b2c3d4.png` (1.536, the full page id after the order),
  `0003-a1b2c3d4.png` (1.531-1.535), `pg-0003-pg-a1b2c3d4.png` (1.529 only)
  and `pg-a1b2c3d4.png` (before 1.529). A body must be 8 hex (`UUID.take(8)`),
  which keeps an adopted folder's original `123-cover.jpg` from reading as page
  123 with id `pg-cover`. `ProjectRepository.save` calls
  `renumberPages`, so **every** path that leaves the pages in a new order is
  covered in one place - a move, a delete, an import, an undo - and a file
  already carrying its number is not touched. A rename keeps the page **id**:
  cleanup overlays, masks, `HistoryStore` entries and `last_page_<id>` are all
  named or keyed by it, so only the order moves into the name. `pageFile`
  resolves `imageFile` first and then **falls back to the page id**, which is
  what lets a renumber be a plain rename without rewriting the undo history that
  recorded the old names; `renumberPages` also refuses a target that already
  exists, so a stale file left by a snapshot is never overwritten. If the
  target already exists for the same page id (a scene saved from a snapshot read
  before the renumber), `renumberPages` still updates `imageFile` to the new
  name instead of leaving the stale one in `project.json` (1.536). `pageIdOf`
  (the recovery path) uses the same parser, and `adoptImages` names the moved
  files as it places them.
  **A project folder is split into its parts** (1.532-1.546):
  `data/SceneSplit.kt` owns format 2 - `project.json` (small: ids, names, dates,
  languages, run choices, page metadata) + `textboxes/<pageId>.json` (one page's
  `TextLayer` list) + `Instructions/<profile name>.txt` (a literal backup copy
  of each named profile the project uses: its own `instructionsProfile` and a
  distinct `instructionsProfile2`, cleaned like `Instructions/` names). The
  profile files in `Lemon MTL/Instructions/` stay the live source of truth:
  `project.json` carries only the profile names, so editing a profile applies
  immediately. `ProjectRepository.writeScene` reads the live profile bytes on
  every scene save and `SceneSplit.write` copies them into the project's own
  `Instructions/` folder; a profile that is missing or unreadable at save time
  keeps its last good backup, a `.txt` in the project `Instructions/` folder the
  project no longer uses is removed, and a 1.540-1.541 root backup is migrated
  there when absent. The root copy is removed only when the `Instructions/`
  copy exists with identical bytes (1.544, 1.546); a differing root file stays
  as user data. A root `.txt` byte-identical to a live profile is removed as a
  duplicate (1.545); every other root `.txt` - dropped-profile backups, old
  combined `<project name> profile.txt` snapshots and user files - is left in
  place (1.546).
  When a named profile is missing from
  `Instructions/` on open, before a run or export, or for a restored run,
  `ProjectRepository.restoreProfileBackups` copies its backup byte-for-byte
  into `Instructions/` (never overwriting a live file) and the normal live
  profile is used: the sheet names it, editing works, and there is no backup
  mode. If that copy fails (storage error) the old fallback stays (primary only
  or Settings). Settings-following chapters name no primary profile and keep
  following the Settings active profile with no backup; a second profile they
  name is backed up. In-app profile deletion or rename removes the old name's
  backups from every project folder (both `Instructions/` and a legacy root
  copy) so opening an old project cannot restore a
  deleted or renamed profile. `GuidanceSource` is only PROFILE, OWN and
  SETTINGS again; the combined `<project name> profile.txt` snapshot and
  `Backup profile` state from 1.534-1.539 are gone (old snapshots are left in
  the root as recovery copies since 1.545; recovery reads only the exact
  snapshot named for the current project/folder, 1.546). `Project.format` says which shape a file is: **absent or 1
  = inline** (every scene written before 1.533; full text and guidance inside
  `project.json`), **2 = split**. `ProjectRepository.read()` hydrates a format-2
  scene through `SceneSplit.hydrate`; `save()`/`writeScene()` call
  `SceneSplit.write`, which writes the side files (textboxes and profile
  backups) first and the scene last, skips an unchanged textbox or backup,
  and deletes the textbox files of pages that are gone. Unfiled own guidance (`instructionsChosen` with no profile) stays
  inline in `project.json`; profile-backed and Settings-following scenes store
  `instructions = ""` and resolve live profiles. Both
  writers convert: an old format-1 project is read inline and rewritten as
  format 2 on its next save, with no separate migration. A corrupt textbox file
  logs and reads as an empty page (never fails the project); a missing one is
  empty; a missing backup simply restores nothing. `sweep()` removes
  textbox files no page id names and page images no current page or saved undo
  history references (1.543); legacy root `.txt` files are not deleted by sweep
  (1.546). `rebuildFromPages` (the recovery path, 1.525)
  reads `textboxes/` by the page id in the image name and the exact
  `<project name> profile.txt` snapshot via `readLegacySnapshot` as own guidance
  (`instructionsChosen = true`); a lost `project.json` keeps its text boxes and
  named profile slots: `SceneSplit.readProfileSlots` reads `.profile-slots.json`
  beside the backups (falling back to the backup file names for older folders)
  and the next open restores missing live profiles from those backups (1.551).
  `regions` and other metadata not stored in the manifest are still lost. Project **archives** are always
  written in format 1 - `ExportManager.writeProjectArchive` pins `format = 1`
  with text and guidance inline - so an exported zip is self-contained and
  importable by an older build. **Format 2 is one-way by design**: an older
  build opening a format-2 project reads empty text, since it does not know
  `textboxes/` (accepted - users upgrade). `HistoryStore` snapshots encode the
  in-memory (complete) `Project`, so they always carry their own text; a
  restored snapshot is written back as format 2 on the next save.
  `storageRoot()` is the parent, the app's own tree, and is what exports and the
  settings mirror hang
  off. A project's folder name *is* its name, so `save()` renames it and
  `newFolder()` dedupes with " (2)". Do not key folders by id: the point is a
  folder a person can find and back up.
  **Deleting a project moves it to `Trash/Projects/`, it does not remove it**
  (1.86): the folder is renamed to `<name> <yyMMdd-HHmmss>` beside `Projects/`,
  and the
  Recycle bin entry in the project list restores it or empties the bin. Android's
  own recycle bin only covers media through MediaStore; no public API trashes an
  arbitrary folder, so this is the app's own. `ProjectRepository.trash()` reads
  the entries (the stamp in the folder name is the deletion time, because a
  rename keeps the old mtime); `restore` puts one back under `Projects/` with a
  unique name. `Trashed` also carries the project's page count and its
  `translated` mark, which the dialog shows beside the deletion time, and its
  name uses `MiddleEllipsis` because the
  dialog is narrower than the list. The UI says *Recycle bin*; `Trash` is only
  the folder and code name. The list's *Recycle bin…* entry is **always shown**
  and dimmed while the bin is empty (1.167): a hidden entry point made the bin
  undiscoverable until something had already been deleted. `refreshTrash` runs
  once in `init`, so the first frame knows which state to draw.
  **The bin has one folder per kind** (1.222): `Trash/Projects` for project
  folders and `Trash/Instructions` for guidance profiles, so the two bins can
  never empty each other. `trashRoot()` and `instructionTrashRoot()` both call
  `ensureTrashLayout()`, which moves a folder an older build left directly in
  `Trash/` into `Trash/Projects/` once per storage root, and leaves the
  instructions folder alone. The private-tree migration in `migrateLegacy`
  follows the same two paths.
  **A deleted guidance profile waits there too** (1.222):
  `ProjectRepository.deleteInstructionProfile` moves the file to
  `Trash/Instructions/<name> <yyMMdd-HHmmss>.txt` instead of removing it;
  `instructionTrash()` reads them newest first, `restoreInstructionProfile` puts
  one back under a unique name, and `forgetInstructionProfile` /
  `emptyInstructionTrash` delete for good. The profiles window's *Recycle bin…*
  opens `ui/settings/InstructionTrashDialog.kt` on top of it, and its footer
  reads *Empty bin* with no ticks or *Delete selected* with ticks (1.540) and
  touches only guidance files. A row reads `deleted <date> · <n> words` (1.274):
  `TrashedInstruction.words` is counted when the bin is read, so the count is
  the file's, not a stored copy.
  **Finished projects move to `Archived/`** (1.136): the project row's
  three-dot menu has *Archive* above *Translated*; the folder moves to `Lemon MTL/Archived`
  without being deleted, and *Archived…* beside *New project* restores it, so
  the window has one action and no delete (1.241). It is dimmed and disabled
  while the archive is empty, like the recycle bin, and the folder is read once
  when the list opens. Deleting an archived project means restoring it and
  deleting it from the list; `forgetArchived` is gone from the repository and
  the view model. `archive()` shares the `deleting` late-save guard with
  trash; `archived()` reads the entries, their page counts and the
  `translated` mark, and
  `restoreArchived()` puts one back under `Projects/` with a unique name.
  **The window sorts, ticks and numbers its entries** (1.368): `data/ArchiveSort.kt`
  is its own order list (`archive_sort`, default **Last archived** - newest
  archived first, the window's old order): *Newest created* / *Oldest created*
  by project creation (renamed from Newest/Oldest first in 1.389), last
  archived, name A-Z/Z-A, most/fewest pages, and **Translated first** / **Translated last**; the UI
  chip is `SortMenu`. Each entry starts with `RowTickAndNumber` (tick, 1-based
  position) and the window has a `Select…` dialog; a row's *Restore* restores its
  own entry when nothing is ticked, or every ticked entry when there are ticks
  (`vm.restoreArchived(List, onRestored)`, one refresh); the callback returns
  the restored folder paths so only successful entries lose their ticks (1.389).
  Long-press a row and slide to tick a run, like the other checked lists (1.370).
  **`Restore all` brings the whole archive back** (1.525): the window's
  `dismissButton` reads `Restore selected` when entries are ticked, otherwise
  `Restore all` (dimmed while the archive is empty) (1.540), and asks first
  with *Restore n entries from `Archived`? A group comes back with everything
  inside it.* It restores **every** entry with no ticks, not the level on
  screen - a group carries its contents anyway - or only the ticked entries
  when some are selected; the confirmation names the count from
  `selectionNoun`. The Trash window's footer likewise reads `Delete selected`
  when entries are ticked (permanently deleting only them after confirmation)
  and `Empty bin` with no ticks (1.540). Groups sort **above** projects at
  every level (`ArchiveSort.sorted` and `TrashSort.sorted`, 1.526), like the
  project list.
  **A project whose scene file is missing is recovered, not lost** (1.525):
  `ProjectRepository.recover` reads the folder once - `HistoryStore.latestScene`
  first (which prefers the saved current-scene snapshot when present, so
  recovery is not one edit behind; older folders fall back to undo/redo, 1.551,
  and archive history carries and rewrites the current snapshot since 1.552),
  otherwise `rebuildFromPages` - and a `damaged` entry at the root, inside a
  group or inside an entered container routes there (container recovery moves
  the folder out to the root, 1.552). A
  rebuild gives each
  page the id in its image file name (`pageIdOf`, any of the four `PageNames`
  shapes), because every cleanup overlay and mask is named after that id; a
  freshly generated id can never match, so the re-attached overlay would be
  `null` and swept (1.527). `latestPerPage` re-attaches the newest
  `<pageId>-<millis>` file per page for both `cleanup/` and `masks/`.
  **A deleted project must not come back through a late save.** A run
  cancelled a moment before `delete()` may still deliver a page save; if
  `directory(id)` no longer finds the folder it would `mkdirs()` a new one and
  `save()` would recreate the project. `ProjectRepository.deleting` is added
  before the move and checked by `save`, `savePage` and `HistoryStore`;
  `restore()` clears it. `deleteProjects` calls `stopRun` on the main thread,
  before its IO block, because that mutates the session list and UI state.
  **The project list's order is a setting** (1.87): `model/ProjectSort.kt` is the
  one list of orders (newest/oldest, last open, name A-Z/Z-A, most/fewest
  pages, translated first/last), stored in `project_sort` and read through
  `SettingsRepository.projectSort()`.
  `refreshProjects` sorts what it reads and `updateSettings` re-sorts the list
  in hand when the choice changes, so the order applies without a disk reload.
  **Newest first is the default**, including after 1.127. **Last open** is an
  option (1.126 as *Last used*, renamed in 1.179): `Project.lastUsedAt` is
  stamped by `ProjectRepository.touch()` when a project is opened and by
  `savePage`, so a background run counts as use too. A scene written before the
  stamp existed has `lastUsedAt = 0` and falls back to `createdAt`, so an old
  project is not dumped at the bottom. Opening a project therefore moves it to
  the top - which is why this is an option and not the default. **The stamp is
  the open time, not the edit time** (1.169 tried an edit stamp and 1.179 put it
  back): a write costs nothing here, no `save()` reads the scene it is about to
  replace, so a long run pays no per-page decode. The stored order names
  `LAST_USED` (before 1.126) and `LAST_MODIFIED` (1.169-1.178) are both read as
  `LAST_OPEN`, so an install keeps the choice it made.
  Names compare case-insensitively with embedded numbers by value, so
  "Chapter 2" precedes "Chapter 10"; every other order ties A → Z by name.
  **A project can be marked translated.** `Project.translated` is a manual
  flag, set from the project list with the row's three-dot menu → *Set as
  translated* /
  *Set as not translated*. `ProjectRepository.setTranslated` re-reads the scene
  under the same lock as `touch`, so the mark cannot overwrite a page a run is
  saving; it changes no page. The row appends ` · Translated` after the target
  language, in the palette's primary colour. The details are **two lines**
  (1.169): `<n> pages · <language> · Translated` and
  `Last open: 08-12-2026, 00:41`, `lastUsedAt` falling back to `createdAt`,
  formatted `dd-MM-yyyy, HH:mm` by `openLabel` in `StartScreen`. The `Last open`
  line appears only when the list is sorted by **Last open** (1.379); a run
  state (*Running* / *Paused* / *Queued*) still gets its line of its own. The
  line's space is reserved by `ui/components/ReservedHeightBox.kt` (1.393): the
  row keeps one height under every sort and run state, but the two visible lines
  centre vertically under the number when no date or run state is shown instead
  of leaving an invisible line below them (1.389 kept a zero-width space). **The
  run state sits on that second line** (1.182), after the time when the date is
  shown: `Last open: … · Running`, in the primary colour, one label only - a
  read-only project used to print *Running* twice. Both the
  Archived and Recycle bin
  windows show the same mark and language through `ui/components/ProjectMeta.kt`,
  as two lines: `<n> pages · <language> · Translated` and `archived <date>` -
  Trash says `deleted` where Archived uses `archived`. Archived passes
  `showDate = sort == LAST_ARCHIVED` (1.379), so the date line is drawn only
  there; `ReservedHeightBox` keeps the row height and centres the title plus
  count line when it is hidden (1.389, 1.393). Trash always shows it. The count, language and mark are one
  annotated string so the mark keeps its colour; its first line is single-line
  with ellipsis (1.445), and the date sits on its own line. Row actions live in
  the row's three-dot `RowActionMenu` (1.445), never beside the text. The project name
  uses
  `TextOverflow.MiddleEllipsis` (Compose 1.9) so the end of a long title stays
  visible: `Backwater Du…Me chapter 10`.
- **Page images can be replaced in place** (1.547, menu order 1.548, safe
  save/history/scale 1.549, validated/rollback 1.550). At the top
  of the page menu, above *Rename*, are *Replace image…* for its own page,
  *Replace images on N selected pages…* when the row is ticked, and *Replace all
  images…*; `EditorScreen` launches
  the single or multiple image picker and refuses read-only projects through
  `warnReadOnlyEdit`. `PageImageMapping.plan` maps picked display names (sorted
  naturally) to target pages by exact page id (`PageNames.pageIdOf`), then by a
  unique page label matching the file stem, otherwise in natural file-name
  order; a count mismatch is refused with an error notice.
  `ImportRepository.prepareReplacementPick` reads each picked image once (60 MB
  cap, complete-image check, bounds decode), refuses an unreadable or incomplete
  pick before the confirmation with an error naming the file, and caches the
  bytes under `cacheDir/replace-picks`; the cached pick is removed on Cancel,
  rejection, project close/switch, shutdown and after the confirmed replacement. A
  confirmation lists every `position. label ← file`, warns that boxes/overlays
  may misalign when dimensions differ, and when every differing image has the
  same aspect ratio offers `Scale boxes and typography` (default on). On
  confirm, `ImportRepository.replacePageImage` validates and decodes the cached
  pick (complete-image check, 60 MB cap, >3000 px downsampled like import) and
  writes it to a hidden staged file beside the target; `installPageImage` moves
  it into place under the same page id at its current order position and keeps a
  hidden backup of any existing target, keeping text/translations/cleanup/masks
  and updating `width`/`height`/`Page.imageRevision`. The scene is saved through
  `ProjectRepository.updateScene` in IO; saved history is joined with any
  pending `historyWriteJob`, written after the scene save and retried; if the
  scene save fails the staged target is rolled back (the existing backup is
  restored, so a same-name overwrite never loses the old bytes), and if the
  history write still fails the scene and image files are rolled back too. Only
  after both saves do `commitPageImage` delete the backup and any old
  differently-named file; a failure of the scene rollback after a failed history
  write keeps the new artwork and rebases history in memory. `replacingImages`
  makes `openProject`/`closeProject`/`shutdown` refuse while the work runs.
  With scaling on, `PageScale.scaled` multiplies regions/boxes/polygons,
  `cleanupCleared`, `TextLayer.box`/`maskBox`/`bubbleBox`/`cleanupBoxes`,
  typography `size`/`sizeOverride`/`strokeWidth` and `breakSize`; cleanup and
  mask bitmaps already stretch with the page. Existing undo/redo entries,
  `sessionHistory` and saved history are rebased through the same transform so
  Undo cannot restore old metadata or box geometry over new artwork. `pageBitmap`
  keys on `imageRevision`; `EditorScreen`'s source loader and `PageThumbnail`
  reload on it; `ProjectRepository.clearCache()` runs after a batch. The work is
  a tracked activity row with `importing = true` while files are written; a run,
  export or page job blocks it.
- **One level of groups under Projects/** (1.480). A group is a folder beside the project folders at `Lemon MTL/Projects/<group>/`; its folder name is its name and its `.group.json` holds only `translated`, `createdAt`, `lastUsedAt` (`ProjectRepository.GroupMeta`) while active, plus `childArchivedAt` once archived (1.492). Projects stay in `Projects/<project>/` or `Projects/<group>/<project>/`; there are no nested groups. `ProjectGroup` (`model/ProjectGroup.kt`, `ProjectSort.sortedGroups`) is the list view; scanning, listing, `groups()`, `rootProjects()`, `projectsInGroup(name)`, `groupOf(projectId)` and the `folders` map all understand one group level, so page files, overlays, masks, history, sweep and cleanup keep using the resolved project folder. `groups()` counts `projectIds` and sums `pages`; page-count sorts use that total; root rows show groups first and then root projects, each block in the chosen `projectSort`, and inside a group its projects use the same sort. A group row reads `<n> projects · <language summary>` plus its independent `Translated` mark; its `Translated` flag edits only `.group.json`, never a child project. The summary is `domain/groupLanguageSummary`: distinct effective target languages (`project.languages(settings...).second`), one keeps the full language name, several become sorted uppercase BCP-47 tags such as `EN, ES, PT-BR`. `Archived`/`Trashed` group entries store each child's chosen flag and target language so `groupLanguage(defaultSource, defaultTarget)` resolves the same summary in the Archived and Recycle bin windows; when a group is moved to Trash/Archived its folder name gets the same timestamp suffix as a project and its original name is recovered as the name before the stamp (`groupNameOf`).
  **Creating, importing and projects inside groups.** `ProjectRepository.create(name, target, groupName)`, `newFolder(name, groupName)` and imports (`ImportRepository.importProject`, batch images, `KoharuImport`, plus new-archive imports inside `importUris` using `groupOf(current.id)`) place new projects in the open group; at the root they go in `Projects/`. An empty group remains (`0 projects`) until `Disband`. **Project and group folder names are unique per list level** (1.572): root groups and root projects share `Projects/` and stay unique against each other; projects inside one group share that group's folder and stay unique against each other; a group and its child project, projects in different groups, and a project at root vs a project in a group may share a name. `create`, `newFolder`, rename, duplicate, group duplicate, move/ungroup/disband, trash/archive restores, adopt and group create/rename go through `uniqueProjectFolderName` / `uniqueDuplicateName`, which unions the entries in the destination parent folder, so a sibling clash becomes `name (2)` or `name-2` (1.551, 1.572). Guidance profiles are not part of folder naming generally; only `ImportRepository.importProject` passes `avoidProfiles = true` to `newFolder`, and only when `parsed.run.instructionsChosen && parsed.instructions.isNotBlank()`, so an imported chapter with guidance avoids existing profile names and the profile filed by `fileImportedGuidance` shares its name. `uniqueProfileName` only avoids other guidance profiles (1.571), so project/group and profile names may coexist otherwise. Existing duplicate names from older builds are left alone unless renamed or moved. Batch `exportProjectsNow` gives duplicate chapter names unique output names via `uniqueProjectExportName` (`Name`, `Name (2)`) for non-CSV formats, and grouped CSV names use `csvProjectBaseName` first.
  **Group actions and selection.** `StartScreen` shows `GroupRow`s before root `ProjectRow`s; `Move to a group` (or `Move N projects to a group` when several are ticked) on a project's menu sits below `Archive` and opens the move picker directly. The picker lists active groups excluding the one the project is already in, sorted A to Z with `NaturalOrder.key`, then a `Divider()` and the archived groups sorted A to Z, marked `Archived` (1.489: picking one calls `vm.moveProjectsToArchivedGroup`, which moves the project folder into that archived group and leaves the active list); the scrolling list column carries a 14 dp start padding so the scroll thumb sits in a gutter instead of over the folder icons (1.560). It also lists `Create new group` pinned below the scrolling column behind a `Divider()` so it stays visible without scrolling (1.563), and - only while the project is inside a group - `Ungroup` on the same fixed row to the left of it (1.564) to move the target projects back to `Projects/`. `Ungroup` takes only its content width and `Create new group` gets the remaining width (`weight(1f)`, single line with ellipsis only at extreme font scale, 1.565). The result rows of `Ungroup` and `Disband` carry `Undo` (1.564): ungrouping's Undo moves the projects back into the group(s) they came from through `moveProjectsToGroup`; disbanding's Undo calls `ProjectRepository.restoreDisbandedGroup` with snapshots of each `ProjectGroup` and the projects' original names, recreating the group with its original metadata and original name when no project or group folder holds it and moving each project back under its original name (a project/group folder conflict gets a numbered fallback, a same-named guidance profile does not block it (1.569); a missing project is reported and the rest still comes back). The project menu inside a group keeps the label `Move to a group`, never `Ungroup` (1.489). A group row's menu mirrors a project's (`Delete`, `Archive`, `Disband`, `Set as translated`, `Find & replace`, `Duplicate`, `Rename`) with `Disband` in place of `Move to a group`; Delete/Archive/Disband ask first. `Disband` removes only the group shell and moves contained projects to the root, never deleting them. Group and project ticks stay in separate state sets, but a ticked row's menu acts on all visible ticked entries together: `TickedEntries` labels the count `entries` when both groups and projects are ticked (`Delete 3 entries`, mixed confirm dialogs use `vm.deleteEntries`, `vm.archiveEntries`, `vm.setEntriesTranslated`), `groups` when only groups, `projects` when only projects; `Move to a group`/`Ungroup` and `Disband` act on their own kind only. `Delete`/`Archive` on a group moves the whole folder as one Trash/Archived entry (`deleteGroup`/`archiveGroup`, marking every child `deleting`); restoring that entry brings the whole group back, while deleting/archiving an individual project inside a group stays a normal project entry that restores to `Projects/` root. `Select…` covers visible rows in display order (groups then projects); `Export`/`Run...` expand ticked groups to all contained project ids. `Back`/back arrow leaves an open group to the root. The root and group title rows share a 30 dp minimum height so entering a group keeps the card below in the same place, and the group header subtitle is the single line `New projects and imports land in this group.`; the new-project card keeps the same one-line description as the root list (`Create a new project for your pages, translations and exports.`).
  **Archived and Recycle bin groups open to their projects** (1.489): tapping a group row in either window loads its child project folders via `ProjectRepository.archivedChildren`/`trashChildren` and enters the group view (the title is the group name, and the back link or system Back returns to the full list); row menus and selection then act on those child projects, so one project can be restored or (in the Recycle bin) deleted forever while the group stays as the entry, and `Empty bin` is hidden inside a group. Entering a group sets `loadingGroup = true` before the load starts, so no empty-group line flashes; a failed load is logged with `PipelineLog.line` and shows `Could not read the projects in this group. Check phone storage and try again.` instead of looking empty. `ArchivedDialogState`/`TrashDialogState` live in `LemonApp` (1.492), so leaving a read-only preview returns to the same dialog, entered group, `ScrollState` offset and ticks; `prepareOpen` resets them for a fresh opening, and `close`/`leaveGroup` clear them. Non-group archived/trash rows in project search (`SearchResultRow`) are clickable to open the same read-only preview. A project moved into an archived group later stores its move time in `.group.json`'s `childArchivedAt` map (keyed by folder name), so `archivedChildren` gives it its own `archivedAt` (and sort order) instead of the group's original timestamp; `archiveGroup` clears that map because all children are archived together.
-  **CSV and safety in groups.** A root-list `.csv` matches only ungrouped projects; if the name exists inside a group the failed row says `Can't find the project. It might be inside a group.` Inside a group a `.csv` matches only that group's projects, otherwise `Can't find the project in this group. It might be in the project list or another group.` The one exception is a sheet opened from another app (`Open with Lemon MTL`, `ACTION_VIEW`): there is no list level to be scoped to, so `LemonViewModel.importProject(matchAcrossGroups = true)` matches a grouped project by its prefixed name as well, and refuses when the bare name fits several groups (1.516, 1.520). `MainActivity.handleCsvIntent` hands the intent's URI to `LemonViewModel.openCsv`, which routes it: a sheet with `source`/`translation` header cells goes to that import, any other two-column sheet becomes a name map for the advanced renamer (read with `TranslationCsv.records`). Open-project import still targets the open project. **Grouped CSV exports are prefixed with the group name and ` -- `** (`csvProjectBaseName`: `Title -- chapter 1.csv`; root projects stay `chapter 1.csv`), only CSV changes—other formats keep their existing names—and the CSV prompt asks for `Title -- chapter 1 translated.csv`. Shared `csvNameMatchesProject` matches inside group `G` either `G -- <project>` or the legacy bare `<project>` (wrong-group prefixes are rejected); both the preflight `csvTargetsWithTranslations` and the import loop use it, and failure hints recognize the prefixed form. `ExportFormat.CSV.detail` warns not to alter the group, project or CSV file name and that the chatbot's `translated` suffix before `.csv` is correct (1.487). The double hyphen removes the ordinary space-boundary collision (group `A` project `B C` is `A -- B C`, group `A B` project `C` is `A B -- C`); a name that itself contains ` -- `, or a root project literally named `A -- B`, remains an accepted filename collision. **Accepted CSV filename caveats (1.488):** batch export still caps combined `<group> -- <project>` names at 60 characters, so a very long combined name truncates and will not auto-import (single-project export does not truncate); and renaming a group or moving the project between root and group after export leaves the old prefix unable to auto-match until the CSV is renamed. Group move/ungroup/disband/archive/delete block when any child is read-only or holds a matching target lock (`blockLocked`, with the target's own run excluded for archive/delete); archive/delete stop running sessions first, matching single-project archive/delete. Private-storage groups migrate across on the storage grant once, copying only missing child projects (so relaunching never creates `Group (2)` copies). A just-imported project is also merged into its group in `refreshProjects(also)` even if FUSE omits the new folder from that listing. Tests: `GroupSummaryTest`, `ListSortTest` group sort, `ExportNamingTest` duplicate export names, `CsvProjectNamesTest` grouped CSV naming/matching.
- **Instructions are files, one per profile.** The translation guidance lives in
  `Lemon MTL/Instructions/<profile>.txt` beside the project folders (the private
  copy until file access is granted). `SettingsState.instructionProfile` names
  the active one and `instructionProfiles` lists the folder. **There is one
  control above the field - the profile button - and no Save** (1.79):
  `ui/settings/InstructionsEditor.kt` keeps a draft, saves it a second after
  typing stops and immediately when it leaves the screen, and flushes it the
  moment the profile button is pressed, because the window behind it switches
  the file underneath. **Every Run in the sheet flushes first** (1.80): the
  pipeline reads `settings.instructions` when it sends a page, so a draft typed
  in the same second must be written before the first request, not a frame
  later by the sheet's dispose. **The window holds `[+ New profile]`** (switch,
  rename, delete; the last profile can go too. Since 1.574 deleting the active
  profile leaves Settings on `None`: no blank `untitled N` replacement is
  created and no other profile is selected). **A new profile is named by the input bar, not a dialog** (1.334, 1.450):
  `+ New profile` creates immediately with the trimmed input, or `untitled N`
  from `Untitled.profileName` when the field is blank - the next number past the
  stored counter and the profiles already on disk, like a project import (1.335).
  `uniqueProfileName` numbers one already taken, and the window closes; a
  created `untitled N` moves `untitled_profile_counter`
  (`noteUntitledProfile`), so a rename or a delete never hands the number to
  the next profile. Settings saves its field into the old profile first. A
  rename to a name another profile
  already holds gets ` (2)`, ` (3)` … from `uniqueProfileName`, like a project
  rename (1.228); the profile being renamed is excluded, so keeping its own
  name is a no-op. The suffix is sized to stay inside the 60-character name cap
  (`domain/uniqueName`, 1.229), and a target that still exists is refused
  rather than overwritten. Its *Recycle bin…* is dimmed while the
  bin is empty (1.225), the project list's rule: the window reads
  `Trash/Instructions` when it opens (`LaunchedEffect` → `refreshInstructionTrash`)
  so the button knows before it is tapped. **Its rename dialog focuses the name
  field when it opens** (1.196) - the project rename's 150 ms wait, because the
  window is not focus-ready in the first composition - so a rename is tap, type,
  done rather than tap, then tap again.
  **`[+ New profile]` belongs to the slot whose window was opened** (1.194,
  1.334): from a chapter's primary slot the new profile replaces the primary and
  the secondary is kept; from the secondary slot it becomes the secondary and
  the primary's text, own guidance and profile are untouched; in Settings it
  becomes the app default's active profile. `newProjectInstructionProfile`
  files guidance the chapter typed itself only when the primary is the slot
  being replaced, so a secondary-slot creation never touches it. Settings'
  active profile is left alone from the sheet, because the sheet's switch is
  the chapter's.
  **`Copy profile and rename` was removed in 1.330** (1.242-1.329): it filed the
  chapter's current guidance as a profile named after the project, which was the
  manual way to pair a general rule with a per-title one. Two profile slots do
  that directly now, so the button, the copy dialog and
  `LemonViewModel.copyProjectGuidance` are gone. The import path still files an
  imported chapter's guidance (`fileImportedGuidance`, 1.189) - that is
  unchanged.
  **Picking another profile while the chapter holds its own text warns first**
  (1.330): `InstructionProfilesDialog` takes `ownGuidance`, and a row then opens
  a *Switch profile?* dialog saying the text moves to the **Recycle bin**; a
  chapter following a profile or Settings switches at once. The switch files
  that text as `<project name>` in `Trash/Instructions/` (`trashInstructionsText`,
  1.412, timestamped like a deleted profile) before changing the scene. A
  failed trash write opens the switch-anyway warning (`UiState.switchProfilePrompt`,
  drawn by `LemonApp`, 1.413): *Switch anyway* proceeds with the switch and
  loses the own guidance (the user was told to copy it first), *Cancel* keeps
  the chapter on `This project`; nothing is dropped silently. The switch job is
  `profileSwitchJob`, joined by `settleInstructionWrites()` before a run, and
  `openProject`/`closeProject` clear any stale prompt (1.415). A failed scene
  write reports *Could not save the profile* and leaves the chapter unchanged.
  **A profile write that fails is reported, not assumed** (1.243, edit paths
  1.415, 1.416): `ProjectRepository.writeInstructions` answers whether the file
  landed, `writeInstructionsResult` tells `Written`, `Missing` and `Failed`
  apart, and every path that is about to point something at a new name checks it -
  *+ New profile* in Settings and in the sheet, a Settings switch, a
  rename, and the import filing (`fileImportedGuidance`, which then leaves the
  guidance in the scene). Edit paths also check the write result: a failed
  Settings debounce reports *Could not save the profile…* without changing the
  file, while primary-profile and second-profile edits also restore the cached
  profile text; the close-time flush logs a failure. An explicit edit to a
  profile whose file was deleted externally reports *That instructions profile
  is no longer available* and leaves cache and scene unchanged instead of
  silently accepting the edit (1.416). A profile file created by a new-profile
  or filing step is discarded if the scene save (`updateScene`) fails (1.416);
  `updateScene` catches save failures and returns null so the guidance flows
  report the error rather than throwing. `renameInstructionProfile` uses
  `writeInstructionsResult`, so a vanished source is reported as missing
  (1.418); `newInstructionProfile` and `selectInstructionProfile` save the held
  draft into its named profile with `createIfMissing = true`, recreating a file
  deleted externally so `+ New profile` and switching profiles never block or
  drop the draft (1.419, 1.420). `newProjectInstructionProfile` updates
  the untitled counter on the main thread. `deleteInstructionProfiles`
  reports files that could not move to the Recycle bin instead of claiming a
  clean delete (1.416). `noteUntitledProfile` runs on the main thread after the
  IO block (1.388, 1.416). Nothing names a file that
  is not there; on a failed Settings edit the editor text remains visible with
  the error, but the profile file stays at its previous content. Before, the new profile looked created, then vanished at the
  next launch while the chapter quietly fell back to Settings.
  **The window's buttons and description stay; only the list scrolls** (1.247):
  *+ New profile*, the line about the files and the
  pending-copy notice sit in a fixed block, and the profiles scroll under them
  in their own block (`DialogContentMaxHeight` around both, `weight(1f, fill =
  false)` on the list, which also carries the bar). Archived, both recycle bins
  and the provider picker split the same way. **Each row prints its word count**
  under the name, `pluralize(words, "word")`, from
  `SettingsState.instructionWords`: `domain/wordCount` over the texts already in
  memory, refreshed whenever the folder is read or a profile is added, so a new
  blank profile reads *0 words*.
  **The list sorts and selects** (1.370, creation orders 1.414, persisted
  1.415): a `Sort` menu above the profiles offers `A → Z`, `Z → A`,
  `Most words`, `Least words`, `Newest created` and `Oldest created` (stored in
  `instruction_sort`). Creation times are observed once from
  `ProjectRepository.instructionCreatedTimes()` and persisted in
  `SettingsRepository.instructionCreatedRaw` (`name|millis` lines, mirrored);
  edits and renames keep the stored time, deletes prune it, and missing times
  sort last in both creation directions. The rows are numbered with
  `RowTickAndNumber`, a long
  press slides a selection, and `Select…` opens the shared dialog. The trash
  still deletes its own row when nothing is ticked, or the ticks when some are;
  deleting the last profile is allowed and leaves Settings on `None` with no
  replacement profile (1.372; changed in 1.574). Ticks are filtered through `ListSelection.existing`
  so a rename or external delete drops stale names before the count or trash
  sees them; a `LaunchedEffect` also prunes the raw `selected` set when the
  profiles change, and `FontsTab` does the same for font ids, so restoring an
  older profile/font with the same name cannot revive a stale tick (1.400). The
  drag surface sits on the scrolling viewport for edge
  auto-scroll; `noteUntitledProfile` runs on the main thread after the IO block
  (1.388, 1.416), including `newProjectInstructionProfile`. Slide-select guards
  every row control (tick, menu, edit, delete, eye) against `clickMuted` (1.416).
  **The same editor is in two places**: Settings → Translation and the run
  sheet's Output section share `ui/settings/InstructionsEditor.kt` and
  `InstructionProfilesDialog.kt`, so the two cannot drift - the sheet's copy
  had been a single-line field, which hid everything past the first line.
  **The two are not the same switch** (1.189): in Settings the profile is the app
  default (`selectInstructionProfile`), while in a chapter's sheet it is that
  project's own (`selectProjectInstructionProfile`, which takes the profile's
  text and records it in `RunChoices.instructionsProfile`). A project that owns a
  profile - an imported chapter - therefore shows its own name on the button and
  keeps it when Settings changes.
  **One rule decides the guidance and what the button says** (1.194):
  `RunChoices.guidanceSource(profileKnown)` answers `PROFILE` (it names a file
  that is there), `OWN` (legacy or import-fallback scene text no profile holds
  - the button reads *This project*; editing the primary field no longer
  creates this state, 1.411) or `SETTINGS` (it chose nothing, or its profile is
  gone). `Project.effectiveRun` resolves the text with it, `InferenceSheet` labels the
  button with it, and `ExportManager.guidanceOf` reads the same files, so the
  field, the button, the run and the exports cannot disagree. Do not compute the
  label or the text anywhere else.
  **The list is read when the window opens** (1.78): the names load with the
  instructions at startup, so a dialog opened in the first moments of a cold
  start could show nothing until a profile was created, which refreshed it.
  `vm.refreshInstructionProfiles()` re-reads the folder on open (text left
  alone, so a draft survives). `SettingsState.instructionProfilesLoaded`
  (1.376) separates loading from empty: false at start, set true by
  `applyInstructions` and `refreshInstructionProfiles` (and carried across
  `setProvider`); the dialog says *Reading profiles…* only while false, and
  *No profiles yet.* once the read finished with an empty list.
  `ProjectRepository.migrateInstructions` moves the old single
  `Instructions.txt` to `Instructions/Default.txt`, copies private profiles out
  **once** after the grant (a marker, `.instructions-migrated`, in the storage
  root), and runs at launch and on resume. The copy only happens when the
  public folder has no profile: copying the stale private files on every load
  resurrected a profile the user had renamed or deleted (1.227). Do not
  make the preference the only copy again.
  **A failed copy is reported, not lost** (1.230): the pass writes
  `.instructions-migrating` first and `.instructions-migrated` only when every
  private file is in public; each file is copied to `<name>.txt.part` and
  renamed into place, retried twice. `migrateInstructions` returns the names it
  could not copy, `SettingsState.instructionImportPending` carries them, and
  the profiles window and the instructions card (Settings → Translation and the
  run sheet's Output, 1.232) show one line with *Retry* (the window also has
  *Dismiss*, session only).
  The next launch tries once more; there is no permanent skip. `InstructionCopy`
  holds the copy, `domain/InstructionMigration` the state. The pass is
  serialized (`migrationLock`), and before the grant the old single
  `Instructions.txt` is moved into the private folder too, so the first grant
  copies it (1.231).
- **A read failure is not a blank profile** (1.391): `ProjectRepository.readInstruction`
  tells `Text`, `Missing` and `Unreadable` apart (logging an unreadable file), and
  `loadInstructions`/`refreshInstructionProfiles` keep cached text instead of
  replacing it with `""`. `profileReadFailures` marks unreadable profiles; every
  automatic write skips them (the Settings typing debounce, project primary and
  second-profile saves, profile switch/rename/new-profile flush, and close-time
  `writeInstructionsNow`), and the active field keeps its last held text rather
  than displaying blank. An explicit edit clears the failure and may write.
  `ExportManager.guidanceOf` resolves profiles through the view model's
  `exportGuidance` callback (fresh file read, or cached/scene fallback when
  unreadable), and `selectProjectInstructionProfile` accepts an unreadable known
  profile with its cached or scene text. Renaming migrates `profileTexts` and
  `profileReadFailures` to the new name and preserves the active held text
  (`renameProfileCache`, `loadInstructions(preserveTextFrom = ...)`), so an
  unreadable active profile is not blanked by a rename.
  `writeInstructions(createIfMissing = false)` also stops a stale or delayed
  write from recreating a deleted profile. `deleteInstructionProfiles` settles
  pending guidance writes first and takes the same `instructionWrites` lock
  while moving files, so the latest draft lands in the Recycle bin and a queued
  300 ms write cannot resurrect the profile. `InstructionsEditor` saves on
  dispose only when the draft actually differs from the saved text.
- **Guidance in a returned CSV is ignored.** The writer still puts the generated
  prompt and the active instructions above the header so the chatbot has context,
  but importing a `.csv` applies only the table rows and leaves the active
  instructions profile alone: a returned sheet tends to carry outdated guidance,
  and anyone who wants it can copy it by hand. This applies in the editor and on
  the project list; `TranslationCsv.parse` still finds the header by a whole cell
  named `source`/`translation` and skips the quoted `#` rows above it.
- **The project list takes a batch.** `StartScreen`'s Import uses
  `OpenMultipleDocuments`; `vm.importProject` imports every file and stays on
  the list for every import, single file included: nothing opens itself.
  `createProject` does the same (`Created <name>` and back to the list), so a
  batch of new or imported projects is a list of rows, not a trip in and out
  of each one. **The rows are part of the page's scroll** (1.244): the project
  list is a plain `Column` inside `StartScreen`'s `verticalScroll`, not a
  six-row `LazyColumn` with a scroll of its own, so a long list keeps going and
  the whole screen scrolls as one. **The row is brought into view** (1.187):
  `UiState.revealProjectId` names the project just made, and its row answers
  with a `BringIntoViewRequester` inside the page's scroll - without that a
  create looked like it had done nothing until the list was reopened. Drag-
  select scrolls the page's `ScrollState` by its edges, and the page's
  `verticalScroll` is off while a drag runs, since the rows no longer own one.
  **An import reports itself in the activity bar.** `importProject` adds an
  `Importing…` entry before it reads anything and settles it in six seconds,
  the way an import inside a project already did: without it a 38-image batch
  read as a button that did nothing. `finishActivity` takes a `title`, so the
  entry is renamed as it ends: *Imported 1 project* (or the join of what the
  batch did) on success, *Import failed* when nothing was imported or applied
  (a "skipped" file is not a success) or when the batch threw. The reason is the
  entry's detail, which the activity row draws as a second line - *1 file skipped:
  not a project, readable page or translation sheet* (1.267). Both surfaces draw
  it, the footer panel and the canvas strip (1.269). A sheet that names no
  project is not a skipped file: it reads *N sheet(s) skipped: no project with
  that name* (1.270). No banner is posted
  for an import on either path (1.264): the row is where the result belongs, and
  the old toast covered the footer. An in-project import that added nothing and
  applied nothing is a FAILED row titled *Import failed*, with the same reason
  line as the list, rather than "Nothing new was imported" (1.268, 1.269).
  **An import into an open project does not overwrite edits made meanwhile.**
  `importing` blocks a run, a page job and an export while whole scenes are
  written, and the finishing `mergeImport` keeps the live pages, takes an
  imported translation only on a box still blank, and appends the pages the
  import added. The import's own saves start from its snapshot, so replacing
  the open scene with it would drop a translation typed during a long batch.
  **A truncated image is skipped, not imported.** `SceneFiles.isCompleteImage`
  checks the end marker (JPEG FFD9, PNG IEND, GIF 3B, WebP's RIFF length) before
  a page is written, and a project-archive entry that fails the same check stays
  missing so the import fails by name. A stream that stops early still decodes
  - the rows that arrived, black below - which is how one page arrived cropped.
  **Plain images in one batch become one project**, with the pages in the
  natural order of their names - a chapter picked as 38 files used to make 38
  projects of one page each. The import sorts the picked files itself (1.337),
  as an archive's entries already were, because the picker's order is the file
  system's: "10" can arrive before "2". Its name is `untitled N` from the counter `SettingsRepository`
  keeps (`untitled_counter`, never reset), so the second import is `untitled 2`
  even after the first was renamed or deleted; `Untitled.highest` raises the
  number past any `untitled N` already on disk. Archives and translation sheets keep their
  own path, so a mixed batch gives one project for the images plus whatever the
  archives are. The empty-project guard still runs: a batch nothing could be read
  from is deleted again and counted as skipped.
  A `.csv` there is not a project: `TranslationCsv.projectNameOf` strips
  ` translated` (or the older `_translated`), the name is compared in
  exporter-safe form, and the sheet is applied to the matching project. Since
  1.480 the match is scoped to the open list level: at the root only ungrouped
  projects match (a sheet naming a project inside a group reports `Can't find
  the project. It might be inside a group.`); inside a group only that group's
  projects match (otherwise `Can't find the project in this group. It might be
  in the project list or another group.`); an open-project import still targets
  the open project. Since 1.486 grouped CSV exports are named `<group> -- <project>.csv`
  and `csvNameMatchesProject` accepts either that prefixed name or the older
  bare `<project>.csv` inside the group (see the grouping section above). The
  rows carry the same tick as the pages rail; the header has *Select…* (all,
  none, or a range); the Export button sits beside Create and Import, dims with
  nothing ticked, and opens `ui/start/ProjectExportSheet.kt`, which exports
  every ticked project in full with one activity (`vm.exportProjects`).
- **A page moves by number.** The row's menu has Rename, Move up, Move down and
  Delete, and `Move…` for any distance: a dialog takes the position (1-based,
  clamped) and the move is one undo step, a no-op when the page is already
  there. The Rename and Move dialogs focus their field on open.
  **A row's menu acts on the ticks only when that row itself is ticked** (1.435): with pages ticked, a ticked row's Move / Delete / Reviewed acts on the ticks, while an unticked row's menu acts on that row alone. The move rows read *Move 2 selected pages up / down / …* and the maths is `domain/PageOrder` - `step` walks a run one place, `to` gathers the ticks at the position asked for. A run shifts together, and a ticked page at the edge stays put while the rest move, so ticking page 1 as well never freezes them. `Move…` keeps the ticks in their order and says which page is first. Rename stays the row's own, like the project list's. A ticked page's menu also toggles `Reviewed` (one undo step, shown as a `Reviewed` line on the row), and its `Clear translation` action (1.475) clears every translation on the row's page or the ticked pages after a `DeleteSelectedDialog` confirmation, disabled when no target carries a translation. `domain.clearPageTranslations` resets each cleared layer's `breakText`/`breakLines`/`breakParagraphEnds`/`breakSize`, leaves source text and frames alone, and `vm.clearPageTranslations` applies it in one undo step.
  It exists because an imported page lands last and
  walking it into place with Move up on a 38-page chapter was the only way.
  **The drawer sorts the chapter by name on request** (1.337): *Sort by name*
  sits beside *Select…* in its header and asks first, because the page order is
  the chapter and a mis-tap must not reshuffle it. A single page has no order:
  the action stays in place, dimmed, so the header does not shift when the
  chapter gains its second page (1.341). `domain/PageSort.byName`
  reads the labels through `domain/NaturalOrder`, the same key the project list
  uses, so 2 precedes 10 and a case difference does not decide; an unlabelled
  page goes last, equal names keep their order, and a chapter already in order
  costs no undo entry. The sort is one `mutateProject`, so Undo brings the old
  order back; the open page stays open because `activePageId` is an id, not a
  position. The result is a row in the activity strip (*Sorted 38 pages by
  name*, or *Pages are already in name order*) rather than a banner, since the
  drawer covers the canvas. It is the fix for an import that arrived in the
  picker's order; a new import already sorts its own files.
- **The page a project was left on comes back.** `last_page_<projectId>` in
  `SettingsRepository` (`lastPage`/`setLastPage`) holds it; `vm.selectPage`
  writes it - and so do `deletePage`/`deletePages` when they move the canvas off
  a page that is going - and `openProject` restores it, falling back to the
  first page when it no longer exists. Positions are not stored: the page id
  is, so a reordered chapter still opens on the same artwork. It survives the
  app being closed and, through `SettingsMirror`, an uninstall.
- **The project keeps its stage ticks, scope, ticked pages, languages and
  guidance; the models are the app's** (1.210/1.212/1.218/1.221). A chapter owns
  the stages it ticked, its scope, the pages ticked in its drawer, its source
  and target language and its guidance. `Project.run` (`RunChoices`) carries
  `stages`/`stagesChosen`, `scope`, `selectedPages`, `instructionsChosen`,
  `instructionsProfile` and `languagesChosen`; the four `*Model` fields of
  1.181-1.209 are ignored when an older scene is read (`ignoreUnknownKeys`).
  The ticks, scope and ticked pages are **local to the phone**:
  `Project.effectiveRun(...)` takes `run.chosenStages()`, falling back to every
  stage when the chapter never ticked its own (1.217), `openProject` reads
  `run.scopeOrDefault()` and the saved page ids filtered to pages that still
  exist (1.218/1.221).
  `ExportManager.archiveScene` removes
  `stages`/`stagesChosen`/`scope`/`selectedPages` from the project zip, and
  `putHistoryEntry` does the same in an exported history, so an export
  carries only the pair and the guidance - the shape 1.211 wrote; the importer
  drops any ticks an older archive still names. The sheet writes the ticks
  through `vm.toggleStage` (the open project's
  `run` when there is one, `settings.runStages` on the batch sheet), the models
  through `vm.updateSettings`, and the languages and guidance through
  `setProjectLanguage`/`setProjectSourceLanguage`/`setProjectInstructions`;
  `vm.updateRun` is gone. `openProject` puts the chapter's ticks in
  `_state.stages`, `closeProject` puts the list's back, and
  `restoreSettings` never overwrites an open chapter's ticks. The pipeline reads
  the same effective object (`Pipeline.useRun`), so the engines and the sheet
  cannot disagree; `ensureModelsFor` and `settingsFiles` count the Settings
  models. `instructionsChosen` still tells a project whose guidance was
  deliberately cleared apart from an old one whose empty field means "never
  set".
  **The provider is part of that one choice** (1.192, 1.210): the service and
  its model are held in Settings. The sheet's *Provider* and *Provider model*
  rows write Settings (`vm.setProvider`, `updateSettings { geminiModel }`), so
  switching in one chapter changes it for every chapter and for Settings →
  Provider - which is what a user expects of "the provider", and it also makes
  the batch's missing-key check correct, since the key it tests is the key the
  run will use. `RunChoices` no longer has `provider`/`model`; a scene that
  still carries them (1.181-1.191) decodes with them ignored, which is why
  `HistoryCodec`'s Json is `ignoreUnknownKeys`.
  `Pipeline.translatePages` reads `settings.providerId` / `settings.model(...)`.
  **The source language is the chapter's too** (1.193): `Project.sourceLanguage`
  is blank by default and a blank follows Settings, so a chapter translates from
  its own source once the sheet names one and from the app default until then -
  the target is always the chapter's, seeded at create. `Project.effectiveRun`
  resolves the pair, the pipeline uses `run.sourceLanguage`, and the exports name
  the same: `ExportManager.languagesOf(project)` feeds `export.txt` and a resolved
  copy goes to the CSV prompt and the `.khr` tag. `Languages.SOURCES` and
  `Languages.TARGETS` are sorted A → Z (1.427), and both Settings → Translation
  and the run sheet read those same lists, so the dropdown order cannot drift.
  **A scene from before the language sheet follows Settings** (1.199): every
  project written by 1.163 carries `"Japanese"`/`"English"` because those were
  data-class defaults and `ProjectRepository` writes defaults; the old pipeline
  never read them. `Project.languages(defaultSource, defaultTarget)` is the one
  rule - `RunChoices.languagesChosen` keeps a pair the sheet picked, an unmarked
  scene keeps a value that differs from the legacy default (it can only be a
  pick), and anything else resolves Settings. `setProjectLanguage` /
  `setProjectSourceLanguage` set the marker, `ProjectRepository.create` does too
  (a created chapter keeps the target it started with), a `.khr` import marks a
  pair its tags name, and neither `updateSettings` nor a run writes the open
  project's language any more. `ExportManager` writes the resolved pair into the
  project zip and marks it chosen, so an archive carries the pair it ran with.
  **The scope and ticked pages belong to the chapter**: `UiState.scope` is the
  open chapter's, saved in `RunChoices.scope` (1.218), and a new chapter starts
  at *Current page*. `UiState.selectedPages` is saved in
  `RunChoices.selectedPages` (1.221), so leaving and reopening restores the
  drawer's ticks; a deleted page is dropped from both. The stage ticks on the
  batch sheet (no project open) are that sheet's own set, in `run_stages`; a
  batch runs each project with its own languages and guidance and the app's
  models, and shows no Output section at all.
  **Settings stays the defaults a new project starts from** (1.187): a project
  is created with `settings.targetLanguage` (`ProjectRepository.create(name,
  targetLanguage)`), because before that the data class's "English" won and a
  user whose default was French got English chapters. Since 1.573 the primary
  guidance profile is copied the same way, once, from Settings' active profile
  (`create`, image import, adopt/recover, `.khr` and project-archive import);
  `None` is copied as a blank profile with `instructionsChosen = true`. After
  creation the project's profile is its own setting and changing Settings'
  active profile never moves it; the profile's *text* stays shared through its
  file. Existing follow-Settings projects are pinned once by
  `ProjectRepository.pinLegacyProfiles` after profiles load at startup, on
  refresh and as an editable open safety net; read-only previews are not
  written. **Auto-select secondary profile from project name** (Settings →
  Translation, directly below the `Instructions` headline;
  `auto_secondary_profile`, off by default)
  fills a blank secondary slot with the longest existing profile whose name
  starts the project name at a word boundary (`domain/matchingSecondaryProfile`,
  case-insensitive, never the primary profile); it applies on creation/import,
  on open and before a single or batch run, never on list refresh or when the
  setting is enabled. Clearing the secondary slot by hand, deleting its profile
  or choosing the primary profile that was also the secondary sets
  `RunChoices.autoSecondaryDeclined` (persisted in the scene and the profile-slot
  manifest) so the slot stays empty until another secondary is picked or
  created; filling a matching scene still saves it in the split format (1.579).
  The language and guidance
  a project owns are also kept out of reach of three other paths: `undo`/`redo`
  restore the scene through `keepRunSettings`, which carries the language,
  guidance, run choices, last-open stamp and translated mark over, so undoing
  an edit does not flip the sheet back; `applyInstructions` (a profile switch)
  only writes Settings - it used to copy the text into the open project and,
  since 1.181, pin it there with `instructionsChosen = true`, which made that
  chapter stop following the profile; and `updateSettings` no longer copies the
  instructions either (1.205) - typing in *Settings → Translation* while a
  chapter is open used to overwrite that chapter's own guidance with the
  Settings text. `updateSettings` now also moves `profileTexts[active]` at
  once (1.573), so every project pinned to that profile sees the edit without
  a reload, and restores the previous cache on a failed write.
  `closeProject` puts `_state.stages` back to the list's `runStages`; the
  open chapter's own ticks were saved with it (1.212). Settings →
  Pipeline's *Download* counts Settings' own pickers (`settingsFiles()`), which
  are the models every run uses.
  **An imported chapter's guidance is a profile of its own** (1.189): the
  archive's scene carries the text, and the import files it as
  `Instructions/<project name>.txt` (1.451: originally `newFolder(name, reserveProfile = true)` picked one name free in both `Projects/` and `Instructions/`; since 1.572 project/group folder names are unique per list level (parent folder; 1.551 made them global until then), and since 1.571 an import carrying chosen non-blank guidance makes its folder avoid existing profile names, so the filed profile shares the project name), records it in
  `RunChoices.instructionsProfile`, and leaves the user's own profiles untouched
  - the text used to ride in the scene as an invisible override while the sheet
  still named Settings' profile. `Project.effectiveRun` takes the profile's text
  through `profileInstructions`, resolved from the view model's `profileTexts`
  (every profile read when the folder is), so the file is what runs and the
  scene's copy is a cache; editing the text in the sheet writes the file too.
  **The primary instructions field edits the profile its button names**
  (1.411), never creating scene-only *This project* guidance: a legacy chapter
  still following Settings writes Settings' active profile exactly as Settings ->
  Translation does (through `updateSettings`, clearing a dangling deleted-profile
  reference), a chapter with
  its own profile writes that profile's file and cache, and legacy or
  import-fallback own guidance is filed as `<project name>` on the first edit
  before the text lands. **Own guidance is also filed whenever a chance
  appears** (1.412, tightened 1.415): `adoptOwnGuidance` retries on
  `openProject` (`adoptGuidanceJob`, joined before a run), `reloadInstructions`
  and `refreshInstructionProfiles`; blank own guidance is left alone instead of
  creating blank profiles. Since 1.573 one shared `fileOwnGuidance` is used by
  `adoptOwnGuidance`, `fileImportedGuidance` and the own branch of
  `setProjectInstructions`: when `Instructions/<project name>.txt` already
  holds exactly the same text it is reused (a shared profile, no `(2)` file),
  otherwise the next unique numbered name is written; `created` tracks whether
  a new file must be discarded if the scene save fails. A failed write leaves the
  content-bearing `This project` intact for the next attempt (a numbered
  profile is preferred over overwriting or losing text).
  `InstructionsEditor`'s second slot already worked this way.
  **The sheet's profile switch belongs to the project**
  (`selectProjectInstructionProfile`): the chapter takes that profile's text and
  records it, where Settings → Translation keeps `selectInstructionProfile` for
  the app default. A switch made for one chapter must not change another's.
  **A profile that is gone is not named and not used** (1.194; revised 1.573):
  a missing primary file resolves to `GuidanceSource.NONE` (no primary
  guidance, never Settings' active profile), and deleting one the chapter
  points at clears the reference, sets `instructionsChosen = true`, clears the
  cached scene text and becomes the explicit `None`; a secondary profile stays
  and still joins. On an editable open a stale missing reference is cleared and
  saved; a read-only preview reads it as `None` without writing. The button and
  the field are derived from that one rule (`GuidanceSource`), so the button
  cannot name one profile while the field holds another text;
  `setProjectInstructions` never recreates a missing profile file, ignores an
  own-text save that
  changes nothing, and always writes an own profile's file and cache on an
  explicit edit even when the scene cache already matches. That is why opening
  and closing the sheet no longer pins the chapter to a copy of Settings'
  guidance. `None` is also available as a button left of `Recycle bin…` in
  `InstructionProfilesDialog` (1.573): in Settings it sets
  `instructionProfile = ""` (accepted by `loadInstructions`, which then does
  not seed or select a profile; the instructions field hides), and in a project
  it clears the primary profile and guidance while keeping a secondary; in the
  secondary slot it clears that slot. A project with blank own text
  (`instructionsChosen = true`, blank profile, blank instructions) displays
  `None`. Since 1.574 a saved active profile whose file is missing also becomes
  `None` in `loadInstructions` instead of selecting the first profile (only the
  fresh-install default seeds `Default` from `settings.instructions`), and
  deleting the active profile always leaves Settings on `None` with no
  replacement or auto-selection. The `Switch profile?` guard counts only
  `run.primaryInstructions`, so a `None` primary with a secondary profile does
  not claim own guidance, and the obsolete “Re-select Primary instructions
  profile…” hint is gone (1.574).
  **A chapter can add one more profile, never more than two** (1.329). The
  chapter's card carries two buttons - *Primary instructions profile* and
  *Secondary instructions profile* - and one field per profile; each field saves
  into its own file, and an empty second slot shows no second field. Naming the
  profile the primary already shows clears the slot (`selectProjectInstructionProfile2`),
  in either direction, so one profile stays one profile. The profiles window it
  opens is titled for the slot it fills; the old “Re-select Primary instructions
  profile…” line under the second slot was removed in 1.574. Nothing is merged on
  disk: `domain/combineGuidance` joins the two texts with `\n\n---\n\n` at the
  moment a run, a `.csv` export or a project zip needs one string, so an edit to
  either file is what the next send carries and a paused run keeps the text it
  started with. The scene keeps both names (`RunChoices.instructionsProfile2`);
  a legacy chapter still following Settings joins Settings' text with its
  second profile until the 1.573 pin. **Deleting a profile clears only
  the slot that names it** (1.336; 1.573): `RunChoices.withoutProfiles` makes a
  deleted primary an explicit `None` (`instructionsChosen = true`, blank
  profile) and `Project.withoutProfiles` clears the scene's cached text too,
  leaving the second untouched; a deleted second is blanked alone - a profile
  action never touches the other slot, and the primary never falls back to
  Settings. Settings itself stays a single profile, and the project archive
  pins the joined text and clears both names, so an imported chapter starts on
  one profile again.
  **A chapter-level profile action is an edit and says so on a read-only
  project** (1.339): the primary and second switches, both text fields and
  *+ New profile* call `blockReadOnly`, so the *Read-only project* dialog
  explains the refusal instead of the tap doing nothing; the two fields ask
  only when the save would change something, because the editor flushes on
  close. **A profile created from the sheet is applied to the scene on disk**
  (1.339): `ProjectRepository.updateScene` re-reads under the save lock and
  transforms only the run choices, so a page a run wrote while the profile file
  was being created survives. The own-guidance filing path uses it too, and
  keeps the second slot for a local chapter. The open chapter's own state takes
  only that run-choice change (1.340), never the whole scene read from disk, so
  a page the run merged after that read is not dropped from the view model
  either.
- **Page bar.** `ui/editor/PageNavBar.kt` is the `« ‹ n/total › »` strip above
  the toolbar. The outer arrows are deliberately 30 dp with muted 14 dp glyphs;
  do not "fix" them to 48 dp touch targets — the small size is the anti-mis-tap
  design the user asked for. They are also **hold-to-jump** (`HoldPageButton`):
  1 s with a ring filling, and a tap does nothing, because a thumb aiming for
  "next" kept landing on "last". The ring exists **only while an end button is
  held**, and it fills on **both** ends whichever one is pressed — the progress
  is hoisted to `PageNavBar` (`holdProgress`) and passed to both buttons. An
  idle end button shows just its arrow: a permanent track read as a progress
  circle that was already used. The counter opens the go-to dialog, and a page
  chosen there fits to the screen (that is the one page change that does not
  keep the zoom). **Holding the inner next/previous arrows for 400 ms marks the
  current page `Reviewed` and turns the page** (1.441, ripple restored 1.442): a
  tap still turns on release, the hold keeps the buttons' normal press ripple
  (emitted through a `MutableInteractionSource` while it runs) but draws no hold
  progress ring, and a reviewed current page shows a short theme-primary bar
  above the counter (`PageNavBar(reviewed = ..., onMarkReviewed = ...)`).
  **With a text box selected the same strip moves and turns it.** `PageNavBar`
  takes `selectionCount`; above zero it draws four arrows (`← ↑ ↓ →`) in place
  of the page controls, and `vm.nudgeSelection` moves every selected box by
  `settings.arrowStep` page pixels. One undo entry per tap, and the box keeps
  the frame it lands on (`autoFrame = false`) exactly like a drag. The step is
  *Arrow button step* in Settings → Fonts, above Custom fonts
  (`arrow_step`, 1-50, default 5). A matching **Rotate button step** card just
  below sets `rotate_step` (1-90 degrees, default 5, 1.434), so the rotate
  arrows' step is configurable too. Two more cards below those set how far the
  size bar's steppers move (1.526): **Font size step** (`font_size_step`, 1-24,
  default 1) and **Border width step** (`border_width_step`, 1-16, default 1).
  Both feed `vm.stepFontSize`/`vm.stepStrokeWidth`, so one press of the bar's
  `[<]`/`[>]` moves by the configured amount; the font size still steps each
  selected box from its own drawn size through `domain/FontSteps`. **Font size
  pivot** (`font_size_pivot`, default `Center`) chooses which point of the box
  stays fixed while `fontBox` scales it: Center, Top, Bottom, Left, Right, Top
  left corner, Top right corner, Bottom left corner or Bottom right corner
  (`PageRenderer.scaledFrame` / `frameForInnerExtent` take the pivot). It applies
  to typed and preset font sizes as well as the stepper, but not to resize
  release (`snapFrame`), bubble fit or the minimum-size action; an edge or corner pivot can
  grow a box past the page edge (nothing clamps a box to the page). **A pressed move arrow repeats** (1.200,
  immediate since 1.201): it moves once as the finger goes down and then every
  100 ms until the release, through `vm.nudgeSelectionHeld`, which does not
  record - so the whole press is one undo entry and the debounced save writes the
  last position, not twenty scenes. `NudgeButton` runs the gesture with
  `detectTapGestures(onPress = ...)`: no hold threshold, so a quick tap is one
  step and the repeat is predictable from the first touch. **The rotate
  buttons are part of the same
  group** (1.174, tightened in 1.175): `RotateLeft`/`RotateRight` turn every
  selected box by `PageNavBar`'s `rotateStep` degrees (`settings.rotateStep`,
  default 5, 1-90 since 1.434; `vm.rotateSelection` receives the signed
  degrees, the angle wrapping through `Rotation.normalize`) and take the identical pressed gesture -
  `vm.rotateSelectionHeld` for the repeats, one undo per press (1.202). They
  take an 8 dp
  spacer like the arrows do and sit in the centred group with them, so the six
  buttons are evenly spaced and the outer two never reach the eye at the left
  or the borders button at the right. An earlier pass parked them in
  `Box(weight(1f))` gaps, which laid them over those two corner buttons.
  **The drawer opens from the edge, not from a swipe on the page** (1.321): its
  content-wide swipe stole a box drag in the middle of the screen, so
  `ModalNavigationDrawer` gets `gesturesEnabled = drawerState.isOpen` - the
  swipe is the way to close it, and Material's scrim tap stops working when
  that is false, so it cannot simply be off. Opening is the 16 dp edge strip
  and the title bar's Pages icon. A thumb that drifted sideways while holding
  an arrow used to open the drawer (1.236); with the swipe off while closed
  that is gone, and `PageNavBar` no longer reports holds to the host.
  **The title bar names the page it is showing** (1.168): `EditorScreen`'s
  subtitle is `page <n> · <label> · <w>×<h>` — `page 9 · 00149 · 1350×1920` —
  where `<n>` is the page's place in the project and `<label>` the imported
  file's name, dropped when a page has none. It used to be the label and the
  resolution alone, which told the user nothing about which page of the chapter
  they were on.
- **Threading.** `ai/Threading.kt` maps High/Medium/Low/Off to a core count
  (capped at six); the LiteRT interpreter and the ONNX sessions take it, and
  the pipeline reopens its engines when the setting changes, at the start of a
  run. **The pipeline's own CPU work runs on `Threading.cpu`**, a fixed pool
  (two to four threads) created at `THREAD_PRIORITY_DISPLAY`; `Pipeline.run`,
  CharSpot, PaddleOCR, `InpaintEngine` and the detection pools all use it. A
  backgrounded app is scheduled behind the screen, and the default pool's
  threads keep the default nice value; the native runtimes own their own worker
  threads, which this does not change. The default is Off - one core - since
  1.66: the coolest first run, with
  the About tab's *Processing* card telling the user to raise it for more speed.
  That card also says Android throttles a background app, so a floating
  window or split screen can keep a long run at full speed, and offers the
  battery-optimisation allow-list. Every other
  mode is an explicit choice, so an install that saved High
  stays on High. CharSpot is one ONNX call per crop; the decode inside the graph is
  serial, so the thread count buys less there than on detection.
  Detection is the
  exception: on a High setting with six or more cores its runner pool opens four
  models and may use eight threads briefly, because pass-level parallelism
  scales where a single pass's threads stop. Medium and below keep the
  configured count.
- **No gallery spam.** `ProjectRepository` writes `.nomedia` into the public
  root and drops any MediaStore rows already indexed under it; the files stay.
  Exported PNGs are outside that root and still show in the gallery. `.nomedia`
  stops the gallery's MediaStore index, not a file manager's own categorizer:
  the kept `history/s-*.json.gz` steps can still show there as documents, which
  the *Keep undo history* description says (1.365).
- **CSV round trip.** `export/TranslationCsv` owns the format:
  `key,page,index,source,translation`, key = `<pageId>/<layerId>`. Import
  matches by key, then page+index, then a unique source; blank translations
  never overwrite. **Existing translations trigger a mode prompt** (1.475):
  `CsvImportMode.FILL_EMPTY` skips rows whose box already has a non-blank
  translation (or was filled by an earlier row) and counts them as skipped;
  `CsvImportMode.OVERWRITE` replaces them. Both `importProject` (project list)
  and `importUris` (open project) preflight their CSV targets first and ask
  through `CsvImportPromptDialog` / `resolveCsvImportPrompt` only when at least
  one target satisfies `hasAnyTranslation()`; an all-empty project fills
  immediately. Cancelling the prompt leaves no activity entry or write. The
  chosen mode drives `ImportRepository.importCsv`, `affectedTrimIds` and
  `mergeImport`, so overwriting an open project also updates boxes whose live
  translation was non-blank. Write the BOM in `ExportManager`, strip it when parsing.
  The parser is RFC 4180 (quoted commas, doubled quotes, embedded newlines) and
  reads columns by header name, so a chatbot may reorder them. Above the header
  the writer puts quoted `#` rows: a generated one-line prompt naming the
  language pair and asking for `<project> translated.csv` (or `<group> -- <project>
  translated.csv` for a grouped project), then the active
  instructions line by line. The parser finds the header by a whole cell named
  `source`/`translation`, so those rows are skipped; keep that rule when
  changing the format. Those `#` rows are context for the chatbot only: they
  are ignored on import (see above), so an old sheet cannot overwrite a
  profile. **A returned sheet auto-trims only the boxes it fills** (1.431):
  `TranslationCsv.apply` reports the affected page/layer IDs in
  `ApplyResult.affected`; `ImportRepository.importCsv` calls `TextFit.tighten`
  on them with the current font stack and `TextDefaults` before saving, and an
  in-project import trims the live boxes after `mergeImport` fills blank
  translations, so translations typed while the sheet was read keep their
  frame. Blank/skipped rows change nothing.
- **Project archive import.** A ZIP carrying `project.json` becomes a project:
  page order and layers come from the scene file, and only the files it
  references are extracted. An image ZIP/CBZ still imports as pages. Never
  unroll every entry as a page — masks and cleanup would become pages.
  **The writer adds two notes beside the scene** (1.188): the guidance the
  project runs with as `<profile>.txt` (the project's own profile when it has
  one, `project.txt` when it pinned text without a profile, otherwise the active
  profile's name), and `export.txt` naming the project, the languages and where
  the guidance came from. `ExportManager.guidanceOf` resolves all three with
  `guidanceSource`, so a chapter whose profile was deleted writes the fallback
  it now runs with. **The scene also carries the resolved guidance** (1.209):
  `writeProjectArchive` pins `guidanceOf`'s text into `instructions`, marks it
  chosen and clears the profile reference, so a chapter that followed Settings
  or a profile no longer leaves the text behind on import; the notes stay for
  reading. **The importer files the guidance as a profile** (1.189): the scene's
  text becomes `Instructions/<project name>.txt` and `run.instructionsProfile`
  points at it, so the chapter keeps its guidance without touching a profile the
  user already has - that is what an invisible override used to do while the
  sheet still named Settings' profile. Since 1.573 an archive without chosen
  non-blank guidance pins the current Settings active profile once (blank is
  `None`) and clears any stale inline text, instead of following Settings. The two notes themselves are skipped
  (`isSceneFolder` plus the scene's `wanted` list): the scene is what is read, so
  a hand-edited `export.txt` cannot change an import.
  **Only the languages and guidance travel** (1.191, settled in 1.192, 1.210,
  1.212, 1.213, 1.218, 1.221): the scene has no provider or model, the writer
  strips the chapter's stage ticks, scope and ticked pages from `project.json`,
  and the importer drops any it finds, so a zip carries only the pair and the
  guidance. A scene written while models were per project (1.181-1.209) decodes
  with those keys ignored, so an old zip runs through the app's current models;
  its stage ticks, scope and page ticks are local to the file and are dropped on
  import. The pair and the guidance still travel; the zip holds the work, not
  the wiring.
  The project list's **Import** button goes through `vm.importProject`; a
  non-project ZIP or a plain image becomes a new project named after the file,
  and a file nothing can be read from is removed again. The scene is untrusted:
  every `imageFile`/`cleanupFile`/`maskFile` must be a bare name (no `/`, `\`,
  `.` or `..`), entries are written only inside the project folder, and a
  missing page image fails the import instead of becoming a blank page. Entry
  sizes are capped (`MAX_ARCHIVE_ENTRY_BYTES` on disk, `MAX_IMAGE_BYTES` /
  `MAX_ARCHIVE_BYTES` in memory), so a zip bomb or a giant CBZ cannot fill
  storage or the heap. The image ZIP/CBZ path spools entries to cache files and
  decodes one page at a time; do not reintroduce a `List<ByteArray>` of the
  whole chapter. A page's stated `width`/`height` is clamped by
  `SceneFiles.MAX_PAGE_EDGE` (6,000) when a scene is read — the renderer
  allocates a page-sized bitmap, so a hand-edited or hostile scene claiming
  60,000 px would ask for gigabytes before anything was drawn. The koharu reader
  prefers the decoded background's size over an absurd claim and clamps as well.
- **koharu project round trip.** `export/KoharuProjectWriter` writes a `.khr`;
  `data/KoharuImport` reads one, and `ImportRepository.importProject` picks it by
  the `.khr` extension before any ZIP sniffing. The file is koharu's own SQLite
  project: `PRAGMA application_id` must be `KHRU` (`0x4B485255`) or koharu
  refuses it before reading a row, `version` is `1.3.0`, and the page JSON is
  `koharu-scene`'s serde shape, which rejects an unknown field on
  `Page`/`Background`/`Block`/`Text`/`Frame`. A block's `mask` and `cleanup`
  parts carry their kind's fields inline — `mode`/`offset` — and no `kind` key;
  `deny_unknown_fields` would reject one. The export background is the *clean*
  page (source + cleanup, no text) and every text layer becomes a block, so
  koharu shows the translation over cleaned artwork; inpainting is flattened
  rather than re-cut into 64 px tiles, so the parts are written empty. The
  export sheet says so in capitals: `PAGE LAYER AND CLEANUP LAYER WILL BE MERGED
  WHEN EXPORTED AS .KHR, DON'T USE IT AS BACKUP.` Blob keys
  are SHA-256 here and BLAKE3 in koharu, which is harmless: koharu opens a blob
  by the string in the page JSON and never recomputes the hash. On import,
  `SELECT bytes` fails with "Row too big to fit into CursorWindow" for a
  multi-megabyte background, so `blob()` reads `length(bytes)` and then
  `substr` pieces; tile grids honour each part's `offset`; a missing or invalid
  background becomes a white page, an unreadable tile is skipped, and a font
  resolves through `KoharuFonts`. **A font and a size survive the round trip
  (1.84).** `KoharuFonts.toKoharu` maps an old bundled id by hand and an
  `hf:` id to its dataset family from `FontLibrary` (`BadaBoom BB` stays
  `BadaBoom BB`, `CCWildWordsLower` stays the lower family); the import looks
  the family up in the same catalog and returns the nearest face's id, so a
  library face comes back as itself instead of CC Wild Words. The block's
  size is `PageRenderer.fittedFontSize` — the size the app actually draws,
  not the base `Typography.size` (24) — and its frame is
  `PageRenderer.frameFor`, the inscribed balloon frame for a lone dialogue
  layer, not the detected text box. `fit` is `shrink` for auto-fit (the
  written size is already fitted, so it only steps in for koharu's metrics;
  it reads back as auto-fit) and `none` for a fixed layer. Rotation survives
  as a quarter turn only (koharu has no box angle).
  `frame.box.anchor` must be `center` for horizontal text: koharu's anchor says
  where the lines sit along the block axis, and this app centres them in the
  box, so `start` put every line at the top edge of a tall balloon frame.
  Vertical text stacks columns across the box instead, so there the anchor comes
  from this app's horizontal alignment.
- **Image format and quality.** `ExportFormat.IMAGES` and `CBZ` also carry an
  `ExportImageFormat` (PNG, JPEG, WebP) and a quality `MIN_EXPORT_QUALITY`-100
  from the sheet - the floor is **5 %** (1.186), because below that the page is
  mush; `SettingsRepository.exportQuality` clamps what it reads back, so an
  install that saved a lower number gets 5.
  `ExportManager.compressFormat` maps WebP to `WEBP_LOSSY` on API 30+ and to the
  deprecated `WEBP` below it, which still writes real WebP. PNG has no quality -
  `Bitmap.compress` ignores the number - so the sheet shows `lossless` there
  instead of a box that does nothing. The quality reads `< 100% >` - the unit
  lives inside the field - with a **5-point step** either side (1.182, tidied
  into this shape in 1.183), beside a narrower format dropdown; typing a value
  still commits on done, so a number the steps skip is reachable. The steppers
  clear focus first, so a step starts from the number the field was holding
  rather than from a draft its next commit would put back. File names
  take the format's extension, so
  a chapter can be JPEG without renaming anything. The sheet reopens on the last
  export (`export_format`, `export_image_format`, `export_quality` in
  `SettingsRepository`, written by `LemonViewModel.export`), so a chapter of
  JPEGs does not start at PNG again.
- **Exports live in the app's own tree.** Every format writes under
  `ProjectRepository.storageRoot()/Exports/<ExportFormat.folder>/`, which makes
  the address the same for every project: images get a folder per project
  (`Exports/Images/<project>/001_01.png`), and the single-file formats are
  `<project>.<ext>` in their own folder (`Comic Archive`, `Koharu desktop`,
  `Lemon MTL project`, `OCR texts`). A project in a group adds the group's
  folder between the format and the project (`Exports/Images/<group>/<project>/`,
  `Exports/OCR texts/<group>/<group> -- <project>.csv`), whether it was ticked
  directly or through its group (1.507); `exportFolderPath` is the one rule and
  the duplicate-name guard is per destination folder. A folder chosen in the
  sheet receives the same shape — `treeFolder()` walks and creates that path
  inside the tree — so there is one rule, not two. The writes are plain files through
  `storageRoot()`: `Lemon MTL/` with all-files access, the private stand-in
  without it, which is where the project list already looks. Nothing goes
  through MediaStore: `Lemon MTL/` is not a media directory, and its `.nomedia`
  hides the images from the gallery on purpose. `ExportLocation.label(uri,
  format)` builds the card's text and `describe()` the banner's, both pure and
  unit-tested. A single-file export is written to `<name>.part` and moved into
  place with `AtomicFiles.moveIntoPlace`, so a failed archive leaves no
  truncated file under the real name; a missing page fails the project archive
  instead of being skipped and reporting success.
  **The file's modified date is part of the export.** The swap gives the target
  the temp's timestamps and `setLastModified(now)` stamps it anyway, so a cached
  listing is the only thing that can show an old date; every export also writes
  one log line — `export: <name>, <bytes> bytes, mtime <ms>` — so the truth is in
  `logs/` even when a file manager disagrees.
  **A chosen SAF folder overwrites its document in place.** `createFile` cannot
  take a used name (it appends `" (1)"`), and deleting first left a window with
  no file; `writeTreeDocument` opens the existing document with mode `"wt"`
  instead, so the name is stable, the provider sees a write (and updates its
  modified time), and no duplicate appears. A provider that ignores `"wt"` is
  the one case that can still mix an old tail with a shorter new file.
- **Export names are the page's order, or its order and its name.**
  `export/ExportNaming.kt` builds an image's name: `001_<page name>.<ext>`, or
  `001.<ext>` when Settings → Pipeline → *Remove original name*
  (`remove_original_name`) is on. The index is the page's place in the export,
  so a selection renumbers from 1, and the same name is used for an Images
  export and for the entry inside a Comic archive. *Page number digits*
  (`export_name_digits`, 0–4, default 3) pads the number in both naming modes;
  at 0 there is no number and the file is named after the page, which is also
  why *Remove original name* is dimmed at 0 — the page name is the only name
  left. A repeated page name gets `_2`, `_3` … from `uniqueExportName`, so an
  export cannot overwrite one page with another or put a duplicate entry in a
  ZIP. The name is cleaned of the characters Windows and Android refuse, and a
  blank one becomes `page`.
- **The Comic archive can be a ZIP.** Settings → Pipeline → *Export archive as
  ZIP* (`export_archive_as_zip`, off by default) writes `<project>.zip` instead
  of `<project>.cbz`; the bytes are the same archive and only the name and MIME
  differ. Both export sheets rename the option *Comic archive (ZIP)* and
  rewrite its description through `ExportFormat.title/description`, so the
  list says what the file will be.
- **One operation at a time.** `runWith` refuses while the open project already
  has a run or an export is active, or an import is writing; `export` and
  `exportProjects` refuse while a run, page job, import or **another export** is
  active, because two exports write the same `<name>.part` and the later finish
  silently replaces the earlier one; `removeRegion`/`inpaintPage` refuse
  while either is. A run is a
  *session* (`RunSession` in the view model), not a single `runJob`: one session
  runs and any number may stay paused. Starting or resuming takes `runGate` and
  pauses the session that is running, so only one calls into the shared
  `Pipeline` at a time; a paused session waits at the pipeline's `onPausePoint`
  (the top of every stage of every page, the translation request included),
  never inside a
  native inference. `closeProject()` stops the page job and the export but
  leaves sessions alone: leaving a project keeps its run, and opening another
  project does too. Starting or resuming a run marks the one that was running
  `autoPaused`, and finishing it resumes that session automatically (a queue).
  **A pause ends the queue** (1.271): a session the user paused is never adopted
  into it - marking it `autoPaused` made it start again on its own when the run
  that interrupted it ended - and pressing Pause clears the flag on every other
  session, so a run waiting behind a paused one stays paused with its Resume
  button. `stopRun`/`stop` are per session; `shutdown` cancels the jobs but leaves the
  log, so closing the app is a pause. **Stop asks first**: the bar and the strip
  call `requestStop`/`requestStopOpenRun`; a read-only banner for a same-session
  running project (`ReadOnlySource.RUNNING`) calls `requestStopOpenRun`, while
  the detached-run banner and the project list's card for that run call
  `requestStopBackgroundRun` (prompt id `STOP_PROMPT_BACKGROUND`, which
  `confirmStop` routes to `stopBackgroundRun`, and whose dialog drops the
  *pause it instead* sentence since a detached run offers no Pause), which set
  `UiState.stopPrompt`; `LemonApp` shows the dialog and `confirmStop` calls
  `stopRun`. Pause never
  asks. A page job, an export and the model download stop at once — none has a
  place to lose — and an import or a font download carries `stoppable = false`,
  so its row shows no Stop rather than one that does nothing.
  **A stop cuts what it can.** `LayoutDetector.detect` takes `isCancelled`: it
  skips the passes that have not begun and throws `CancellationException`
  before the merge, so a stopped detection never commits its partial boxes; OCR
  and inpainting do not *start* after a stop (`Pipeline.run` checks per stage).
  The pass already inside a TFLite call finishes — a native call cannot be cut.
  **A pause pressed while queued is kept**: `startWhenFree` leaves
  `session.paused` set, and `execute` calls `pausePoint` before the service and
  the model download, so nothing runs until Resume.
  **Page jobs check the whole app.** `removeRegion`/`inpaintPage` use
  `pipelineBusy()` — any session executing, in any project, not only the open
  one — because two projects share one `Pipeline`. `runProjects` also refuses
  while an export is active.
- **A run visits its plan's pages.** `execute` filters a plan's project pages by
  `plan.pageIds` as well as the finished keys. Without the first filter a
  Current-page run worked through the whole project while the strip's total
  counted only the plan: the bar hit 100 % on the first page and sat there while
  pages outside the plan were processed, which read as a finished run whose
  strip never went away. `done` counts finished pages of the plan for the same
  reason.
- **Run log and indicators.** `data/RunLog.kt` writes `Lemon MTL/runs.json`
  (plans, stages, the `project/page/STAGE` keys already finished) on start and
  after every page, so a process killed mid-run leaves a record. `restoreRuns()`
  at launch turns it into a paused session: the project row reads Paused and
  Resume replays the unfinished pages (the in-flight page is redone); when only
  translation is left, it replays only the pages whose translation is still
  missing, because one answer belongs to one page. The log is removed when a
  run finishes, when its Stop is pressed, or when a failed run is stopped; a
  failure otherwise stays as a paused session so its saved pages do not cost a
  second round. *Close Lemon MTL* and an OS kill leave it in place; a swipe
  from Recents now keeps the run executing instead (see *Background
  processing*), and only its process death brings the log back. A restored run gets
  a Paused row in the strip too, and `resumeRun` reuses that row instead of
  adding a second one. **A resumed row must not be removed by the old failure
  timer.** `finishActivity` schedules a 6 s removal; `resumeRun` calls
  `reviveActivity`, which cancels that timer and resets a FAILED entry (progress,
  detail, start time) while a paused entry keeps its progress. The delayed
  removal also only drops DONE/FAILED/STOPPED entries, so a line revived to
  RUNNING/QUEUED is safe even if the timer already fired. `UiState.runIndicators`
  feeds the row suffix and `runStatus` the
  wide run bar; a text box-scope run is short and not logged.
- **Selected text box scope.** `Scope.SELECTED_TEXT` runs the selected stages on
  the layers ticked in Properties, not on the page: `vm.runWith` passes
  `textIds` to `Pipeline.run`, which blanks and re-reads only those layers,
  inpaints only their boxes (composited onto the existing overlay) and
  translates only them. Detection is dropped from the run and its row is
  disabled, because the box already exists. Masking stays: it re-masks those
  boxes inside the page mask, and the fill then reads that mask instead of the
  ink. This replaced the old per-layer
  "Redo translate" button; a free-text box the user placed can be OCR'd,
  filled and translated the same way. Keep detection out of this path.
  **The layer menu's Process is this scope in one tap** (1.354): it runs masking,
  inpainting, OCR and translation on every selected box (the held box alone when
  it was not selected before the press, 1.405) without touching the run
  settings - `runWith` is handed the scope and ids, so the scope pill and the
  selection stay as they were (1.356) - and a box the detector missed can be
  mended without opening the sheet.
- **Two exits, no warnings.** *Close project* (drawer, left icon, or the system
  back button/gesture) runs `vm.closeProject()` straight away: it saves, stops
  the page job and the export, and returns to the list. It does **not** cancel a
  run — leaving a project keeps it going, and there is nothing to warn about.
  *Close Lemon MTL* still asks, then runs
  `vm.shutdown`: cancel the jobs, save synchronously, `finishAffinity()` +
  `Process.killProcess`. The `Close Lemon MTL?` dialog's confirmation action is
  red (`colors.destructive`) with `Cancel` on the right (1.421). Closing the app is a **pause**, not a stop: the run log
  stays, so the next launch lists the project as Paused and Resume continues
  from the first unfinished page. Only the explicit Stop buttons take a run out
  of the log. **Back is the last resort, not the first** (1.177): a press on the
  system back button or gesture unwinds what is open, one step per press, and
  `ui/LemonApp.kt` closes the project only when nothing is left. The opened
  text editor (`finishEdit`), the layer menu, the sheets and the drawer each
  consume it through their own `BackHandler`; `EditorScreen` adds the chain for
  the states that used to fall straight through - the cleanup opacity row, a
  non-Select tool (`vm.setTool(Tool.SELECT)`), then the text selection
  (`vm.clearSelection`, which crops the box it leaves like any deselect). Page
  ticks are deliberately left alone: closing the drawer leaves them ticked, and
  the next press leaves the project. Do not let a new transient state close the
  project on its first press: add it to that chain.
- **Close Lemon MTL is pinned.** The button is a footer outside the scrolling
  column in `StartScreen`, with `navigationBarsPadding()`, so a long project
  list never scrolls the way out below the navigation bar. The scroll viewport
  is inset by the footer's measured height (`onSizeChanged`), not a constant,
  because the footer carries the project list's **process panel**: the viewport
  and the drag-select surface end at the footer's top edge, so edge auto-scroll
  happens in the visible list rather than behind the footer card (1.418).
  the activity rows, then a divider, then *Close Lemon MTL* as a band along the
  card's bottom edge (1.258; the heading went in 1.259, and the row is 26 dp
  here against 30 dp on the canvas strip since 1.261, with the progress rule
  drawn inside that height). **A row with a detail line is taller** (1.272):
  7 dp above and below and 4 dp between the lines, so a result and its reason
  no longer read as one cramped block; a one-line row keeps 26/30 dp. The panel
  and the button share one card - panel
  fill, hairline border and 16 dp corners, like the project card - so there is
  no gap above the button and no strip below it. The button itself is the old
  34 dp pill inside the card, filled with `colors.muted` - `#F4F4F4` in light,
  `#171717` in dark - with the label in `foreground` (1.262, reshaped in 1.263).
  The panel grows upward from the fixed button, shows about three rows (a row is
  a line, or a line plus its detail line) and scrolls past that, so a run
  starting never pushes the project rows down and *Close Lemon MTL* never moves.
  The canvas keeps its overlay strip.
  **Run ETA and finished time** (1.435): `ProcessingPanel` draws a thin `RunProgressHeader` above its scrollable entries, only on the project list. `ActivityEntry` carries `activeMs`, `activeSince` and `finishedAt`; active running time accumulates only while RUNNING (paused/queued time is excluded), and `finishActivity` stores that active time in `durationMs`. The header shows `ETA: ...` from `estimateRemainingMs(activeElapsed, progress)` while a job is RUNNING, PAUSED or QUEUED with progress above 1 % (1.536; the elapsed time is frozen while paused, and only a RUNNING entry ticks the clock), omits zero units (`formatDuration`), and hides when there is no meaningful estimate; after a run ends it shows `Finished in ...` while the terminal row is still visible (6 s), with short durations clamped to at least 1 second (1.539).
  **Notification actions** (1.435): `ProcessingService` exposes Pause/Resume/Stop actions through `ProcessingControls`, a process-wide handler the view model registers when it owns the work (and leaves registered for a detached run). A view model opened only to watch a detached run registers when that run finishes (`BackgroundRuns.workFinished` watcher) or before it starts work of its own, so a later run's notification actions reach the current owner rather than a stale old view model. Pause/Resume call `pauseRun`/`resumeRun`; Stop cancels the active run, export or model download. `ProcessingService.update` changes only title/text/progress; `ACTION_SET_PAUSED` changes the action button state. Runs start the service with `pausable = true`; update downloads pass `stoppable = false` so their notification has no Stop.
  **Run timing summary** (1.435, one title since 1.436, bottom of About since 1.437): `RunTiming` accumulates stage wall times and page counts in `Pipeline.run` (detector and bubble split separately inside `detect`), `session.textBoxCounts` maps each planned project/page to its final text-box count from the returned project (overwritten across resumes, so no double counting), and `recordRunSummary` saves a `RunSummary` via `SettingsRepository.addRunSummary` (last 20) when a non-paused run finishes. `Settings → About` renders one card titled `Run timing summary` at the bottom of the tab, with a `Clear` button that asks for confirmation before calling `vm.clearRunSummaries` (1.477), removing the `run_summaries` preference and emptying state; collapsible `run <time>` rows show `Finished in ...`, project names, text box count and the six stage lines.
  **Model storage summary** (1.435): `ModelLibrary.downloadedBytes()` sums the catalogue's present files (deduplicated by file name); `Settings → Pipeline` shows `Total downloaded model: ...` below the download buttons and recomposes on `ModelLibrary.revision`.
- **Renaming from the list renames the folder.** *Rename* in the project row's
  three-dot menu opens a name dialog whose field is focused when the dialog
  appears (a
  `FocusRequester`), so the keyboard is ready; `vm.renameProject(id, name)` reads
  the project by id,
  saves the new name and lets `ProjectRepository.save()` move the folder (a
  project's folder *is* its name, deduped with " (2)" on a clash), then
  refreshes the list. It must not need the project open - the list is where a
  mis-named import gets fixed. **Every rename dialog opens with the whole name
  selected** (1.431): project, page, instruction profile and custom endpoint
  use `LemonTextField(selectAll = true)`, so one Backspace clears the name; the
  endpoint rename also requests focus with the same 150 ms wait as the others.
- **Running is per stage.** `vm.run()` runs the selected stages; `vm.runStage()`
  runs one. The selected set may be empty: the Run controls then dim and
  `runWith`/`validatedStages` refuse with "Select at least one stage first." Do not
  keep one stage always ticked — the user asked to be able to clear them all.
  The sheet's primary reads *Run selected stages* (*… on ticked projects* from
  the list); the wide bar reads *Run*, then *Stop | Pause*, and *Stop | Resume*
  when paused — label an action, not a state.
  Either way a stage *replaces* its data: detection clears regions,
  text, the mask and the cleanup overlay; OCR clears the targeted boxes'
  source and translation; inpainting writes a brand-new overlay
  (it must not composite onto the old one, or a re-run fixes nothing);
  translation overwrites. The one exception is a text box-scope run, which
  touches only its layers and composites its inpaint. **A partial OCR pass keeps
  the failed boxes** (1.560): when some crops succeed and others fail,
  `recognize` leaves a failed box's previous `source`, `translation` and wrap
  untouched and adds `Page.OCR_PARTIAL` to `Page.failedStages`; the pages drawer
  renders it as `OCR stage partially failed` (`failedStageLabel`). A complete
  OCR clears the marker, Detection clears all failures, `Dismiss error` clears
  it, and a later total OCR failure replaces it with `OCR stage failed`. Only
  when every crop fails does the stage throw and leave the page's previous text
  untouched. A missing key does not
  block the run - the translation stage is dropped, the rest runs, and the
  banner reads "No usable <provider> API key; translation is skipped." It used
  to name Gemini whatever provider was chosen. **A missing model skips it the
  same way** (1.193): a preset falls back to its own default, so a blank model is
  a custom or local endpoint with none chosen, and every page would be refused -
  the banner reads "No translator model is selected for <provider>; translation
  is skipped." When translation was the only stage, either one is an error that
  names the fix (`Settings → Provider`) instead of a run that does nothing.
  **The scope rule lives in one place.** `domain/RunScope` answers what a scope
  covers and which stages apply; the corner Run, the sheet and `runWith` all use
  it, so a text box scope with nothing selected dims both buttons.
  **A page is written on its own, and a stage writes only its own fields.**
  `onPageUpdated(page, stage, previous)` hands `ProjectRepository.savePage` the
  page the stage produced and the page the run saw before it. The repository
  merges into the page as it is on disk: detection replaces the page's analysis,
  OCR owns `source` and a translation it blanked, translation owns `translation`,
  inpainting owns the overlay and, when nothing in the layout changed underneath
  it, the frame the translation cut after the fill. A field the user changed in
  the meantime is kept
  (`domain/StageMerge.kt`, JVM-tested), so a translation typed while the provider
  was thinking survives the answer. **OCR and translation also save the run's
  layout when the user did not touch it:** if the current box, `autoFrame` and
  typography still equal the stage's `previous`, `StageMerge` takes the incoming
  layout too. That is how `TextFit.applyMinimumOnce` and `ensureExactBoxes`
  reach the saved page; a box the user moved, resized or restyled during the
  stage stays theirs. The page counts finished for that stage only
  when it was actually written; a failed save is logged, adds the page to
  `session.failedPages`, and tries to write the stage's `failedStages` mark so
  the drawer names it; the run ends Paused so Resume retries it (1.561/1.562).
  An import is refused while a run, page job or export is active.
  **Resume is per stage, and per page.** `RunSession.finished` holds
  `project/page/STAGE`, so a run killed after detection lists the project as
  Paused and redoes OCR, translation and inpainting; the old one-key-per-page log
  marked a page done after its first stage and dropped the rest. A log written
  before 1.60 has one-slash keys and is read as "all stages of that run done",
  which is what the old build believed. `Pipeline.run` takes
  `stagesForPage: (Page) -> Set<Stage>`; `LemonViewModel.execute` builds it from
  `session.finished`, so a resumed page runs only what is missing there. Do not
  pass the session's whole stage set again: detection would replace the saved
  boxes and OCR would clear the translations it just read. **A session keeps
  the stages it started with:** changing a chapter's ticks while its run is
  paused changes the sheet and the next Run, not that paused session; Resume
  uses the logged set.
  **State from the pipeline is atomic.** Progress callbacks run off the main
  thread, so activity updates go through `_state.update` (a CAS), never a
  read-copy-write that could drop a page edit made at the same moment.
  **A stage commits only what it produced.** `detect()` and `recognize()`
  build the new page and `Pipeline.run` saves it afterwards, so a detector or
  OCR failure leaves the previous boxes, text, overlay and mask on disk. Do not
  clear a page and then call the stage: a transient failure looked like lost
  work. `recognize()` blanks a targeted box's translation only once it has the
  new source, and an exception propagates to fail the run instead of yielding a
  blank page. A successful detection still drops the old `cleanupFile`, because
  the new analysis no longer matches it.
  **Detection and OCR report real progress.** `LayoutDetector.detect` has two
  phases: `LOADING` while the interpreter pool is opened (once per process, one
  callback per runner) and `PASSES` after each pass (nine on a tiled page: seven tiles plus the two turned passes).
  Passes run on a thread pool, so the callback is serialised with a lock before
  it reaches the view model. `Pipeline.detect` maps `LOADING` onto the first
  tenth of the stage and the passes onto the rest, so the bar never resets and
  never sits still while a model opens.
  `CharSpotOcr.recognizePage` reports the share of crops done, so the bar keeps
  moving on a page of many boxes. `Pipeline.inpaintPage` gets the engine's own
  fractions: 5 % for
  the mask, then one equal share per tile. `Pipeline.run` gives each selected
  stage a fixed share of its page's slice - the weights listed below, not an
  equal split - and reserves no part of it for the translation request, so
  `Progress.fraction` is already the run's overall share and the view model uses
  it directly. Keep every callback monotonic or the bar jumps backwards;
  `recognizePage` guards its own shares because a failed batch restarts the
  chunk one crop at a time.
  **Progress names a page, not a file** (1.223). `Pipeline.run`'s local
  `pageName` is the one rule: a run that covers one page names its place in the
  project (`Detecting page 4`), and a run that covers more names its place in
  the run and how many pages it will process (`Detecting page 1 of 3`). It feeds
  every per-page message - Detecting, Masking, Inpainting, Reading, Translating -
  through the `name` argument of `detect`/`mask`/`recognize` and its own
  computation in `translatePages`; `PipelineLog` keeps the file name, because a
  log is read to find a file. Do not reintroduce `${page.label}` in a progress
  message: `00142` tells someone watching the notification nothing.
  **The strip smooths between updates.** `displayedProgress` in
  `ui/editor/ActivityCenter.kt` creeps ahead of the last real value by a random
  0.15-0.5 % every 110-260 ms, capped 8 points ahead and at 97 %, and catches up
  in a frame when a real value arrives. It is display-only: the model's value
  still drives the notification, and a stage change snaps the strip down. Do not
  move the smoothing into the view model or the run will report fake progress to
  everything else.
- **Translation is one page per request.** Each page is translated in its own
  turn of the run (1.224): `translatePages` sends that page's segments as one
  request and writes
  the answers back by page and layer. Nothing larger is allowed: a whole project
  in one request (342 segments from 38 pages, measured) ran past the read
  timeout without an answer, and a single completion that long also risks the
  provider's output ceiling - two full-project runs failed that way. A page's
  own segments were measured at 11 in 6 s and 25 in 33 s on OpenCode Go, 30 in
  62 s with the app's prompt, so each request sits inside the 180 s read
  timeout (`ChatTranslator`). **Handing a whole project over in one go is the
  .csv export's job** (`export/TranslationCsv`), not the pipeline's; do not
  reintroduce a cross-page batch here. Each request reports **Sending to
  <provider>**, **Translating page 4** and **Applied x/y**, so the
  strip moves while the provider works.
  **One order, everywhere, one page at a time** (1.169; page-major since
  1.224): detection → masking → inpainting → OCR → translation. `Stage` is
  declared in that order, so the run sheet's numbers, the run bar's dots,
  Settings → Pipeline's model rows and the work itself all agree.
  `Pipeline.run` runs a page's stages before it moves to the next page, so a
  chapter finishes page by page: a stop leaves the pages before it complete,
  translation included, instead of every page half-done. Inpainting before OCR
  is safe because OCR reads the page's own artwork
  (`ProjectRepository.pageBitmap`), not the composite with the cleanup overlay
  the fill writes. **The bar is weighted per page**: each stage owns a share of
  its page's slice sized by how long it usually takes (detect 22, mask 8,
  fill 50, read 10, translate 10 from 100), the pages' slices are laid end to
  end, and a resumed page carries only the stages it still runs, so a
  single-stage run owns the whole bar and the percentage never goes backwards.
  Until 1.168 translation ran before the fill (the words
  were saved before the slow half) and OCR came before inpainting; do not
  reintroduce that special case, the order above is what the app shows the user.
  A run stopped mid-way keeps whatever stages already finished - the per-stage
  resume keys make that safe - and because the order is page-major, the pages
  before the one it stopped on are whole, translation included.
  **A page that dies costs that page, not the chapter.** A failed request is
  retried twice (2 s then 4 s) when it looks like the network - an I/O failure
  such as `Software caused connection abort`, a 408, a 429 or a 5xx; a 400 or a
  401 goes straight to the report (`ai/TransientFailures.kt`). Each page's
  answer is applied as it arrives, and the caller commits **only the pages
  whose translation really arrived** (`TranslationResult.translated`). With
  skipping off a batch that stops at page 7 of 12 leaves the first six on disk
  and the run fails with *"Translation stopped at <page> (…). The N page(s)
  translated so far are saved; resume from the run bar to finish the rest."*;
  with skipping on a non-fatal page failure skips that page and a provider-wide
  failure gives translation up for the rest of the run (1.566). Either way the
  run waits as a paused session, and Resume sends only the pages whose
  translation is still missing. Before 1.73 the whole batch
  was returned in one piece, so one dropped connection threw away ten minutes of
  paid requests (the 1.72 log: 38 pages, 12 requests, seven minutes in,
  `Software caused connection abort`).
  **A short answer is an error.** When the provider returns a number of strings
  different from the segments sent, that page fails with both counts; it used
  to put the source text into the translation, which looked translated and was
  not. A failed run logs `run failed: …` through `PipelineLog` before the
  banner, so the reason survives in logcat after the banner fades.
  **A failed page is skipped by default.** `settings.skipFailedPages`
  (`skip_failed_pages`, Settings → Pipeline, on) makes `Pipeline.run` catch a
  stage's exception per page, call `onPageFailed`, and continue with the next
  page. The page is not fed to the later stages: a failed detection is not
  masked or filled, and a failed OCR is not translated. `Page.failedStages`
  stores the stage names; `ProjectRepository.markStageFailed` writes them and
  `mergeStage` clears a stage on its next success (detection clears all).
  `ui/editor/PageRail` prints them in red under the two summary lines as
  `<stages> stage failed`, and the page menu's **Dismiss error** clears them on
  the row's page or on the ticks, one `mutateProject` per call so Undo brings
  the line back; it is dimmed when there is nothing to clear (1.255). Dismissing
  costs the record only: no page data is touched, and a resumed run still
  retries the stages that never finished. Translation failures use the same
  path: a network
  error, a 400, or a short answer skips that page, while a provider-wide
  401/403/404 with the switch off stops the run. When the pass ends with any
  failed page, `finishSession` keeps the session and shows *Paused* instead of
  *Done*; Resume clears `RunSession.failedPages` and retries only the
  unfinished stages. With the switch off, the first failure stops the run as
  before. **Enough failures give a stage up instead of stopping the run**
  (1.566): `RunSession.stageFailures` (`domain/StageFailureTracker`, JVM-tested
  in `StageFailureTrackerTest`) counts consecutive failed pages per stage and
  a successful page resets that stage's count; at
  `StageFailureTracker.DEFAULT_LIMIT` (3) the stage is given up for the run.
  `RunSession.failedPages` counts every page that did not finish - an actual
  stage failure, a failed save, or a page stopped at a given-up stage - even
  when writing its red mark fails (1.568).
  `Pipeline.run` stops each remaining page at a skipped stage - calling
  `onPageSkipped(page, stage)` so that page gets the red `<stage> stage failed`
  mark too (1.567) and is counted as failed (1.568) - then skipping it and
  every later stage while earlier stages
  still run - and calls `onStageSkipped` once. With the switch on, the page
  loop catches `RunStopped` from a provider-wide translation failure and gives
  translation up immediately after the fallback chain instead of stopping the
  run. `finishSession` treats given-up stages as unfinished: the run ends
  `Paused` with a note naming the skipped stage(s), and Resume resets the
  tracker and retries only missing stages. With the switch off a provider-wide
  failure still stops the run.
  **The pause banner's second line is the reason** (1.249): `onPageFailed`
  keeps the pipeline's `<stage> failed on <page>: <reason>` message on
  `RunSession.failureNote` (the first one), `finishSession` appends it under
  the count, and `LemonApp` draws a banner's first line as the message and
  the rest smaller - so a 503 or a 404 is named instead of only "1 page
  failed". A run that fails outright already carries the exception text.
  **An echoed segment number is stripped.** The prompt numbers its segments
  (`0: …`), and some models - the Hunyuan-MT finetunes such as Hy-MT2 among
  them - answer with the number still in the string (`"5: Everyone was
  worried."`). `parseTranslations` and the Gemini reader pass every value
  through `cleanTranslation` (`ai/Translation.kt`), which takes
  `^\d{1,3}\s*[:：]` and the following space, but only when the colon is not
  followed by a digit, so a time or a score (`5:30`, `2:1`) is untouched. Do
  not loosen that guard, and do not strip four digits: `2024: …` is a year.
- **Defaults seed, never override.** `Typography.withDefaults` is applied in
  `Pipeline.detect` and `vm.addTextLayer`; `PageRenderer` always uses the
  layer's own colour and border. Do not re-add a render-time override: the
  Properties sheet must stay authoritative.
- **The canvas draws the translation only, unless asked otherwise.** `TextLayer.text`
  is `translation`; an untranslated layer is blank on the page. Settings →
  Translation → *Show source if translation is empty* (`show_source_if_empty`,
  off by default) makes `PageRenderer.displayText` draw the layer's `source`
  instead, on the canvas and in an export; `TextDefaults.showSourceIfEmpty`
  carries the flag. The stored translation stays empty, and `tightFrame` crops
  by the translation only: cropping to the source would pin the box to the
  source's size before the translation arrives. The layer list may fall back to
  the source as a label.
- **Live strokes.** `interaction.strokeBoxes` is drawn in the canvas while the
  finger is down: the brush paints its colour, the eraser clips the source
  artwork back in, and the remove brush paints a translucent red highlighter so
  the area about to be inpainted is visible. Only the release writes the overlay
  (`StrokePainter`) or starts the inpaint, so an in-progress stroke costs no IO.
  Keep the preview shapes identical to `StrokePainter`'s round rects.
  **Every move adds a dab.** The old rule waited for a third of the brush
  radius, so a short drag painted nothing until the finger had gone far enough;
  the only check left skips a point that repeats the last centre exactly.
  The live stroke is the brush colour and nothing else: a contrasting
  under-stroke was tried for light brushes and removed at the user's request,
  because its hairline read as an outline around the trail. A white brush on
  white paper is therefore invisible until the release writes it.
- **Viewport rule.** `CanvasViewport.constrain()` centres the page when it is
  smaller than the view; when it is larger, the page may be dragged until an
  edge reaches the middle of the view (offset range `[half - size, half]`), not
  merely until it reaches the viewport border. Every pan/zoom goes through it;
  do not set `offset` directly. `snapshot()` / `restore()` bracket the inline
  text editor. `focusOn(rect)` centres a box at **a third** of the view in both
  axes (the smaller fit wins), leaving a third on each side of the tighter axis,
  zooming in or out as the box needs, and there is no 250 % ceiling: a tiny box
  is shown at a third of the canvas, bounded only by the viewport's own 8x
  limit. It used to be half, which left only a quarter either side (1.313).
  **One viewport per project, fitted per page.** `EditorScreen` keeps it with
  `remember(state.project?.id)`, not per page. Every page switch fits the new
  page to the screen: `Canvas` remembers `lastFittedPage`, and a page of a
  different size must not inherit the old zoom. The first fit is immediate;
  later ones wait 350 ms so the inline editor's keyboard or the go-to dialog has
  settled before measuring. A height change alone (a sheet, the keyboard) does
  not re-fit. *Go to page* still sets `fitRequested`, so choosing the page
  already on screen fits it too. **Lock zoom across pages** (1.435; listed in `Settings → About` → `Gestures` since 1.436): holding the zoom percentage button for 400 ms toggles `CanvasViewport.lockAcrossPages`; the ring fills during the hold, the percentage turns primary while locked, and a page switch then applies the previous page's `relativeToFit()` ratio with `applyRelativeZoom` instead of a fresh 100 % fit. A tap still fits the page; *Go to page* still forces a fit. The lock is per-project viewport state, not a preference, and `TextSizeBar` shares the same `ZoomControl` and viewport.
- **Tap selects the drawn text.** The canvas asks `host.textAt` before
  `Selection.hitTest`: `hitText` tests the finger against the line/column
  rectangles in `CanvasComposite.textHits`, which `PageRenderer.draw` records
  from the same layout it just painted. This is what stops a large overlapping
  frame (a balloon-derived `autoFrame`) from stealing a tap from the words
  beside it; a box with blank text, or a tap on blank space inside one, falls
  back to the frame test. `hitRects` and `drawLayout` must share one set of
  alignment helpers (`horizontalX`, `verticalStartX`, `firstBaseline`) — a
  mismatch selects something that is not under the finger. The rects live in
  the layout frame's space; `hitText` maps the tap back with `-angle`, and a
  further `-90°` for `rotatedLatin`. `TEXT_HIT_SLOP_DP` is deliberately smaller
  than the frame slop. The selection chrome uses `Frames.resolve` (the box or
  balloon) - an experiment that hugged the text was tried and reverted at the
  user's request, so do not re-add a hug frame.
- **Double tap.** A tap selects **on release**, not on the press, so a tap that
  pairs into a double tap never leaves a box selected. A second tap on the same
  box within 320 ms edits **only if that box was already selected before the
  first tap** (`lastTapWasSelected`); otherwise it zooms around the finger, and
  the first tap's selection is put back with `onRestoreSelection` (not
  `onSelectMany`): a zoom is not an edit, so restoring the selection must not
  record an undo step or crop the box the first tap selected. The Text tool is
  the one exception - it has no zoom-on-double-tap, so there any box edits on
  the second tap (1.185).
  So the edit gesture is: tap to select, then double tap. The second tap often
  begins on a resize/rotate grip (a small box's centre is inside a handle's
  touch radius), so a release that travelled under `TAP_SLOP_DP` counts as a tap
  in `Mode.DRAG`, `Mode.RESIZE` and `Mode.ROTATE` alike - do not move that logic
  back inside the DRAG branch or small boxes stop opening. The comparison is
  `SystemClock.uptimeMillis()` on the host fields `lastTapAt` / `lastTapLayer`.
  A drag selects its box when it becomes real (3 px), and a long press selects
  when it fires; an empty tap deselects on release, while a pan leaves the
  selection alone.
- **Marquee selection.** In `Select`, dragging on empty canvas when the page is fitted to the screen or smaller (`CanvasViewport.isFittedOrSmaller`) starts a marquee immediately; a zoomed-in page keeps its one-finger pan. A second finger cancels the preview and switches to pinch-to-zoom, and the marquee releases through `Selection.marqueeSelection`, which adds only the visible boxes whose resolved frame intersects the area and never removes boxes already selected. The preview is `interaction.marquee`, drawn inside the canvas clip. A press without a drag keeps the empty-canvas tap/double-tap behaviour.
- **A box moves only after it is selected.** A press over an *unselected* box
  starts a pan, not a move, so panning across lettering no longer drags the box
  by accident; the release, if it did not travel, still selects the box. Press
  it again once selected to drag it. Select and Text alike go through
  `Mode.DRAG`, which keeps `hitWasSelected` for exactly this rule in both the
  move loop and the release.
  **The selected box is on top for a press.** Drawn text still wins (the ink
  under the finger is unambiguous), but when it is not on text the selected
  frame is tried first (`Selection.hitTest(prefer = single)`), so an unselected
  frame stacked above it cannot block the drag.
- **The edited box can be adjusted while its editor is open.** The gesture host
  carries `editingId`, not a boolean. A canvas press that lands on the edited
  box keeps the card open and runs its gesture: drag to move, a corner grip to
  resize, the rotate grip to turn, a tap to reselect. The long-press menu is
  available again while an inline editor is open, but its hold is **500 ms**
  then (1.428; disabled in 1.410 and 1.417), so typing, tapping or a quick
  hold does not raise it by accident; a full 500 ms hold opens the menu on the
  edited box or another box, and the release after it does not hand the editor
  over. Outside editing the 200 ms hold is unchanged. A tap on
  **another box** hands the editor over to it in one tap: `onHandOffEdit` commits the draft and clears the card without
  restoring the view, the release selects the new box and calls `onEditText`,
  and the original viewport snapshot survives so leaving the second editor still
  returns to where the user was. A press anywhere else — empty canvas, a brush
  stroke — commits and closes without being interpreted, since it was aimed at
  the zoomed-in view. Done and Back commit too. A second tap on the edited box
  must not re-open (and re-snapshot) its editor: `CanvasGestures` checks
  `host.editingId` before calling `onEditText`.
- **A committed action happens on release.** Buttons, rows, swatches, dropdowns
  and checkboxes use Compose `clickable`, which fires on release; the canvas
  commits selection, text creation, strokes, resize and rotate on release. A
  slider keeps a local draft and writes the setting in
  `onValueChangeFinished` (`ThresholdRow`) — not while the finger is down. The
  exception is the cleanup and mask opacity boxes (1.171, 1.347), which write
  as the drag moves: a transparency control that only took effect after the
  release was the complaint it replaced. The
  colour picker's square and hue bar only edit the dialog's draft during a drag;
  `Apply` commits. Do not bind an action to `awaitFirstDown`; long-press stays
  reserved for the layer menu, where the hold *is* the gesture.
- **An inline editor may overflow the viewport** (1.576). `CanvasViewport.focusOn`
  sets a free-focus range (including the focus target) until `restore`, so a
  box at a page edge or a page smaller than the view centres consistently
  instead of being snapped back by `constrain`; `fit`, `applyRelativeZoom` and
  `restore` clear it.
- **Selection is undoable and visible.** `History` holds
  `EditSnapshot(project, selected)`; `selectText`, `clearSelection` and
  `toggleAllTextSelection` record the previous pair before changing, so tapping
  the canvas to deselect is one undo away. The selected box gets a translucent
  primary wash inside its chrome - a solid outline alone was too easy to miss,
  which made long-press selection look broken.
- **Undo and redo refuse while anything is writing (1.528).** `UiState.busy` is
  the one flag: a background run, a local run (`running`), or any activity row
  that is `RUNNING`, `QUEUED` or `PAUSED` - which covers a page job, an export,
  an import and a download. `UiState.canUndo`/`canRedo` include `!busy`, so the
  title bar's arrows dim themselves, and `undo()`/`redo()` check the same flag
  before touching the history and show *A process is still running. Wait for it
  to finish before undoing.* if reached anyway. The reason is not a stale view:
  an undo restores a snapshot taken **before** the job began and calls
  `saveNow()`, which writes that older scene over the pages the run has just
  stored. Do not relax this to "not running" - an import and an export write
  files just as a run does. A **paused** run counts as busy here; it is waiting
  at a pause point, but the check is cheap and a resume is one tap away.
- **Inline editor.** The draft lives in `EditorScreen` (`editingId`,
  `editingPageId`, `editingDraft`, `editSnapshot`), not in the canvas. While
  editing, the bottom bars are hidden and the card is the last row of the
  column, directly above the IME: `imePadding()` on the editor column is what
  lifts it, because target 36 no longer resizes the window for the keyboard.
  The RunBar stays visible but its settings pill and Run/Stop control are
  dimmed and disabled while the editor is open (1.403).
  A pause in typing commits through `vm.setTranslationOnPage` (320 ms debounce,
  so undo keeps whole sentences); **Done** (right of the field), Back, and a page
  change commit the same draft. Enter is a newline, not
  Done: `KeyboardOptions(imeAction = ImeAction.Default)` and no `onDone`.
  `finishEdit` restores the snapshot. **The title bar steps back while the
  editor is open** (1.210): `EditorTopBar` gets
  `canUndo = state.canUndo && editingId == null` and the same for redo, so
  neither arrow can revert the scene under the keyboard.
  **A tap on the source text copies it.** The card's header reads
  *Source text:* followed by the OCR line; tapping that line writes it to the
  clipboard. Android's own "Copied" is the confirmation; the copy has no app
  Toast of its own and no separate copy button. The translation field below
  stays editable.
  **A canvas gesture keeps the editor open**:
  dragging pans or moves, pinching and double-tapping zoom, and the card stays
  put; only Done, Back, a page change or leaving the project finish it. A canvas
  tap was treated as "aimed at the zoomed-in view" and closed the editor, which
  made it impossible to pan or zoom while typing.
  **Tapping another box moves the editor to it.** With the card open, a press
  away from the edited box is decided on *release*: a tap that lands on another
  box commits the draft, selects that box and opens its editor in the same
  zoom. Any other release - artwork, a pan, a pinch, a double-tap zoom - leaves
  the editor open. It was decided on the press until 1.73, and a tap that missed
  the neighbouring box by a few pixels closed the editor instead of moving to it.
  **The keyboard stays up across a switch.** `handOffEdit` commits and
  tightens the box it leaves but does **not** clear `editingId`: the next box's
  `onStartEdit` replaces it in the same gesture, so `InlineTextEditor` remains
  the same composable and its `LaunchedEffect(boxId)` re-requests focus. None of
  the canvas selection callbacks clear focus while an editor is open, because
  that folded the keyboard for a frame before the next box reopened it.
  **Closing the project commits the draft first** (`EditorScreen` wraps
  `onRequestCloseProject` in `finishEdit`), because the editor's dispose effect
  runs after the project is gone and the view model then has no page to write
  to. The drawer is outside the canvas, so opening it does not close the editor
  and the last keystrokes would otherwise be lost.
- **A box left alone is cut to its text.** When a layer leaves the selection
  (`changeSelection` in `LemonViewModel`), when the inline editor closes after a
  translation (`finishEdit`/`handOffEdit`/the page-change effect), at the end of
  the translation stage (`Pipeline.translatePages`, which always crops since
  1.169 - the fill now comes first, so no fill follows a translation to need the
  roomy frame), and after Find & replace actually changes a translation
  (`findReplaceProjects`, 1.463; tightened again to translation-only in 1.464 so
  source-only replacements leave the box alone), the frame is trimmed to the
  lines or columns the renderer drew (`PageRenderer.tightFrame`, applied by
  `TextFit.tighten`). It is a crop only: the alignment edge and the
  block centre (the top for columns) stay put, so no glyph moves or re-wraps.
  The box is padded by the same inset the renderer will take off it (the
  outline width plus 2% of its short side) and widened just enough to hold the
  widest line and reach the drawn size; the two are solved together, because
  widening a tall narrow frame raises its own inset. They used to be solved
  separately, and a two-line translation in a thin vertical balloon ended up
  0.2 pt short of its size, so the crop was refused and the empty space stayed.
  The box carries the size it was drawn at (`sizeOverride`), because auto-fit in
  a frame this tight would land a hair below it; a manual resize still clears
  that and resizes the font, as always. A fixed-size layer (an imported koharu
  block with `fit = none`) keeps its size and only loses the frame.
  **Alignment includes Justify and spaces keep their width** (1.576): `Align`
  adds `JUSTIFY`; `PageRenderer` stretches each line's internal whitespace runs
  to the frame width (leading whitespace stays as indentation; paragraph last
  lines are left-aligned), while `tightFrame` keeps the frame width and only
  crops the height. `TextLayer.breakParagraphEnds` stores which pinned
  `breakLines` end a paragraph (1.579), so a crop, resize or size step keeps
  earlier paragraph ends un-stretched; older scenes with pinned lines and no
  saved ends fall back to only the final line. CJK lines with no internal spaces
  and vertical text are not justified, and `.khr` writes `align: "justify"`,
  which koharu supports.
  Horizontal layout keeps leading and repeated spaces
  (`ha /   ha /     ha`), but tabs/spaces count in line width (so a centered box
  can keep blank left space), tabs are not wrap tokens, and trailing spaces are
  still trimmed at wraps and paragraph ends.
  **A bubble-sized box crops too and keeps its hidden frame** (1.429; skipped
  in 1.425–1.428). Detection saves the 100 % bubble frame in `TextLayer.bubbleBox`
  and sizes the visible box to the slider; on unfocus the visible box trims to
  its text like any other, while `bubbleBox` stays untouched. *Apply to this
  project* scales the saved hidden frame (falling back to `Frames.bubbleFrame`
  for older scenes), restores the visible box, and trims it back to text
  immediately (1.430), so the slider percentage remains recoverable after a
  crop or move and Apply leaves the box tight at the new size. Scenes from 1.425–1.428 have no
  `bubbleBox` yet and use the region fallback until their next Apply stamps it.
  Trimming is forced to the text (1.304): a side that changes by more than a
  pixel is taken, whether it shrinks or grows, and a box the text overflows is
  resized to hold the words instead of being refused - that refusal is why a
  stale tall frame kept refusing to trim. The two structural refusals stay: a
  turned box that is not a centred horizontal block (the rotation pivots on the
  frame centre, so a crop that moved it would move the text) and Latin set
  vertically (its transposed frame is positioned from the box's own axes). A
  blank box has nothing to trim.
  Selection and crop are one undo step; a second crop of an already tight box
  changes nothing. The crop is a saved edit, not a drawing rule: do not run it
  inside `PageRenderer.draw` or an export.
- **A long word hyphenates only when the text overflows** (1.180). `layout()`
  lays the text out whole first and that pass is untouched, so a box that fits
  renders exactly as it always did - checked pixel for pixel against the
  previous build. **Long dashes are wrap points without a mark** (1.575): an em
  dash (`—`), en dash (`–`) or horizontal bar (`―`) ends a token, so
  `summoning—kidnapping—Hero-sama` wraps after each dash instead of shrinking
  the whole bubble; a short hyphen stays inside the word for the rule below.
  Only when that pass overflows does a second search run with
  hyphenation on (`layoutHorizontal(hyphenate = true)`), and **the hyphen fills
  the frame** (1.298): a word that does not fit the rest of the line, or a line
  of its own, is cut at the longest prefix that fits plus `-`, and the
  hyphenated layout is taken whenever it fits - at a bigger size than the plain
  one (a translated word filling its box) or at the same size where the plain
  one overflowed (a fixed size dragged smaller, 1.299). When neither fits the
  height, the one whose lines fit the width wins, because a mark beats a word
  running out of the frame (1.300). That is what stops a
  translated word shrinking to fit a box a hyphen
  could fill, and it is why the box no longer grows to reach the minimum where a
  break already reaches it. The limits live in
  `TextLayoutEngine.hyphenatePrefix` (JVM-tested): at least six letters to be
  cut at all, three before the hyphen and three after, so "understood" is
  "under-" / "stood" and never "u-nderstood". **The room picks the cut**
  (1.293): among the cuts that leave three letters on each side, the longest one
  the line holds wins, so narrowing the box walks the hyphen left - "Something"
  is "Somet-hing" while the line holds five letters and "Some-thing" once it
  holds four, and "responsibility" takes its widest legal break at the width.
  **The cut is a syllable break**
  (1.289): the letter after the hyphen must be a consonant, which admits
  vowel-consonant ("Free-dom") and consonant-consonant ("Guar-dian") and refuses
  consonant-vowel and vowel-vowel, so "President" cannot be "Presid-ent" - the
  cut walks back to "Presi-dent". A possessive or contraction (`'s`, `'d`,
  `'t`, `'ll`, `'re`, `'ve`, `'m`, straight or curly) stays whole on the last
  piece and its letters do not count, so "President's" is "Presi-" / "dent's".
  A symbol is not a letter and never counts toward either side.
  **There is no character-by-character fallback** (1.291): a word no rule can cut
  is kept whole and flagged as overflow, its line running past the frame, because
  a hyphen dropped between two arbitrary letters ("Mistre-" / "ss", "stoppi-" /
  "ng") reads as a typo. Lines a box pinned under an older rule are dropped and
  wrapped again when a stored line ends on a hyphen and the next one holds fewer
  than three letters (`TextLayoutEngine.staleHyphenBreak`, read by
  `PageRenderer.prepare`), so a bad mark does not outlive the rule that made it;
  a fresh mark always leaves three or more, which is why the lines a drag or a
  crop just pinned are kept (1.292 — dropping them snapped a resized box back to
  one word).
  **Two things do not count** (1.254):
  trailing `,`/`.`/`!`/`?`/`;`/`:`/`…` is stripped before the limits are
  measured and rides on the last piece, so "together," is never "togethe-" /
  "r," and "hurt?!" is not a six-letter word; and a word that already carries a
  dash breaks at the last dash whose prefix fits, with no second mark, so
  "Rudolf-sama," is "Rudolf-" / "sama," - when no dash prefix fits the word
  moves whole rather than being cut inside the first part. `hyphenatePrefix`
  therefore answers `HyphenCut(prefix, addHyphen)` or null, and its `room` is
  the width of the whole piece, the mark included (JVM-tested in `HyphenTest`).
  **Do not hyphenate in the first pass**:
  every box in every project would re-break, and "only when it overflows" was
  the user's choice. The one place a hyphen outlives the pass is a grip
  release: the drag preview draws the snapped box at an exact size, which can
  overflow where the auto-fit does not, and the release keeps that layout with
  the size it was cut for (1.253).
  **A pinned wrap that no longer fits is wrapped again** (1.310). The lines a
  step, a crop or a resize stored are laid out as they are (`layoutFixed`), and
  hyphenation is not part of that path, so a box narrowed after its lines were
  cut drew one long line outside itself and no mark was ever tried.
  `PageRenderer.prepare` therefore re-wraps the text at the pinned size when the
  pinned layout is wider than the inner frame, and `TextLayoutEngine.layout`
  takes a hyphenated layout that is narrower than the plain one when the plain
  one runs out of the box, even if the piece left over still overflows. When the
  free wrap is wider too, the pinned *size* is what does not fit - at 32 pt a
  100 px box holds three glyphs, and "Insecticide" has no syllable break that
  short - so a layer with no exact size (`sizeOverride` 0) drops the pin and
  the auto-fit chooses again, which is what a resize would do. An exact size is
  the user's choice and keeps it; the crop grows the frame instead.
  **A blank row the user typed keeps its height** (1.314, fixed in 1.316).
  `layoutHorizontal` appends an empty line for a blank paragraph that comes
  after a line, so `A\n\nB` draws a gap between the two; a blank line at the very
  end is dropped, since it is a stray newline rather than spacing. The old pass
  trimmed every line and then filtered the empties, which is why pressing Enter
  twice looked like nothing happened. **A line that is only the space left at a
  wrap is not a row** (1.316): dropping the filter without a guard turned every
  space-at-a-break into a blank row, which showed as a stray gap in ordinary
  text ("hole and" / blank / "escape!?"). The wrap now appends a broken line only
  when it has a character, so the empty lines are exactly the blank paragraphs.
  The crop and the export read the same `totalHeight`, so the gap survives a
  deselect and is part of an exported page. A vertical (CJK) layer is unaffected:
  its columns are packed.
- **Resize and move.** Gestures live only in `canvas/CanvasGestures.kt`. A grip
  hit on the single selected layer starts `Mode.RESIZE`; only the four
  **corner** grips exist (`gripPoints`, `BoxMath.handleAt`) - the edge
  midpoints were removed on request, so do not add them back. **A drag measures
  once** (1.323): `Canvas` keeps one `PageRenderer.Measured` for the box under
  the finger (`PageRenderer.measure` / `drawMeasured`), keyed on the layer with
  its box normalised to the origin, the font stack, the font revision and the
  text defaults. Moving reuses it and only rebuilds the layout frame from the
  new position; a resize changes the size every frame and misses by design,
  which is what keeps its preview honest, and a text, typography or pinned-line
  change misses through the layer key. The release calls
  `vm.resizeLayerBox`. Moving or resizing sets `autoFrame = false`, because
  `Frames.resolve` otherwise overrides the box with the balloon.
  **A rotated box resizes around the opposite grip.** The finger travel is
  turned into the box's axes, then `BoxMath.resizeRotated` shifts the result by
  the rotated half-size change, so the corner opposite the grip stays where it
  is on screen; `BoxMath.resize` alone moved the centre and made a turned box
  slide under the finger.
  **The font follows the drag live.** `CanvasInteraction.preview` drops the
  layer's exact size while `resizingId` is set (`autoFit = true,
  sizeOverride = 0`), the same thing `vm.resizeLayerBox` does on release, so
  every frame of the drag re-fits the text. Keeping the exact size there made
  the text stay at the old size until the finger lifted. The box is not clamped
  to the page, so a box past the edge keeps its place.
- **A custom box is its own frame.** `vm.addTextLayer` sets `autoFrame = false`
  and `role = FREE_TEXT`; `Frames.resolve` returns the drawn box for any
  non-dialogue role even when it sits inside a balloon, so selecting it no longer
  jumps to the bubble. The old *Fit to balloon* chip was removed in 1.82, so a
  box stays on its drawn frame; the model still stores `autoFrame` and the role
  (an imported or older project keeps its frame choice).
  **A round balloon frames an inscribed rectangle.** `Frames.balloon` insets the
  bubble's bounds by 8 % and then shrinks that rectangle until its corners and
  edge midpoints are inside the bubble polygon, with a further 8 % pull-in. A
  circle's bounding box has corners outside the bubble, and text fitted to the
  box ran over the rim — on aoi 3 page 2 "Ah!" was drawn past the right edge of
  its balloon. A rectangular balloon contains its box, so nothing shrinks.
  `PageRenderer` then insets the layout frame by the layer's outline width plus
  2 % of its short side: the forced style's 4 px border is drawn 8 px wide, and
  a fit that ends exactly at the frame line put the last line's outline outside
  the box (aoi 3 page 8). The text still centres on the frame itself.
- **Three roles, two frames.** `TextRole` is `DIALOGUE`, `FREE_TEXT` and
  `SOUND_EFFECT`. The last two frame identically to the drawn box; the role
  decides what a koharu export calls the block: only `SOUND_EFFECT` is written
  as `sfx`, everything else as `text`, and `sfx` reads back as `SOUND_EFFECT`.
  The Properties **Sound effect** chip was removed in 1.82 (the categoriser
  was not worth its row); the role still lives in the model, is read from an
  import, and `LayerEdits.setRole` is kept for it. Every `role == FREE_TEXT`
  comparison must therefore become "not DIALOGUE" when the question is about
  framing, or a sound effect starts balloon-fitting again. The layer row no
  longer prints the role under its name (1.379); only the text is shown, because
  `Dialogue` was on nearly every row and the role cannot be edited there.
- **Long press, double tap, edges.** A **200 ms** hold on a box (1.407) runs
  `host.onLongPress` and opens `LayerMenuOverlay` at the press point; the
  gesture then skips its release action. While any inline editor is open the
  hold is **500 ms** (1.428; disabled in 1.410 and 1.417), so a quick hold does
  not raise the menu on the edited box or another box, while a full 500 ms
  hold does and its release does not hand the editor over; outside editing the
  200 ms hold is unchanged. The menu has **Select/Deselect**, **Process**, **Copy**, **Hide**
  and **Delete** (restored in 1.406, Copy in 1.421): if the held box was
  already selected, the selection is kept, the menu reads **Deselect**, and
  Deselect removes only that held box from `selectionAtDown` while other
  selected boxes stay; if the held box was not selected, the long press selects
  it alone, the menu reads **Select**, and Select adds only it back to
  `selectionAtDown`. **Process**, **Copy**, **Hide** and **Delete** target all
  selected boxes when the held box was selected, or the held box alone when it
  was not. **Copy** duplicates the target boxes and pastes them 32 page pixels
  up and left in page order through `LayerEdits.duplicate` and
  `vm.duplicateLayers`, keeping source text, translation, typography, angle,
  opacity, visibility, role and pinned lines; each copy gets a new `tx` id,
  drops detector/mask/cleanup links, pins `autoFrame = false`, and becomes the
  selection in one undo step. A balloon-framed original is pinned to its
  current resolved frame in the same edit so the copy beside it does not make
  the original jump to its detected box (1.422, 1.423).
  **Process** runs stages 2-5 on those target boxes (1.354) - masking,
  inpainting, OCR and translation - and leaves detection out because the boxes
  are already placed; an open inline editor is committed first, so its draft
  cannot land over the answer, and the run settings' scope and selection are
  left alone (1.356). **Hide** sets visibility false for every target box in one
  undo step (`LayerEdits.setVisibility`), and **Delete** calls
  `deleteLayers(target)`. The row is measured before it is placed: 10 dp
  right of the press and 30 dp above it when there is room, falling back below
  it only near the top edge, and clamped inside the canvas using its actual
  width and height, so a long label, a larger font scale or an edge press
  stays inside and the finger that opened it is never over an action (1.415).
  Any travel past `LONG_PRESS_SLOP_DP` (4 dp) of the path
  cancels the job, so a drag never opens the menu, and Back closes the menu
  instead of falling through to the close-project prompt. **Moving after the menu
  is open takes the gesture back** (1.318): a drag past 3 px dismisses the menu
  and lets the release keep the box where the finger leaves it, instead of
  dragging the box live and snapping it home because a held press never commits.
  The hold also marks the box as selected for the rest of the press, so the same
  finger can drag a box it has just selected with the hold. A double tap on **empty** canvas calls `host.onZoomAt` (1.75x at the
  finger); on a selected box it opens the editor, on an unselected one it zooms
  without keeping the box selected. Invisible 16 dp strips at the canvas edges
  open the drawer (rightwards) and Properties (leftwards); they carry
  `systemGestureExclusion()` so gesture navigation does not turn them into
  Back, though the app cannot ask for a full-height exclusion. **The strips are
  off while a painting tool is in hand** (`Brush`, `Eraser`, `Remove`, `Picker`):
  a brush press that lands within 16 dp of the edge used to be taken by the
  strip, which ate the first stroke and opened a sidebar. `EditorScreen` gates
  the strips on the tool; the title bar keeps both entry points. **An input with
  focus owns the edges too** (1.312): `inputFocused` is true while the inline
  editor is open (`editingId`) or a canvas number field holds the keyboard
  (`state.sizeEditing`), and it turns off the strips, so a sideways drag while
  typing pans the page instead of dragging a sidebar over it. The title bar's
  icons still open both.
  After a pinch, the remaining finger must be ignored (`else if (!transformed)`)
  or the view jumps when the first finger lifts.
  **Deleting a box is a long press or the RunBar trash.** The eraser's
  double-tap delete was removed while diagnosing a delayed first stroke on the
  phone; it is not needed, and the long-press menu's Delete remains.
- **Rotation.** `TextLayer.angle` is free, with `domain/Rotation` snapping to
  within 6 degrees of 0/90/180/270. The box stays axis-aligned; `PageRenderer`
  turns the text around the frame centre, and the chrome, the rotate grip and
  `Selection`'s hit tests turn with it (`Rotation.point`), so a tilted box is
  tapped and gripped where it is drawn. The grip hit is checked before the
  corner grips, and a resize drag is rotated back into the box's axes first.
  `interaction.rotateAngle` is the live angle while the grip is held; the layer
  is hidden from the composite and drawn live, like a drag.
  **Rotation does not grow the box, and it changes nothing but the angle.**
  `vm.rotateLayer` only sets the angle; it no longer runs `ensureExactBoxes`.
  `PageRenderer.prepare` lays a turned layer out in its unturned frame and then
  turns it with the frame, so the font size and the line breaks are exactly
  what they were at 0 degrees. It used to lay the text out in the largest
  upright rectangle that fits inside the turned box (`uprightWithin`), which
  re-wrapped the text and made the box grow; that function is gone. The box
  keeps its footprint, and at an angle that cannot hold the text the text
  overflows rather than resizing the box. A centred horizontal box is still cut
  to its text on deselect (see the crop rule): the trimmed frame keeps the
  centre, which is the rotation pivot, so nothing moves.
- **Borders on demand.** `settings.showTextBorders` (the dashed-square toggle at
  the right of the page bar, opposite the hide eye) draws a dashed outline in
  the palette's `primary` around every
  visible text box; the selected layer keeps the solid chrome and grips. It used
  to be a fixed red, which looked like the rose theme in every palette; do not
  hardcode it again. **The dash is measured in dp** (2 dp thick, 5 dp on,
  3 dp off, in `drawDashedRect`): as raw pixels it was a 2.5 px hairline on a
  high-density screen and disappeared over screentone. It is a view setting,
  persisted like the other preferences.
- **The page bar's eye opens the cleanup opacity on a hold.** A tap is the
  old gesture - hide every layer, tap again to show - but while the opacity
  row is open a tap closes it instead, and a hold toggles the row itself
  (`combinedClickable`; the long press suppresses its own click, so one press
  never does both). `CleanupOpacityBar` is a card floating over the bottom of
  the canvas - the progress strip's arrangement, and for the same reason: a
  row in the column takes 40 dp from the canvas, and the page shifts the
  moment it opens. **The eye is one drawn icon, shared by every visibility
  toggle** (1.176): `ui/components/EyeIcon.kt` paints a lens outline with a
  filled iris, and when crossed the slash of the reference icon with a
  transparent gap on both sides of it - the line reads as passing over the eye
  rather than through it, and the slash runs bottom-left to top-right. The lens
  is **two cubic arcs about 1.5 wide to tall** (1.178): two quadratics flattened
  it to half the height of their control points, which read as a squashed eye
  at 15 dp. It is a
  `Canvas` rather than an `ImageVector` because that gap is an erase:
  `BlendMode.Clear` inside an offscreen layer cuts the lens and the iris back
  to transparent, which a vector's paths cannot do. `EyeButton` is the
  `GhostIconButton` box around it, so the page bar's eye, the per-layer and
  cleanup/mask eyes in Properties and the "all text layers" eye are the same
  glyph at the same proportions; both states share the shape, so toggling a
  layer does not swap the silhouette. The content
  description names the tap (*Hide all layers* / *Show all layers*). It edits
  **its own values** (`cleanupOpacityView` and `maskOpacityView`), not the
  filling tools' levels, in the same sliding `DragPercent` row as the strip
  (1.348, 1.349): *Opacity* with *Cleanup* and *Mask*, full width in the card,
  each filled to its value. The card previews the mask while it is open
  (`maskPreview` is computed in `EditorScreen` as `cleanupRowOpen || fillingTool`,
  1.432) without changing
  `state.showMask`, the persistent Properties eye; closing the card returns the
  mask to that eye's state. Selecting the paint brush does not preview the mask
  layer (1.541): the red wash shows only while the mask eye or the eye card is
  on. While the row is open
  the canvas draws the cleanup and the mask at these view values, for *every*
  tool - a number that changes nothing on screen is a slider that looks broken.
  **It is hidden while the eraser or the inpaint brush is in hand** (1.173):
  those two carry the same controls beside the brush size, and two sliders for
  one overlay is one too many. `EditorScreen` decides with `fillingTool` -
  `cleanupRowOpen = showCleanupOpacity && !fillingTool` draws the card, gates
  the eye's hold, and tells the page bar that the row is not open. The flag
  itself is kept, so switching back to a non-filling tool brings the row back
  at its own value, which is what "the layers opacity slider shows up again"
  means to a user.
- **Two overlay levels for the filling tools, one for the eye.** The eraser and
  the remove brush draw two layers, each with its own level: the cleanup overlay
  (`cleanupOpacityEraser`/`cleanupOpacityRemove`, 0.8 by default, falling back to
  the old shared `cleanup_opacity`) and the red mask
  (`maskOpacityEraser`/`maskOpacityRemove`, 0.5, falling back to `mask_opacity`).
  `settings.cleanupOpacityView` (default 0.8) is the eye's own cleanup value and
  `maskOpacityView` (0.5) its own mask value, because judging a fill and
  inspecting the page sit at different strengths and neither should move the
  other (1.173, 1.349). `EditorCanvas` picks the cleanup alpha in one order:
  **the tool's cleanup level while the eraser or the remove brush is in hand**,
  then **the view's value while the eye's row is open**, then full strength for
  every other tool, the way an export does - a half-transparent cleanup under
  the text tool looked like a rendering fault. The mask alpha is the tool's
  while a filling tool is in hand, the view's while the eye row is open, and the
  eraser's otherwise (the Properties eye). The open row also
  draws the overlay when `Page.cleanupVisible` is off, and suspends the eye's
  hide-all peek, so the slider always has something to change. **Nothing tints
  the cleanup** (1.350): the eye row used to draw it bright red, but the mask
  now has its own box, so the cleanup is drawn as itself at the view's opacity.
  The eraser and the remove brush draw it as itself under the red mask, so the
  stack reads artwork -> cleanup -> mask, and both tools draw it even when its
  eye is off (`cleanupDrawn` includes `fillingTool`). The mask is what shows the
  area a fill will take. `BrushBar` shows a divider after the size, then
  **Opacity** and two compact value boxes, **Cleanup** and **Mask** (1.347);
  each is a `DragPercent`, which maps the finger's place across the box 1:1
  (1.350) instead of a track, so both fit beside the size controls; its
  background fills to the level, so the value reads
  without the number (1.348). The cleanup box writes `cleanupOpacityEraser`/
  `cleanupOpacityRemove`; the mask box writes `maskOpacityEraser`/
  `maskOpacityRemove` only and never changes the persistent Properties mask eye
  (1.431, 1.432; the automatic eye flip from 1.239 was removed). The mask is
  visible under those tools because `maskPreview` includes `fillingTool`. Both
  are 0-1; the mask levels are seeded from the single
  `mask_opacity` an earlier build stored, the cleanup levels from
  `cleanup_opacity`, so an install keeps its levels. `CanvasComposite.render`
  applies the tool's mask level as the wash's paint alpha, so the box does not
  rebuild the page-sized mask bitmap; the wash itself is built opaque. The
  tool's cleanup level is handed to `PageRenderer.draw` as `cleanupAlpha`. An
  export always draws the overlay at full strength, so the page a reader gets is
  the page that was cleaned.
- **Multi-select in Properties.** A layer row selects that layer; the tick on
  its left adds or removes it, exactly like a page tick, and the row prints its
  1-based number before the text (1.367), like the page and project rows.
  `RowTickAndNumber` (1.368) lays out the tick and number for the layer,
  Archived, instruction-profile and custom-font lists: a 20 dp glyph in a
  28 dp box (enlarged from 24 dp in 1.389 for a better hit area), the number is
  centred in a minimum 10 dp column that widens 6 dp per extra digit
  (1.389, so 3- and 4-digit numbers do not overlap the name) and grows to its
  measured text width under larger system font scaling (1.400), followed by
  4.5 dp. **Every checkbox is that same `RowTick`** (1.373): the project and
  page rows no longer use a wider 30–32 dp ghost button, so every list matches
  the 28 dp box and 20 dp glyph (1.389). **The type block is always shown** (1.374):
  with no layer selected it stays in place — dimmed to 40 % and blank (empty
  font, colour, size, direction, rotation, border, preview, source and
  translation) — instead of being replaced by a hint line, so selecting a box
  changes contents without moving the layer list. Its controls take `enabled`
  (`FontPicker`, `ColorRow`, `StepButton`, `PropertyChip`, `NumberField`,
  `HexColorField`, `CommitTextField`, `DropdownField`); `TextboxPreview` takes
  a nullable layer and draws an empty box for none, and its bitmap is shown only
  when it matches the current layer, text, stack, font revision and palette
  colour, so a previous layer's preview cannot flash while the next is made.
  A disabled `NumberField`/`HexColorField` renders blank with no placeholder and
  no one-frame old value (1.416). A disabled `FontPicker`,
  `ColorRow` or `DropdownField` closes its popup state so it cannot reopen if
  re-enabled (1.388). **Every ticked list prints its count**:
  projects, pages, layers, Archived, profiles and fonts all show
  `N selected` in the header beside *Select…* (layers and fonts gained it in
  1.373). **Sort and Select… are dimmed, not hidden, when a list is empty**
  (1.374): the project, page, layer, Archived, profile and custom-font headers
  all keep the two controls in place — `SortMenu` takes `enabled`, the link is
  `clickable(enabled = false)` in the muted 45 % colour — so nothing shifts
  when the first entry arrives. **List rows match 1.365 with five spots eased**
  (1.381–1.382): project rows use 12 dp horizontal and 8 dp vertical padding,
  with the last row using 10 dp bottom padding inside its own row so the card's
  bottom air stays 10 dp and a ticked last row's wash reaches the card border
  with no 2 dp strip below it (1.387); Archived and both recycle bins
  use 4 dp row padding with a compact clickable `Text` Restore (not Material's
  48 dp `TextButton`, text padding 8×6 dp in 1.389) and 30 dp delete icons;
  text-layer rows use 1 dp outside and 4 dp inside. Everything else stays at the 1.365 sizes: custom fonts 2 dp
  with 28 dp star/trash; profile rows 32 dp action icons and no extra vertical
  padding; static layer rows and the `Text layers` header 8 dp; pages 2 dp outside
  and 6 dp inside; picker rows 7 dp (fonts), 6 dp (models/stages) and 4 dp
  (providers); delete-selected items 6 dp. **Text layers have no reorder arrows** (1.373): stacking order changes
  nothing the user sees (the boxes are placed, not flowed), so the layer row
  ends at the eye and the trash; the old Move up/Move down buttons,
  `vm.reorderLayer` and `LayerEdits.reorder` are gone. **Select…** in the layer list opens the shared
  select dialog (1.366): its left button ticks everything when nothing is
  ticked, and clears the ticks as soon as anything is, and *Invert selection*
  flips the ticks.
  The sheet is one scroll sized by its content:
  type controls above, layer list below, capped with the **same 72 % of the
  window** as the Processing sheet (`heightIn(max = 0.72 * container height)` in
  `PropertiesSheet`, the same in `InferenceSheet`), so both sheets behave
  identically. **Opening starts where the user needs it** (1.433): with a text
  box selected the sheet stays at the Type section on top; with nothing
  selected it measures the Layers header (`onGloballyPositioned` /
  `positionInParent`) and animates `sheetScroll` to it once (`scrolledToLayers`),
  without reacting to later selection changes while the sheet stays open. Use a `Column` with
  `verticalScroll`, not a `LazyColumn` inside the sheet: the two nested scrolls
  fought and the sheet bounced; at 80 % the Properties content often fit and an
  up-swipe dragged the sheet itself. The 72 % cap keeps it scrollable, so an up
  swipe scrolls and a down swipe at the top closes, with the modal sheet's drag
  left on. The title's X, the scrim and Back also close it. **Keep the title
  inside the scroll.** 1.14 moved it into a fixed header above the body; an
  upward drag that started on the title then reached the sheet instead of the
  scroll. The cost is that the X
  scrolls out of view with a long layer list, which is cheaper than the jitter.
  **Sheet content scrolls without overscroll.** `NoOverscroll` (in
  `ui/components`) provides `LocalOverscrollFactory = null` around each sheet's
  `Column`: the Android 12+ stretch looks like the sheet fighting its own drag,
  and it appears exactly when the content is scrollable — the type block with a
  text box selected is what made it reproducible. Do not remove that wrapper.
  Do not put the type
  block in its own fixed-height scroll pane again - it reads as a window and was
  rejected.
  **A list is ticked through one Select… dialog.** The pages rail, the project
  list, the text-layer list (1.366), the Archived window (1.368), the
  instruction-profile window and the custom-font list (1.370) show *Select…*.
  It opens
  `ui/components/SelectRangeDialog`: a left button that ticks everything when
  nothing is ticked, or clears the ticks when anything is (the text layer's old
  Select all / Deselect all link, now shared), with a 500 ms hold on it
  clearing the ticks kept at every level; *Invert selection* on the right,
  which flips every row; and a range field parsed by `domain/parsePositions` -
  "10-20", "3", "1-3, 7"; a backwards range is the same range, a number past
  the end is clamped, and a junk token is skipped without losing the rest. **A
  range adds to the tick, it never replaces it** (tick pages 1-3 by hand, ask
  for 10-20, all six are ticked); the left button clears as soon as anything
  is ticked, and *Invert selection* flips the set (1.366). **An action keeps the
  dialog open** (1.367): `Select all`, `Deselect all`, `Invert selection` and
  `Add` update the count and the left button's label in place and show an
  Android toast (`Selected 5 pages`, `Selection cleared`, `Selection inverted`,
  `Added 3 pages`); only Close, Back or a tap outside dismisses it. `onRange`
  returns how many rows were newly added, the toast uses that count, and the
  field clears after `Add`; the shared logic is `domain/ListSelection.addRange`
  (1.388). Positions are
  1-based rows as the list is shown: the pages drawer prints that number before
  each thumbnail (`PageRow`'s `position`, from `itemsIndexed`), the project list
  prints it at the left of every row (`ProjectRow`'s `position`), and the layer
  list, Archived window, profile list and font list print it before each name
  (`RowTickAndNumber`, 1.367/1.368/1.370), so the range field does not ask the
  user to count rows. The range path only unions (`vm.selectPages`); `vm.clearPageSelection` clears and
  `vm.setPageSelection` replaces, which is what *Invert selection* uses on the
  pages.
  The Cleanup row carries a trash button that clears the page's
  cleanup overlay; undo restores it because the file is kept.
- **A list selects by sliding.** `ui/components/DragSelect.kt` gives the project
  list, the pages drawer, the layer list, the Archived window, the
  instruction-profile list and the custom-font list the same gesture: long-press
  a row, then drag up or down, and every row between the anchor and the finger
  takes the anchor's state - selected if it was not, the reverse if it was. The
  range is rebuilt from the snapshot taken at the press, so sliding back restores
  the rows the finger has left, and a fast flick cannot skip one. Rows report
  their window bounds (`dragSelectItem`), so the helper works on a LazyColumn and
  on a plain scrolling Column alike; holding near the top or bottom edge scrolls
  and re-hit-tests the pointer on every frame **where the list asks for it**:
  the Archived window's surface is the visible list, so its edges scroll it, the
  project list's surface sits on its outer scrolling viewport and ends above
  the pinned footer, so edge drags scroll the visible list rather than rows
  hidden under the footer card (1.416, 1.418), while the layer list passes `scrollBy = {}`
  and the fonts list does too, so a
  drag never moves the Properties sheet or the Settings page under the finger
  (1.371). While a drag runs the
  list's own scroll is off (`userScrollEnabled = !state.active`), and for a
  moment after it a row click is ignored (`state.clickMuted`) so the release
  cannot also open or toggle the row. Every nested control in a selectable row -
  project/page ticks and menus, profile edit/delete, layer eye/delete, font star
  and delete - checks `clickMuted` too (1.416).
  **A quick drag that starts and ends between frames still clears the mute**
  (1.452): `rememberDragSelect` keys the 180 ms mute cleanup on both
  `active` and `clickMuted`, so a true -> false `active` coalesced before
  composition cannot leave every list tick, row tap and menu ignored. A layer drag records one undo entry at the
  press and updates `selectedTexts` live (`setTextSelection`), cropping the
  boxes it left once at the end (`endTextSelectionDrag`); the type block is
  frozen to the pre-drag layer during the gesture, because inserting it
  mid-drag would shift every row out from under the finger. The project row's
  long-press menu moved to a three-dot button (`Project actions`) for this; that
  menu is a `Popup` with `DropUpOrDownPosition` (`ui/components/DropUpMenu.kt`)
  emitted inside a `Box` around the button alone, and its surface carries a
  fixed `width` (206 dp, narrowed from 230 in 1.168 - wide enough that the
  longest label stays on one line, narrow enough to read as the row's own menu)
  - a `DropdownMenu` beside the row anchors to the row's start
  edge and appeared at the far left of the screen, and a popup's constraints
  are the window's, so a minimum width alone let the menu stretch across it.
  **The menu is the row's whole action set** (1.167): *Delete*, *Archive*, *Set as translated* / *Set as not translated*, *Find & replace*, *Duplicate* and *Rename*, in that order (1.435 added Find & replace and Duplicate) - the destructive one first, then the filing decisions, then the quiet actions. Three icon buttons beside the tick left no room for a long name, and the batch jobs had to live somewhere; the row keeps the tick and the three-dot alone. A row's menu acts on the ticked projects only when that row itself is ticked; otherwise it acts on that row alone. Rename and Duplicate stay the row's own; Delete, Archive, Set as translated and Find & replace follow the ticked-row rule. `selectionMode`, `selectionCount` and `selectionTranslated` are what the labels read. Find & replace searches across its targets with a case-sensitive toggle, a `Replace word only` toggle (on by default; spaces, symbols or the text edge must surround a match, and the description shows `M → N` not changing `Member → Nenber`) and a `Source | Translation | Both` scope pill (default `Translation`); `Replace` is dimmed when find and replace text are identical, and a confirmation follows before saving, with a red warning not to close `Lemon MTL` while `Find & replace` is running or some targets will be left unreplaced (1.473, 1.474). It auto-trims only boxes whose translation actually changed (1.464), and an operation estimated over five seconds (from pre-scanned matched boxes) appears in the activity bar while it runs. Before any project is written, it downloads missing library fonts needed by translation boxes that will be trimmed, checks the fallback stack face when the layer font lacks glyph coverage, and treats a missing fallback face as unavailable for trimming; if a font cannot be used, a prompt offers `Continue with fallback font` or `Cancel`, and `Cancel` leaves every project unchanged. Continuing skips trimming only for the boxes whose font is unavailable (1.465, refined 1.466). Duplicate copies the folder immediately as `<name>-2`, `<name>-3`, … with a fresh project id and rewritten history. The search icon inside the project name field filters the list case-insensitively. At the root it looks through every project, grouped or not, and a grouped match shows `· in <group>` after its language (`groupNameOfProject`, 1.493); inside a group it filters that group's projects. It also shows matching `Archived` and `Recycle bin` projects and groups with indicators. Both categories use `SearchResultRow` with a `RowTick` and a three-dot menu: Archived offers Restore only; Recycle bin offers Restore and Delete forever. A project row opens the read-only preview, and a group row opens its Archived/Recycle bin window inside that group (`ArchivedDialogState.openGroup`/`TrashDialogState.openGroup`, 1.490, 1.493). The field text and the search mode are hoisted to `LemonApp` (`listField`, `listSearching`), so opening a project, or entering a group, and coming back keeps the same query; only the X ends the search (1.494). A ticked row's menu acts on all ticked entries of its category. `Create` is disabled while search is active. The project and group ticks are not pruned to the visible list - they persist across a search and across entering a group - and every action intersects them with what is visible before acting, so hidden projects are never batch-acted on.
- **A second tap on a paint tool returns to Select.** `vm.setTool` switches to
  `Tool.SELECT` when the tapped tool is the one already active and is not
  Select itself; Select stays Select. **Leaving a project drops the tool**
  (1.167): `closeProject` sets `tool = Tool.SELECT`, because a brush is chosen
  for the page in hand and coming back to a project must not hand you a brush
  picked in another one. A paint tool adds its 40 dp strip (size,
  cleanup) above the page bar; the tool row itself does not move, so a second
  tap lands on the same icon.
- **Selection size bar.** When Select has a text box selected, `EditorScreen`
  shows `TextSizeBar` in place of `EditorToolbar`: two `[<] [number] [>]`
  groups - **outline width** (1 point a tap, 0-32, one decimal) then the box's
  **font size** (1 point a tap, 1.307) - and the zoom control on the right.
  The four step buttons take the slack with `weight(1f)` and 34 dp height so
  they fill the row and match the number boxes; do not drop them back to the
  22 dp `StepButton` default. **A press steps at once and a hold repeats**
  (1.305): `StepButton` runs its action on the press and then every 100 ms while
  the finger stays, with no hold delay. The first step is the button's own and
  the repeats use `onRepeat`, both one point (1.307: the font size tapped four
  before, which made a tap jump and the hold that followed crawl), so a long
  hold does not overshoot. The border repeat is
  `vm.stepStrokeWidth`, which moves each box from its own width; the font repeat
  is `vm.stepFontSize(direction)`, whose step is one point by default
  (`FontSteps.STEP`). The same repeat is on the Properties
  sheet's two pairs and Settings -> Fonts' border width and minimum font size.
  **The loop ends with the finger** (1.306): the repeats are a `launch` inside
  `onPress`'s `coroutineScope`, cancelled in a `finally` after
  `tryAwaitRelease()`. A bare `while (true)` in `onPress` keeps running after
  the release, because `onPress` itself is not cancelled then, and a single tap
  stepped the value until the next press. Do not move the loop out of that
  scope.
  The bar reads the primary selected layer's
  typography; outline writes through `vm.updateTypography`, size through
  `vm.setFontSize`, and both cover the whole selection in one undo entry.
  **The number is the actual size, and it is live.** `Typography.sizeOverride`
  is serialized under the key `minSize` (what 1.82–1.92 called it, when it was a
  floor); 0 means auto-fit, above 0 it is the exact size the layer is drawn at.
  The field's `value` is the stored override and its `displayValue` is
  `effectiveSize` from `PageRenderer.fittedFontSize`. That readout is recomputed
  on every composition (do not remember it: a remembered value went stale after
  a box resize), and `EditorScreen`/`PropertiesSheet` read
  `FontProvider.revision`, so a font download recomposes them too. The field
  shows a whole number; focusing a legacy decimal size shows its one-decimal
  value (`NumberField.focusDecimals`) so leaving an untouched field does not
  round it. A typed value is rounded **up** to a whole point.
  **The steps are per box:** with several selected, each steps from its own
  actual size, not from the primary's next value; a typed value or a preset is
  still absolute. `domain/FontSteps` snaps the current size to the nearest point
  and adds or subtracts [FontSteps.STEP], one point since 1.307 (four before,
  which made a tap and the hold that followed disagree); there is no fractional
  `+4 + n` correction.
  **Changing the size scales the frame in the text's inner space.**
  `vm.setFontSize` and `stepFontSize` call `PageRenderer.scaledFrame`: it takes
  the frame the renderer lays text out in (`innerFrame`, the outline plus 2 %
  inset) and scales that by `target / current` about the centre to rebuild the
  drawn frame. **The kept line is then fitted** (1.325): glyph advances do not
  scale by exactly the size ratio at every point (a 57 -> 58 step measured 11 px
  wider on `some thing`), so the proportional box can come up a few pixels short
  and the wrap rule would break a one-line box into two. `fontBox` asks
  `PageRenderer.lineWidth` for the widest kept line at the new size and grows the
  box's extent about its centre through `frameForInnerExtent` until that line fits.
  Horizontal text grows the width. An upright column box is left to the
  proportional scale, because a column's "lines" run down the frame and a
  measured line width says nothing about it. Latin in a vertical box is turned
  and laid out in a transposed frame, so its lines run across the frame's height
  and *that* is the side that grows (1.327). One side only, and the box never
  narrows. The stored box carries no
  extra margin: adding one at every step
  accumulated, which is why a 70 -> 30 round trip left a wide, short box with the
  text in the middle. A step, a crop and a resize release **keep the lines the
  text is already on** (1.237): `TextLayer.breakText`/`breakLines` (and
  `breakVertical`, plus `breakParagraphEnds` for Justify since 1.579) hold the
  layout's lines, `PageRenderer.prepare` uses them
  while `breakText` still matches the drawn text, and `TextLayoutEngine.layout`
  takes them as `fixedLines`/`fixedParagraphEnds`. `stepFontSize`/`setFontSize`, `TextFit.tighten`
  and `resizeLayerBox` record them from `PageRenderer.linesFor`; a text edit, a
  font or writing-mode change clears them, and the live resize preview clears
  them so the drag re-wraps. There is no extra layout margin: the 2 %
  `EXACT_LAYOUT_SLACK` was removed in 1.237 because turning it on at the first
  step gave the text 4 % more room and pulled words up a line.
  `insetFor` / `innerFrame` / `scaledFrame` are the one inset formula shared with
  `prepare` and `tightFrame`. The exact size is drawn without a second fit.
  0 clears the exact size and leaves the frame alone. **A manual resize clears
  the exact size** and snaps the fitted size to a whole point by scaling the
  dragged frame slightly, so the number field stops showing decimals after a
  resize; the box stays on auto-fit and later text changes still re-fit. The
  live drag preview uses the same `PageRenderer.snapFrame` and forces the
  snapped `sizeOverride`, so the text does not shift when the finger lifts.
  **The preview measures the lines the release will store** (1.311): the canvas
  calls `PageRenderer.linesFor` on the snapped layer and hands that layer to
  `drawTextLayer` with `breakLines` and `breakSize = target`, which is exactly
  what `resizeLayerBox` writes with no exact size. Drawing the snapped size as
  an *exact* size instead was not honest at a pivot where no syllable break
  fits: the preview kept one long line, and the release's own draw cut it
  again, so the hyphen appeared only after the finger lifted.
  **The release must fit from the preview's state**: stored lines cleared, not
  the lines the layer still carries - reading those fits the old wrap into the
  new frame and lands the text on another size and wrap (1.248).
  **The release keeps exactly the layout the drag drew** (1.253). The preview
  draws the snapped frame at the snapped size as an *exact* size, so a long word
  that does not fit a line at that size takes a hyphen instead of the text
  shrinking back to one word. The release therefore measures the kept lines
  from that same state - the snapped frame, `sizeOverride = target` - and stores
  them with `TextLayer.breakSize = target`. `prepare` lays a kept wrap out at
  `breakSize` exactly (`autoFit = false`, `size = breakSize`) instead of
  searching for another size, so `fittedFontSize` and the size field report the
  size the finger saw. The pin belongs to the lines: it is read only while
  `breakLines` are in use, and a text edit clears the lines and so drops it,
  which is why a run's new translation re-fits as before. `scaledFrame` returns
  the frame unchanged for a ratio of one - scaling the inner frame and adding
  the inset back lost a fraction of a pixel and wrapped a line differently at
  the same size.
  **A size field keeps the box above the keyboard.** `NumberField` reports focus
  changes; `UiState.sizeEditing` makes `EditorCanvas` call `viewport.focusOn` for the
  selected box exactly as the inline editor does. `EditorScreen` snapshots the
  viewport when that starts and restores it when the field loses focus or Done
  is pressed, so the zoom does not stay. Typing waits for Done/focus loss
  (`NumberField.onCommitFinished`), so "20" is not resized as "2" then "20"; the
  step buttons and the Properties dropdown commit immediately.
  The Properties sheet's Border width field has the same `<` `>`
  pair (30 dp, 1 point a tap), sharing `ui/components/StepButton.kt`; its Font
  size row wraps the number in the same pair at 1 point a tap (1.307)
  (`vm.stepFontSize`, so each box steps from its own drawn size). The preset
  dropdown takes the left half of the row and the stepper group the right, so
  the number is exactly Border width's width and the two `<`/`>` pairs line up
  (1.198). Settings → Fonts' Border width and Minimum font size rows carry the
  same pairs, both 1 point a tap (1.249, minimum size since 1.307), and both number fields are
  84 dp wide so the two pairs line up (1.250).
  The separator and the zoom must sit at the same x as in `EditorToolbar`:
  both bars are `[the rest, weight(1f)] [10 dp] [divider] [4 dp] [ZoomControl]`,
  with `ZoomControl` fixed at 108 dp. Give the step buttons the slack inside the
  weighted part, never the trailing controls, or the divider jumps when the two
  bars swap.
- **Import selects the page.** `vm.importUris` sets `activePageId` to the first
  page when the open project had none (or the current one vanished), so a page
  imported into an empty project is on the canvas without touching the rail.
- **Everything the mask claims goes to the model.** There is no flat-fill or
  plane-fit pass in between: the fill is the chosen inpainter over the mask,
  and nothing else. 1.58 removed them (setting, warning, `fillFlatBoxes`,
  `fillTiers`, `fillSpeck`, the Telea port) because they were worth less than
  the pass they saved once Hayai Inpaint Nano ran a 512 crop in a fraction of
  a second, and because each one could misfire on a page with tone under the
  lettering — a flat balloon painted one colour, a dense box over art losing
  the art behind it. If a page comes out wrong now, the mask and the model are
  the only two things to look at.
  **Mask pixels become crops.** `labelAll` labels the mask's connected
  components and `planTiles` groups them into 512 squares the way koharu's
  window plan does: a component joins the tile that grows least while the union
  stays within the model's side and inside the same panel, so three tone
  balloons cost one pass, not three, and a crop on one side of a gutter cannot
  bring the next panel's artwork in as context. `ai/InpaintTiles.kt` holds both;
  they are pure mask functions, so the grouping is JVM-testable. A brush
  stroke's own mask goes through the same plan, and a page with no tiles (an
  empty mask, or every cell outside the boxes a page-level fill keeps) leaves
  the page untouched: `InpaintEngine.inpaint` returns `null` rather than a
  transparent overlay, so a good previous fill is not replaced by nothing.
  **Only masked pixels are written back**, so a model that returns its whole
  crop cannot paint over artwork beside the hole.
  **A manual fill continues from the page as it looks** (1.363).
  `removeRegion` composes `pageBitmap` with `cleanupBitmap` - `PageRenderer.draw`
  over a white page with `page.copy(text = emptyList())` - and hands that to the
  inpainter, so patching beside an earlier fill reconstructs from the cleaned
  page instead of the original lettering underneath it. The run's Inpainting
  stage still reads the original artwork, because its mask is built from those
  original boxes; only the brush uses the composite. **A successful manual fill
  also records its area in the stored mask** (1.542): `vm.removeRegion` calls
  `MaskPainter.paint` with the stroke boxes after `pipeline.removeRegion` wrote
  a new cleanup file and attaches the new `maskFile` in the same `applyPage`, so
  the red mask wash covers the inpainted area when the mask layer is shown and
  page Inpainting sees those cells (trimmed to text boxes). A failed or no-op
  fill leaves the mask untouched; one Undo restores both cleanup and mask.
- **Four kinds of hiding.** `UiState.hideAllLayers` is the page-bar eye and a
  pure view state: the composite is built with no text and no cleanup overlay,
  and the mask layer is hidden with them. **Crossing the eye also clears the text
  selection and makes every box untouchable** (1.289): `CanvasGestureHost.textHidden`
  skips `textAt` and `Selection.hitTest` at the press, the draft release and the
  editor hand-off, so a tap pans and a drag moves the page while the boxes are
  gone; `toggleHideAllLayers` empties `selectedTexts` without recording an edit,
  and `nudge`/`rotate` refuse while hidden, so no invisible box can be moved from
  the arrows. The canvas rotate and resize grip checks also use `single = null`
  while `textHidden`, so a layer selected from Properties cannot be turned or
  resized by touching its invisible grips (1.416). **Holding that eye opens its opacity
  row, and while the row is open the peek is suspended** (1.172): the page, its
  text and the cleanup overlay are drawn, even though the eye is still crossed
  and stays crossed once the row closes. The row itself is not offered under
  the eraser or the inpaint brush (1.173) - those carry the slider on the brush
  strip - so the peek stays as it is there.
  A slider over a blank page was a
  number that changed nothing - the same reason the open row draws the overlay
  whether or not `Page.cleanupVisible` says so.
  The `Text layers` eye edits every layer's `visible` flag in one undoable step.
  `Page.cleanupVisible` is per page and only the canvas honours it — exports
  keep the overlay. A hidden layer draws no chrome, so no grips float over a
  blank page. The Properties **Mask** row's eye is `UiState.showMask`, also
  view-only: `maskOverlay` turns the white-on-black mask into a tinted wash
  that the renderer draws under the text (1.351), and an export never includes
  it. **Only that Properties eye changes the persistent mask state** (1.431,
  1.432): `setMaskVisible` is the sole place that turns `showMask` on, and
  `closeProject` resets it. Selecting Eraser or Remove no longer sets or
  clears `showMask` (`setTool` changes only the tool), and the brush strip's
  **Mask** opacity box only stores `maskOpacityEraser`/`maskOpacityRemove`
  (`ensureMaskVisible` is gone). Temporary visibility is computed without
  changing the eye: `maskPreview = cleanupRowOpen || fillingTool`, so the
  eraser/remove tools show the mask while in hand and the page-bar eye card
  previews it while open; closing either returns the mask to the Properties
  eye's state. The paint brush does not preview the mask (1.541). The wash is
  built while `showMask || maskPreview`.
  **The eraser clears the mask under its stroke too** (1.296):
  `paintStroke(boxes, erase = true)` also calls `MaskPainter.erase`, which
  paints the stroke's boxes black in a copy of the page's mask and writes it
  under a fresh name (`newMaskFile`), so the artwork comes back and the next
  Inpainting has no hole there. Undo points at the mask it replaced, and the
  canvas rebuilds the wash because `maskWash` keys on `page.maskFile`. A page
  with no mask, and the Remove brush, are untouched by the eraser. The held
  trash's delete uses the same painter (1.342).
  **The paint brush paints the mask too** (1.541):
  `paintStroke(boxes, erase = false)` calls `MaskPainter.paint`, which copies an
  existing mask or creates a black half-page mask (`TextMask.SCALE`) and paints
  the stroke's rounded boxes white; cleanup and mask files are attached in one
  `mutatePage`, so one Undo restores both. The mask wash appears only when the
  mask layer is shown (eye or eye card), never automatically with Brush. Page
  Inpainting still trims the stored mask to text boxes (`MaskTrim.keepInside`),
  so brush-painted mask outside text boxes is not counted by page Inpainting;
  manual Remove fills with its own stroke mask and then adds it to the stored
  mask (1.542).
  **The paint tools hide the text** (1.204): while the tool is Brush, Eraser or
  Remove, `Canvas` builds the composite from `page.copy(text = emptyList())`, so
  the canvas and the loupe (which samples the composite) show the artwork and the
  cleanup without the translated words. Select, Text and the colour picker keep
  them, and the selection chrome still draws. `composite.textHits` is empty while
  painting, which is harmless because no paint tool selects a box. It is a
  render-time rule: the scene is untouched and an export keeps the text.
- **Live preview.** `TextboxPreview` renders the selected layer with
  `PageRenderer.drawTextLayer` into a small bitmap whenever the text or
  typography changes. It is the canvas renderer, not a Compose approximation, so
  font, colour, border, alignment and rotation match exactly. The bitmap also
  gets a stroke rectangle in `colors.primary` around the frame - the text box
  border the canvas shows around a selected box - thick enough
  (`max(3px, 1.5 % of the short side)`) to survive the thumbnail scale; the
  primary is in the `produceState` keys so a theme change redraws it.
- **No font is bundled; the picker searches koharu's library.** The faces come
  from `huggingface.co/datasets/finnuen/lemon-mtl-fonts` — 1,019 faces, 2.8 GB,
  a mirror of `mayocream/fonts`, the same set koharu desktop downloads. Font
  files and previews try the finnuen mirror first and fall back to
  `mayocream/fonts` if a request or its validation fails (1.389, 1.400;
  `FontLibrary.BASES` and the catalog script's `INDEX_URLS`). Each attempt
  checks the catalog size and SHA-256 (or image bounds for previews) before it
  is kept, so a corrupt 2xx response falls through to the next mirror; progress
  spans the base attempts and ends at 100 %. A cached file is accepted only when
  its length and SHA-256 match the index (`FontLibrary.isVerified`), so a
  same-size corrupt face is replaced rather than kept (1.416). The cached check
  runs on IO with no activity entry, and `FontLibrary.ensure`'s `onDownloadStart`
  fires only when bytes really need fetching, so opening a project never shows
  a fake `Downloading` line for a face already on disk (1.418). Every downloadable asset comes from finnuen's
  own accounts: fonts from this dataset, models from `finnuen/lemon-mtl-models`,
  APK updates from `finnuen/LemonMTL` on GitHub (1.375) - except a model's
  fallback sources, which are byte-identical copies from ModelScope or the
  upstream Hugging Face repository, checked by size and SHA-256 like the mirror.
  The font dropdown (`FontPicker`) lists the whole
  library plus the imported faces, with a star and search; **Settings → Fonts**
  keeps only the imported `.ttf`/`.otf` files, at the bottom of the tab, where
  they can be added, starred, sorted and removed. **The custom-font list has a
  Sort menu** (`model/FontSort.kt`, persisted in `font_sort`, 1.373,
  `Newly added` 1.414): *Favourites first* (the old order, still the default),
  *A → Z*, *Z → A* and *Newly added* (the import order reversed, newest first);
  the star and the number order follow the list as shown. Sort and Select…
  share one row under the Add button (1.374), dimmed while the list is empty.
  `FontCatalog.ids()` is the picker list,
  `FontCatalog.local()`/`settings.localFonts` the custom section. The APK holds
  only `assets/font_catalog.json` (names, files, sizes, 100 KB, built by
  `tools/build_font_catalog.mjs`). `FontLibrary` resolves an id and downloads the
  file into `Lemon MTL/Fonts/` the first time it is used (the picker's selection,
  or a page that stores it, via `vm.ensurePageFonts`), and bumps `revision`;
  `FontProvider.revision` is that flow and the canvas and `TextboxPreview` keep
  it in their keys, so a page redraws in the real face when it lands. Until then
  a missing face draws as the system face — `FontProvider` must NOT cache
  `Typeface.DEFAULT` under an id, or the face stays missing for the rest of the
  process. The ids projects already store (`CCWildWords`, `Adobe Heiti Std`, …)
  are kept by `Fonts.REMOTE`, which names their file; every other face is
  `hf:<file name>`. A new install fetches `CCWildWords` and `CCWildWordsLower` at
  startup so it can typeset at once; a new text box starts in the default face
  (`SettingsState.defaultFont`, CC Wild Words Lower until changed). A download
  shows in the activity strip as `Downloading <name> <size>` with real progress.
  **`FontProvider.forLayer` caches the resolved face per text; that cache must be
  cleared when the revision moves** — it used to keep the system face from before
  the download and only a restart fixed it. A download is checked against the
  SHA-256 the index carries (`sha` in `font_catalog.json`, written by
  `tools/build_font_catalog.mjs`) before it is kept, so a truncated or garbled
  face cannot be cached and then fail to load silently; two callers asking for
  one face share a single download through a per-id lock.
- **Applying the default face to a project.** `Settings → Fonts` has one action,
  *Apply the default font to all text*: it asks first (a dialog naming the
  project, the face and the text box count), then rewrites every layer's
  `typography.font` in one `mutateProject`, so undo restores the old faces.
  Sizes, colours and positions are untouched. It is an action, not a standing
  rule — defaults must never override an existing layer on their own.
- **Fonts in the UI are drawn in themselves.** A library face is listed from the
  dataset's `previews/<file>.webp`, which is that face's name rendered in it, so
  browsing costs kilobytes and never downloads a font. Those previews are
  transparent with near-black ink, so `FontName` puts them on a light chip
  (`PreviewPaper`) — without it they vanish in a dark theme. An imported file is
  drawn with `Font(...)`/`rememberFontFamily`. `FontPicker` searches the whole
  library plus the imported faces and shows every match — it used to cap the
  unfiltered list at 80, which made it appear to stop at "Bottlerocket BB"; do
  not reintroduce a cap (the `LazyColumn` composes only what is visible). The
  star is the favourite (`favoriteFonts`), and `SettingsRepository.fonts()` is
  *favourites + the `font_stack` tail + SYSTEM* — the fallback chain, never the
  whole library, since every entry is a face to try per glyph.
- **Local fonts.** `Settings → Fonts` copies each picked `.ttf`/`.otf` (the
  picker accepts several at once) into `Lemon MTL/Fonts/` in phone storage — or
  `filesDir/fonts` before the grant — and stores `id|label|file` with the
  **absolute** path in preferences. `FontCatalog` holds that list: labels
  resolve for every call site, ids list after the library, and
  `isLocal(id)` is the `local-<hash>` prefix the renderer uses to load a
  Typeface from the file. Compose previews use `Font(File)`; `FontProvider`
  uses `Typeface.createFromFile`; both fall back to `filesDir/fonts/<name>` for
  a legacy relative entry. `migrateLocalFonts()` runs at startup and on resume,
  copies pre-grant fonts out, and merges `Lemon MTL/Fonts/fonts.txt` (written
  whenever the list changes) back into preferences, so the list itself survives
  an uninstall. Downloaded library faces sit in the same folder but are not in
  that list — a file's presence is what makes an `hf:` id usable. Removing an
  entry asks first and then deletes the file (1.282): the dialog names the face,
  says its text boxes fall back to the default face, and that the file cannot be
  brought back from the app. It is the one delete with no Trash behind it.
  The list's rows are numbered and slide-selectable, and it carries the shared
  `Select…` dialog (1.370); its star and trash act on their own row or on the
  ticks.
- **A text field starts at the end.** `LemonTextField` holds a
  `TextFieldValue` whose selection starts after the last character, so a rename
  dialog, the inline editor or a settings field that takes focus does not put
  the caret before the first character (typing used to prepend). A tap or drag
  still places it, an edit in the middle keeps its place, and only a new
  outside value moves it to the end. A selection-only change does not call
  `onValueChange`, so moving the caret is not an edit. The instructions fields
  opt into `startCaret`: a tall textarea starts with the caret at the beginning,
  and focusing it no longer scrolls the whole text to the bottom. Rename dialogs
  opt into `selectAll`: the field starts with `TextRange(0, value.length)`, so
  the whole name is already selected and one Backspace clears it (1.431).
  **A double tap selects a word** (1.314, tightened in 1.315). The core text
  field only places the caret on the second tap, so `LemonTextField` watches
  pointer ups on the `Final` pass — after the field has handled the tap — and
  selects the word around the caret it just set (`wordRangeAt`: letters and
  digits, with an apostrophe kept inside a contraction). It consumes nothing, so
  long-press and drag selection keep working; a caret on a space or punctuation
  selects nothing, which leaves the tap as a plain caret placement. Only a press
  that is short **and** stays within 24 dp counts as a tap, so a drag that ends
  inside the 320 ms window cannot be mistaken for the second tap and replace the
  range just selected. The observer is off for a disabled field (the locked API
  key).
- **Typed numbers.** `NumberField` / `HexColorField` keep the text while
  focused and apply valid values live; an outside change wins via `lastSent`,
  but never over a draft the user has touched while the field is focused
  (`dirty`). Do not re-key the field from the model on every keystroke.
  **A number above the maximum falls back to it as it is typed** (1.184): a
  1-100 field shows `100` the moment `150` is typed, and the value it applies is
  100 too. **Below the minimum the text is left alone** (1.187): the value
  applied is the minimum, which keeps `1` typeable as the start of `15` -
  rewriting it to a floor of 5 made typing `15` produce `55` - and the text is
  normalised to the minimum on commit. Do not "fix" that into a symmetric clamp,
  and do not go back to "keep the digits, apply them on Done": the export button
  is reachable while the field still holds focus, so the value written was the
  last in-range prefix.
  `NumberField` also takes a `displayValue` for a field whose shown number is
  derived (the font size, where 0 means auto and the shown number is the fitted
  size): it is used while unfocused, focusing shows the stored value, and leaving
  commits that — so a readout can never become a setting by accident. Leaving a
  field unchanged is a **no-op**: `commit()` compares with the value it opened
  with and calls neither callback, because `setFontSize(0)` on a fixed box turns
  on auto-fit and marks `minApplied`. The editor clears focus on a canvas tap
  before changing the selection, so a typed size commits to the box it was
  typed for instead of being re-keyed from the next box.
- **Overlays are kept for undo.** A cleanup overlay is written under a fresh
  name (`<pageId>-<millis>.png`) and the file it replaces is **not deleted**,
  because the undo stack points at it: with the file gone, one undo appears to
  erase every fill at once. The name is part of the page state and of the bitmap
  cache key, so reusing it leaves the canvas on the old overlay until the page is
  reopened. A mask file follows the same rule now (`newMaskFile` adds the
  stamp), so undo restores the previous mask and the mask layer's eye redraws
  when a run writes a new one. `ProjectRepository.sweep(project)` runs when a
  project is opened and deletes every cleanup, mask, page image and textbox file
  no page or saved history refers to any more - that is what keeps the folder
  from growing. Legacy root `.txt` backups and snapshots are left in place
  (1.546).
- **Undo history can outlive the project, on request.** Settings → Pipeline →
  *Keep undo history* (`persist_history`, off by default: it is the
  project's disk that grows). On, the stacks are written into
  `<project>/history/` - `index.json` naming the steps in order, and
  `s-<sha>.json.gz` holding one scene each - and read back by `openProject`
  before the sweep. Written when the project closes, when the app is
  backgrounded (`MainActivity.onStop`, so a kill after Home loses at most
  the last second) and by Close Lemon MTL, at most 20 steps per stack; the
  in-session stack stays at 100. A state that comes back costs no new file,
  because the name *is* the hash of the bytes.
  **Recorded trade-offs from the 1.366-1.387 audit (1.389):** the font mirror
  is a static snapshot with no automatic upstream sync (#7); text layers have
  no reorder controls or `LayerEdits.reorder` (#13); layer rows hide the
  `Dialogue` / `Free text` / `Sound effect` subtitle (#14); the public
  `finnuen/lemon-mtl-fonts` mirror still carries proprietary faces and its
  licensing responsibility stays with the account — no code-level fix. A failed
  delete-all profile write now writes the `untitled N` replacement before
  moving old profiles, so it leaves the old set intact (1.389).
  **All history files can be cleared at once** (1.368): *Clear all undo history
  files* under the Settings toggle (with a confirm) deletes every `history/`
  folder under Projects, Archived and the project trash - in the active tree and
  the private stand-in - clears the open project's live stack, `sessionHistory`
  and `historyDirty`, joins an in-flight write first, and toasts `Undo history
  cleared`. New edits start a fresh history while the toggle is on. A delete
  failure returns -1 from `ProjectRepository.clearHistoryFiles` and shows the
  error instead of success; `clearingHistory` blocks new writes while the clear
  runs, and background/close paths wait for `historyClearJob` (1.388). A failed
  clear restores the live and session stacks it saved (keeping edits made during
  the clear), including the previous redo stack when no new edit occurred during
  the clear (1.416); `historyClearGeneration` and `clearingHistory` stop `openProject`
  from restoring a history read started before or during the clear, and
  `saveSessionHistories`/`onCleared` do not write history back over a clear in
  flight (1.400).
  **Leaving a project keeps its undo/redo in memory** (1.102). `closeProject`
  stores the newest 20 steps of both stacks in `sessionHistory` before it
  clears the open ones, and `openProject` restores them; walking out to the
  list and back is not closing the app. That map is the whole story with the
  setting off - nothing is written to the folder, and the copies die with the
  process. With it on, the folder is written as before and the folder is the
  copy that survives a restart.
  **A full close is the purge, and only then.** `shutdown` (Close Lemon MTL)
  and `onCleared` (the activity finishing) clear the folders of every project
  visited this session when the setting is off, and drop `sessionHistory`;
  with it on they keep the folder. Switching the setting off no longer deletes
  anything at once - a toggle is not an app close. A process kill leaves no
  session map and no new folder, so the next launch is clean; a folder an
  earlier session or an import left is still read (see below) and is cleared
  at the next full close.
  **A failed folder write is retried.** `saveHistory` clears `historyDirty`
  before its IO write so an edit during the write can mark itself; a failed
  write (disk full, folder gone) sets it back to true, so the next close or
  backgrounding tries again. The flag is `@Volatile` because the write runs on
  IO. History must not silently claim to be saved.
  **A closed project's stack is written again on the way out.**
  `sessionHistory` keeps the `Project` object with the snapshot, so
  `saveSessionHistories` (called from `MainActivity.onStop`), `shutdown` and
  `onCleared` can rewrite a closed project's folder if its first write was
  still in flight or had failed. Without that, a project closed just before
  Home/Close could lose its latest steps to a process kill.
  **The sweep keeps what history points at.** The snapshots reference
  cleanup overlays, masks and page images that are no page's current state;
  handing those names to `sweep` is what stops the first undo after reopening
  from painting with a file that is gone. A stack restored from `sessionHistory`
  has no folder to read them from, so `HistoryStore.references(snapshot)`
  derives the names from the entries instead.
  **Reading is unconditional; writing is the setting.** A project that carries
  a history - imported, copied back by hand, or kept from when the setting was
  on - gets its arrows even with it off, and nothing is deleted on the way in.
  A delete at open time would quietly throw away an imported history.
  **A history entry is untrusted input.** `HistoryStore.read` accepts only
  `s-<hash>.json.gz` inside the project's `history/`, caps the index at 1 MB and
  an entry at 32 MB, and `sanitize` rejects an entry from another project id and
  any page whose `imageFile`/`cleanupFile`/`maskFile` leaves the folder. Without
  that, a crafted archive could make Undo adopt another project (and save into
  its folder) or export an arbitrary readable file through the history's
  cleanup names; page edges are clamped like a stored scene.
  **An archive can carry it.** *Include undo history* in either export sheet
  (`export_history`, remembered like the format) writes `history/` into the
  *Lemon MTL project* zip - the editor passes the live stacks, the project
  list reads each closed project's folder - together with the overlay and mask
  files those snapshots name, which are not the current scene's files. A
  page-scope export trims the stacks to the pages it carries (`within`), so a
  snapshot never points at artwork the zip left out. On import, `adoptHistory`
  decodes each entry, re-encodes it under
  the new project id (a stored id belongs to the source project), drops the
  whole history if one entry is missing or unreadable, and the import prunes
  the artwork, overlays and masks nothing refers to. A zip without history
  imports as it always did, and a zip *with* history still imports into a
  build that never heard of it.
- **Storage migration.** When "All files access" is granted, `migrateLegacy`
  copies every private project into `/sdcard/Lemon MTL` (copy, never move). "Already
  migrated" must mean *the id resolves inside the public root*: a project created
  before the grant is already in the in-memory `folders` map pointing at the
  private tree, and treating that as done is what made pre-grant projects vanish
  from the list. Stale private mappings are dropped afterwards; a failed copy
  keeps the old mapping so the project can still be opened. `PhoneStorage.hasAccess`
  is the one access check (all-files on API 30+, WRITE permission below); the
  settings mirror uses it too, because a mirror that only knew about API 30+
  silently skipped Android 8 and 9.
- **Detection runs in tiles, in parallel.** `LayoutDetector` opens
  `layout.tflite`, fixed at 528x528; the desktop checkpoint runs at 1152. A page
  bigger than 900 px is therefore also run on a 2x3 grid of overlapping tiles
  (six passes plus the whole page), and text boxes from every pass are merged
  (IoU >= 0.35 or one box 60 % inside the other, union growth capped at 1.8x).
  Without tiles a phone page is squashed to 0.47x0.33 and small narration is
  lost. Text and bubbles come from every pass; panels and onomatopoeia come
  only from the whole-page pass. `LayoutTiling.passes` marks the whole-page
  pass `full` explicitly - a tile that starts at 0,0 is still a tile, and
  comparing coordinates let its clipped panels in and dropped its finer masks.
  Do not "simplify" this back to a single pass: that is the bug this replaced.
  **A union box is dropped.** One pass sometimes reports two close sentences as
  a single text instance next to the two real ones. `mergeText` finishes with
  `domain/unionBoxIndices`: a box that contains two or more smaller boxes
  (≥90 % of each inside) which together fill ≥75 % of it is that union and is
  removed; a big box that merely contains two boxes in its corners is kept.
  The 90 % matters: the 18.jpg union sat at 94 % on one side and a 95 % test let
  it through. `TextBoxesTest` pins both cases.
  **Diagonal text gets two extra passes.** After the tiled passes,
  `angledTextHits` runs the whole page turned by -30° and +30°, maps each text
  box back (its AABB) and stores `angle`, so a slanted caption the straight
  passes ignored becomes a text layer. Only text is taken from those passes, a
  turned hit is dropped when a straight box already covers it (`suppressAngled`)
  and it must score ≥0.4: at the ordinary threshold a 0.26 false box over
  artwork on 18.jpg appeared. The model labels a sound-effect banner (18.jpg's
  `戻る力`) as **onomatopoeia**, not text, so it stays a region and not a text
  layer; SFX translation is a separate feature. Planes are not built from
  turned hits; `TextMask.build` masks their ink with `inkBoxes` instead. OCR
  reads such a layer from a copy of the page turned back upright
  (`Pipeline.rotatePage`), and the renderer lays the translation out in the
  box's own frame and turns the whole thing, so the turn does not re-wrap it.
  The seven tiled passes run on a pool of independent `Interpreter`s (each pass
  has its own tensors, so they cannot share one): four runners two threads each
  on a High 6+ core device, fewer below, capped by `ActivityManager` free memory
  because four 131 MB models on a 2 GB emulator got the process killed. The
  interpreters are opened in parallel too. Measured on a 6-core/4 GB emulator:
  45 s sequential, 17.5 s with four runners, same boxes and regions. Medium/Low
  keep the configured thread count instead of the eight-thread burst.
  Do not batch the passes through `resizeInput`: XNNPACK's delegate refuses a
  batch above one on this graph.
- **The inpaint mask is lettering, not boxes.** `TextMask.build` prefers the ink
  inside a text box for **every** box, balloon or not: it stamps
  `stampBoxInk`/`stampRotatedBoxInk` at half page scale, clips the result to the
  balloon polygon it belongs to (1.5 px inside the edge) and closes it by two
  half-scale pixels. The 132-cell instance plane is only the fallback, for a box
  whose ink cannot be separated from its background (a busy or noisy patch), and
  it is the reason a non-balloon box used to be masked as a block: the block
  covered whatever shared the box — on 18.jpg the arrow under 踏む — so the flat
  fill painted it white. A box-shaped mask also erased the balloon outline,
  which is what made the fill look like a white block. The dilation is
  deliberately small: the desktop's 9 px dilation assumes glyph-tight masks, and
  a large dilation runs over the line.
- **Inpainting is the model, and only the model.** Since 1.58 there is no
  flat-fill decision left to make: the mask's components become 512 crops and
  each crop goes through the chosen inpainter. A page that comes out wrong is
  a mask problem or a model problem, and the log says which tiles ran.
- **LaMa runs through ONNX Runtime at 512.** `InpaintEngine` opens the
  downloaded `lama_512_int8.onnx` from `ModelLibrary.fileFor(...)` in
  `Lemon MTL/Models` directly with ORT (no copy), and feeds one
  `[1,4,512,512]` tensor: masked RGB in channels 0-2 (masked pixels zeroed)
  and the mask in channel 3. **The file is INT8 weight-only, not fp16 and not
  fp32:** 49.4 M of its 51.7 M parameters are stored uint8 and dequantised
  through 222 `DequantizeLinear` nodes, the other 2.3 M stay float32, and the
  tensor I/O is float32 — so the compute is float, the memory is a quarter of
  fp32 (59 MiB). MI-GAN, by contrast, is fp32 weights with uint8 I/O. The old
  `lama.tflite` was locked at 128x128 and `resizeInput` was refused, which is why
  every fill came out as a white smear. Do not reintroduce a smaller tile:
  512 is the resolution that makes screentone continue instead of turning white.
  Region crops are square, `max(512, region)`, pasted back only where the mask is
  set.
- **A row's action acts on the ticks only when that row itself is ticked.** There is no separate batch button, and there must not be one: each list keeps its single row control/menu, and the two modes are decided by whether the row itself is ticked (1.435). A ticked row acts on all ticked items and asks first for multi-item deletion/archiving through `ui/components/DeleteSelectedDialog`; an unticked row acts on itself alone even when other rows are ticked. This applies to projects, pages, archived projects, profiles, custom fonts and text layers; Rename (and project Duplicate) stays the row's own. The note always says whether Undo brings the deletion back, because one of the five does not. The RunBar trash beside Run remains a separate control acting on the canvas selection, not on layer ticks. See the per-list details below. **A list action waits only for a job on its own target** (1.536, 1.540): `vm.blockLocked(action, keys, exceptIds)` refuses rename, archive, move to the Recycle bin and move to a group only when a RUNNING/QUEUED activity row holds one of the target's keys (`project:<id>`, `group:<name>`, `profile:<name>` or `folder:<path>`), with the notice *A process is still running on <target>. Wait for it to finish before <action>.* A folder must not move under a run, an export or an import that is reading or writing it, while unrelated projects and groups stay usable. `deleteProject`/`archiveProject` pass their **own** project's session id as `exceptIds` - they stop that run themselves as part of the move - and the check runs **before** that stop, so an action that is going to be refused never ends a run first. Group actions lock the group name plus every child project id; `blockAnyActivity`/`blockActiveRuns` no longer exist. Group duplicate and project duplicate post their own `ActivityEntry` with progress, so a several-second copy reads as a job instead of a silent gap.
  - projects - *Delete*, *Archive*, *Set as translated*, *Find & replace* act on the ticks when the row is ticked, otherwise on that row alone; `Delete` and `Archive` ask first. `deleteProjects` stops each session then moves folders to `Trash/`; `archiveProjects` moves to `Archived/`; `setProjectsTranslated` uses the targets' own state. Rename, Duplicate and Find & replace are covered in the project list section above. Do not add a "Delete selected" row under Export/Run: one was tried in 1.50 and it was not what the delete button was supposed to mean. The one exception is the trash the RunBar carries beside Run (1.68): it acts on the canvas *selection*, not the layer ticks. With a selection it is the red trash: a quick tap deletes the boxes, and a **400 ms hold** also clears the cleanup areas and mask under them (1.200, 1.342, 1.390). **With nothing selected it is the broom** (`Tool.BROOM`, 1.390): tap to enter, tap again or Back leaves; a tap deletes a box alone, a **200 ms hold** also clears its cleanup and mask (1.415). The Gestures card lists both holds; Broom mode keeps text visible and pans on empty canvas.
  - pages - *Delete page* / *Move up* / *Move down* / *Move…* / *Dismiss error* / `Reviewed` act on the ticks when the tapped page is ticked, otherwise on that page alone. `deletePages` is one `mutateProject`, so Undo restores pages and text. `setPagesReviewed` marks or clears `Page.reviewed` in one undo step; a reviewed page shows a `Reviewed` line on its row.
  - text boxes - the row trash deletes the ticked boxes when that row is ticked, otherwise only that box; more than one asks first. The list header's trash keeps its older job (ticked boxes if any, otherwise every box on the page) and asks first. Labels are `<project> / <page> / <text>` via `domain/textBoxLabel`.
  - profiles and fonts - a ticked row's trash acts on the ticked set after `DeleteSelectedDialog`; an unticked row acts on its own profile/font. The font star is the same: ticked row sets the ticked set to the inverse of their state, unticked row toggles itself. Deleting the active profile leaves Settings on `None` (1.574); deleted profiles and projects go to their own Recycle bins.
- **Deleting a text box leaves that area alone.** The page mask is built once by
  detection and outlives the boxes it was built from, so a page-level inpaint
  used to repaint a box the user had just deleted (ten boxes, two deleted, ten
  filled). `Pipeline.inpaintPage` sets `keepInsideBoxes` and `InpaintEngine`
  trims the mask with `domain/MaskTrim.keepInside` - every cell no frame
  claims, grown by `MASK_BOX_PAD` (4 px) so the mask's own dilation is not
  clipped off, is dropped before any fill runs. The frames are
  `domain/maskFrames(page)`: each layer's current box **and** the box its mask
  was built from (`TextLayer.maskBox`, 1.226), so a crop that shrinks the box
  does not strand the source ink outside it. Since 1.425 detection stamps the
  tight detector box in `maskBox` before the visible box is resized to its
  balloon; masking and box-scope masking read `detectionBox` and preserve that
  hidden box instead of replacing it with the visible balloon box, and the
  `.khr` import sets it to the imported box. A crop or slider Apply leaves it
  alone; a deleted layer takes its frame with it. Scenes from before 1.226 have
  none and fall back to the current box. The brush paths (`removeRegion`) pass
  their own mask and leave the flag false, and a page with no boxes drops the
  whole mask, which is what "leave the page alone" means. The log line says how
  many cells went (`inpaint: N mask cell(s) dropped, M box(es) left`), and
  `MaskTrimTest` and `MaskFramesTest` hold the rule on the JVM.
- **A deleted text box takes its cleanup with it, on a hold** (1.200). The trim
  after translation shrinks a box away from the area the fill painted, so the
  area is remembered on the layer: `TextLayer.cleanupBoxes` holds every box a
  fill covered, stamped by `Pipeline.inpaintPage` (the whole page) and
  `inpaintLayers` (the targeted boxes) through `withCleanupBoxes`, and carried
  into the scene by `StageMerge.layout` (which otherwise copies only box,
  autoFrame and typography). A tap on the RunBar trash is still a plain delete;
  a 400 ms hold calls `vm.deleteLayers(ids, withCleanup = true)` (and Broom mode's
  200 ms hold calls the same for one box), which takes
  `domain/CleanupAreas.forLayers`, grows every box by `CleanupAreas.PAD` (6 px,
  the fill's own trim), and appends them to `Page.cleanupCleared` in the same
  undo step. **The overlay image is never rewritten** (1.206): it is one
  page-sized PNG, and clearing a rectangle used to decode and re-encode the
  whole page (two 144 MB bitmaps on a 6000 x 6000 page, an OOM). `PageRenderer`
  clips those rectangles out of the overlay it draws, which covers the canvas,
  every image export and the `.khr` background, so the stored file stays as it
  is and the delete is instant. A stroke or a box-scope fill writes a **new**
  overlay from the old one (`StrokePainter`, `Pipeline.compositeOverlay`), so it
  must call `data/CleanupOverlay.erase` on the copy and reset the list first;
  a page-wide fill (`replaceOverlay`), detection and `removeCleanup` reset it
  too. The list is part of the page, so undo restores the fill with the boxes.
  A layer filled by the remove brush has no boxes and is untouched; a scene from
  before 1.200 has none until its next fill. The same field is the stored source
  frame the crop debt asks for, if the mask trim is ever moved onto it.
  **The mask goes with them too** (1.342). The stored mask is a file, not a
  rectangle list, so the same hold also clears the mask under the deleted
  boxes: `MaskPainter.erase` paints their current and `maskBox` frames (plus
  the cleanup areas) black in a copy of the page's mask and writes it under a
  fresh name, and the delete, the cleanup rectangles and the new `maskFile` are
  one `mutatePage`, so Undo restores the boxes, the fill and the old mask
  together. The erase runs on IO, so a held delete on a masked page waits for
  the mask write; a page with no mask skips it, and a plain tap still leaves
  the mask alone. Only the mask is rewritten - the overlay stays as it is.
- **A text box without an instance mask uses ink.** `TextMask.ink` (and
  `stampBoxInk` for balloon text inside `build`) picks the strokes inside a box:
  the local background is the box border, or for a detected box the ring just
  outside it (a detected box hugs its lettering, so its own border is ink and
  would invert the test); cells whose 3x3 luma differs by more than 32 are ink;
  components under 10 cells / span 3 are screentone dots and are dropped.
  **No "long thin = a drawn line" test.** Until 1.52 a component whose span was
  2.5x its short side and at least 40 cells was dropped as an arrow shaft or a
  panel rule. A column of vertical lettering is exactly that shape once the 3x3
  average merges its glyphs, so the test threw text away: on 11.jpg's balloon it
  dropped two whole columns (13x51 and 14x64 cells) and a run of hand lettering
  (85x13), and the page came out half erased whichever inpainter ran. Drawn
  lines are kept out by `withoutThinLines` at page resolution instead, which
  measures what a line is: dark, 64 px long along an axis and at most 4 px
  across. The trade is recorded: a diagonal arrow inside a box now reaches the
  model instead of being kept.
  Both pages were measured before and after, and every area that changed is
  lettering that now comes out.
  A box whose ink fills more than `INK_MAX_FRACTION` (70 %) of itself is a
  blank patch of tone and falls back to the instance block; the limit was 50 %
  and 踏む's two dense elements (glyphs plus arrow) tripped it, which painted a
  white rectangle over the dotted tone. What remains is dilated by two half-scale
  pixels. `ink` takes one angle per box and
  `stampRotatedBoxInk` does the same test with the sample turned into the box's
  frame, so a rotated custom box is masked where its glyphs are. A box with no
  strokes returns null and the caller leaves the page alone — masking the whole
  box was the white rectangle in the free-text report.
- **A box that straddles two backgrounds is not separated by finding a better
  background.** 18.jpg's inset label sits on screentone above and plain paper
  below; the ring median lands between the two and flags the paper as ink too
  (70.9 %). `stampBoxInk` makes a second attempt with a per-cell paper estimate
  (`localPaper`, the brightest luma within `INK_WINDOW` = 8 half-scale cells) —
  measured, it gives 70.7 %, so it is kept as a cheap second chance and **not**
  as the answer. The reason is the sample itself: at half page scale with a 3×3
  average, three lines of large lettering blur into a grey mush where nothing
  separates, and the box's ink genuinely is most of it. The answer is in the
  fill, not the mask (see the next bullet), and a box whose ink overflows
  `INK_MAX_FRACTION` still falls back to the instance block. The rotated path
  makes the same attempt and uses the same 2.5 long-thin ratio — the two must
  always agree.
- **A dense box keeps the model's plane.** `stampBoxInk` answers with a verdict,
  not a boolean: stamped, no strokes of its own, or **indistinct** — the case
  where the ink test cannot separate the lettering at all (anchored on 70.9 % of
  the box). An indistinct box keeps the model's glyph plane, and the thin-line
  pass still removes a frame the box sits on. A whole-box rectangle was tried
  for the smart fill, which is gone: a solid block hands the network a
  rectangle to invent, and a mostly-masked patch comes back as mush.
- **A drawn line is never masked.** Dilation can bridge lettering into a panel
  border or an inset frame the text touches, and the fill then paints that
  segment out (the right-hand inset of 18.jpg lost its top border where the
  label sat on it). `withoutThinLines` runs after the dilation, at **page
  resolution** — a frame is 3-4 px thick where a glyph stroke is 6-10, and at
  half scale the two overlap — and clears mask cells whose page pixel is dark
  (`LINE_LUMA` 160) in a run of at least `LINE_RUN` along one axis and at most
  `LINE_THICK` (4 px) across the other. **`LINE_RUN` is 64, not 24:** at 24 a
  kanji stroke is as long as the run it looks for, so the filter punched glyph
  strokes out of the mask and left the lettering behind (501 cells cleared on
  18.jpg at 24; only the frame segments at 64). Any future shortening of that
  run must be measured on a page of small text first.
- **Only the text mask is inpainted by default.** The page mask is the union of
  the text instance masks (balloon text reduced to its ink), so a bubble's white
  interior stays as context for LaMa. That context is what makes the fill come
  back white instead of hatching.
- **Forced text style.** `SettingsState.textDefaults` is the single source: the
  canvas and `ExportManager` both use it. `enabled` forces the face (`font`,
  default CC Wild Words Lower), colour and border; `withDefaults` is applied only
  where *new* text is made (`Pipeline.detect`, `vm.addTextLayer`), never to an
  existing layer. `minFontSize` is the value the Settings → Fonts action applies
  once (0 = the engine's 9 px); it is no longer a floor in the renderer. The
  default is 20 px for an install that has never set it; an explicit Auto (0) or
  another size is kept. Since
  1.93 a layer has
  its own `Typography.sizeOverride`, serialized as `minSize`: 0 means auto-fit,
  above 0 it is the exact size the layer is drawn at, and the size control also
  resizes the frame to fit it. The global `minFontSize` is **no longer a
  render-time floor**: the renderer uses only the engine's 9 px.
  `TextFit.applyMinimumOnce` (after OCR and translation) grows the **frame** of
  an auto-fit box whose text would draw below it - past the page if needed -
  and stores no size, so the text still auto-fits and can be reduced afterwards.
  It skips a box with `minApplied`; the size control, a manual resize, and the
  project-wide *Apply minimum font size* set that flag, so a run never re-raises
  a size the user chose. A crop's `sizeOverride` is not such a choice: when it
  is below the minimum and `minApplied` is false, `applyMinimumOnce` clears it
  and grows the frame, which is what makes a **translation-only run** enforce the
  minimum on boxes that were already cropped. The Apply action itself grows
  frames and marks every box it considered.
  **No frame is clamped to the page.** `TextFit.boxForSize`, `ensureExactBoxes`,
  the size control and a grip resize all grow a box about its centre and leave
  it outside the page; `BoxMath.clamp` is gone, so touching a box the
  translation or the minimum pushed past the edge cannot snap it back inside. A
  box that needs the room extends beyond the image rather than clipping its
  text.
  **Exact sizes never overflow:** `TextFit.ensureExactBoxes` grows a box after a
  longer translation, a wider face or a rotation, so a fixed size is always
  fitted. A manual resize is the opposite rule: it clears the exact size and
  auto-fits, because resizing the box must change the font. The
  Properties/selection-bar control writes the exact
  size with `autoFit = true`; a legacy fixed layer (`autoFit = false`) keeps its
  `size` until edited (and is also grown to fit), and 0 returns it to auto.
- **Translation providers.** `ai/Provider.kt` lists the shipped services and
  `ai/Providers.kt` the ids beyond them; `Translation.create` builds
  `GeminiTranslator` (native API), `ChatTranslator` (every OpenAI-compatible
  endpoint: OpenAI, DeepSeek, OpenRouter, Groq, Mistral, xAI, Together,
  OpenCode Go, OpenKodo, Vercel AI Gateway, and every custom one) or
  `DeepLTranslator`. **The app default is DeepSeek** (`Provider.DEFAULT =
  DEEPSEEK`, model `deepseek-flash`, 1.555); a fresh install and an unknown
  provider id resolve to it, while existing saved choices stay as they are
  (stored old model values are not migrated; 1.559).
  Shipped defaults (1.555): Gemini `gemini-3.5-flash-lite` (unchanged), OpenAI
  `gpt-6-luna`, DeepSeek `deepseek-flash`, OpenRouter
  `deepseek/deepseek-v4.1-flash-1214`, Groq `openai/gpt-oss-120b`, Mistral
  `mistral-5-nano`, xAI `grok-4.7`, Together
  `deepseek-ai/DeepSeek-V4.1-Flash-1214`, OpenCode Go `deepseek-v4.1-flash`,
  OpenKodo `deepseek-v4.1-flash-1214` (`https://api.openkodo.ai/v1`,
  `ok_live_…`) and Vercel AI Gateway `deepseek/deepseek-v4.1-flash-1214`
  (`https://ai-gateway.vercel.sh/v1`, `vck_…`).
  **About's top card introduces the app** (1.478): title `Lemon MTL for Android`,
  subtitle `Manga translation tools.` (version only in This install), then an
  intro calling Lemon MTL a fully local manga translator for Android based on
  Koharu (koharu.rs) with Koharu project (`.khr`) import/export, an **On-device**
  paragraph for detection/bubble detection/OCR/inpainting, a **Models** paragraph
  (none built in; first run downloads the selected model, ~37 MB defaults =
  10/11/7/9 MB; translation uses **Settings → Provider**), and the Apache-2.0
  licence line with `THIRD_PARTY_LICENSES.md`, using the same `LemonType.small`
  body size as the paragraphs above (1.478, 1.479). "Fork of Koharu" wording is gone
  across the app and docs (1.478).
  **About's Translation service card names `finnuen/TranslateServer`** as the
  local translator (1.421): the old BigMoeOnEdge and fumetodev model references
  are gone, the text keeps the local endpoint URL and empty-key guidance, and
  `Download Translate Server` opens `https://github.com/finnuen/TranslateServer`.
  The local row's display name is **Translate Server** with a space (1.477).
  **The card also explains the CSV method** (1.475): run stages 1-4, export
  **OCR texts** as `.csv`, translate with a chatbot, download and import the
  returned `.csv`, with a `Download QuickCSV` button opening
  `https://github.com/finnuen/QuickCSV`.
  **Recommended workflow sits above Translation service** (1.476): it tells the
  user to run stages 1-4 on the whole project or ticked projects in the
  background, then choose one of the three methods below. `Translation service`
  lists **Free chatbot via CSV — best quality** (export **OCR texts** as
  `.csv`, chatbot, import back), **Provider API
  key — most convenient** (free Gemini key or another provider in
  **Settings → Provider**), and **Local translation — private** (TranslateServer,
  displayed as **Translate Server** since 1.477, on this phone/network as a **Local
  endpoint**; lowest quality, good privacy),
  then the proofread/instruction-profile reminder, with a
  `Download Translate Server` button.
  **Custom endpoints are a list, not a constant** (1.68). Each is
  `custom-<n>` from a counter that never goes back (deleting #2 must not name
  the next one #2), with a name in the `custom_endpoints` JSON pref; its key,
  model, list, base URL, favourites and reasoning live under that id like any
  other provider's, so nothing else in the app had to change. `Provider.from`
  answers the default provider (DeepSeek) for an id it does not know, so
  anything that needs the wire format asks `Providers.kindOf` /
  `Providers.isCustom` instead - and `Translation.create` takes the *id*, not
  the enum.
  **The picker is a window** (`ui/settings/ProviderPicker.kt`), the font picker's pattern: `[Provider fallback]`, then `[+ Custom endpoint]` and `[+ Local endpoint]` side by side, then *Favourites* (either kind), *Custom endpoints*, *Local endpoints*, *Presets*; every group is sorted A to Z by label (1.556), and the run sheet's provider drop-down follows the same order. It is single-select (1.454, fallback kept 1.455): tapping a provider checks it, closes the window and uses it while keeping the saved fallback sequence and its on/off state as they are (`vm.selectProvider`; tapping the current provider is a no-op). The two-line hint says tapping changes the main provider and the fallback sequence stays as it is. Custom rows carry rename and delete, presets only the star; `fav_providers` holds the ids, custom ones included. Deleting drops the id's key, model, list, base, favourites and reasoning (`SettingsRepository.forgetProvider`); if the primary custom endpoint goes, the first fallback is promoted (and removed from the fallback rows), otherwise the default provider (DeepSeek) is used. The old single `custom` id is migrated to `custom-1` on first launch and is still a legal id, so a build that has not migrated cannot lose the setup.
  **Fallback is its own window** (`ProviderFallbackDialog.kt`, `ProviderAddDialog.kt`, `ProviderConfigDialog.kt`, 1.454; per-entry models 1.457). The fallback window numbers saved `ProviderFallback(providerId, model)` entries tried **after** the primary (`SettingsState.fallbackEntries`), each row showing `Label · model` when a model is set; the same provider may appear again with a different model (Gemini 3.5 main, then Gemini 3.1 fallback). With `[Add provider]`, `[Enable fallback]` / `[Disable fallback]` on the left and `[Close]` on the right (`Disable fallback` uses `colors.destructive` like `Empty bin`; `Enable fallback` uses the primary colour), a row's tap opens the config window for that entry (its setup model starts from the entry's model, key/base/models from the provider), its trash removes the entry, and holding/dragging reorders entries (fixed 44 dp slots, update on release). `[Add provider]` lists every provider (favourites first, custom, local, presets), including the main provider and ones already in fallback, because the config window is what picks the new entry's model; picking any opens `ProviderConfigDialog` with API key, Base URL for custom/local endpoints, a `Search models` field below the key/base fields, and a live `/models` list fetched on a 700 ms debounce (`vm.fetchProviderModels`); models already used by the main provider or another fallback for that provider are delisted (the row being edited keeps its own model selectable; an initial prefilled model that is taken starts blank, `Use "<typed>"` is refused for a taken model, and an all-taken fetched list says so); the list filters by the search text, offers `Use "<typed>"` for a model absent from the list, sorts favourite models first with star toggles (`vm.toggleFavoriteModelFor`), scrolls the shared max-height list, `[Select]` saves shared key/base/model-list (updating the provider's stored model only when it is not the main provider), adds a fallback entry with the chosen model (or replaces an edited entry's model via `vm.updateFallbackProvider`); `[Cancel]` and Back follow the rule below. **Cancel vs Back (1.459):** in the Add provider flow both `ProviderAddDialog`'s Cancel and the new-entry `ProviderConfigDialog`'s Cancel close every provider modal back to Settings; the AlertDialog `onDismissRequest` (system Back/swipe or scrim tap) still steps back one window (`ProviderAddDialog` -> Provider fallback; add-config -> provider list). Editing an existing fallback row's Cancel/Back returns to the fallback window. Fallback on uses `primary + fallback entries` as the effective chain; fallback off saves the entries but resets the primary to the default provider (DeepSeek) with model `deepseek-flash`. `SettingsRepository` stores `provider_primary`, `provider_fallback_entries` (JSON of provider+model entries), `provider_fallbacks` and `provider_fallback_enabled`, migrates old id-only fallbacks with each provider's stored model, and keeps `provider_order` in sync as effective provider ids for older builds; `SettingsState.providerChain` is computed from `Providers.effectiveChain`. `Settings → Provider` shows the primary and a small fallback summary line with labels and models.
  **Fallback entries drive the run chain**: `Providers.effectiveChain` returns `ProviderCandidate(providerId, model?)`; the primary candidate has a null model so it reads `settings.model(providerId)`, while each fallback carries its own model. `Pipeline.providerCandidates()` filters by the candidate's model and `translatorFor(candidate)` builds one translator per candidate; `preferredCandidate` (not just a provider id) remembers which model answered across pages. The run sheet's `Provider` control still picks only the main provider; fallbacks live in the fallback window. **Changing the main provider or its model to a candidate already in the fallback list swaps their places** (1.540): primary Gemini 3.1 + fallback Gemini 3.5 becomes primary 3.5 + fallback 3.1 in the same slot, instead of duplicating 3.5. `Providers.swapPrimaryWithFallback` is the pure rule, called from `updateSettings`, `selectProvider` and `saveProviderConfiguration`; a new primary not in the fallback list leaves it alone.
  **A model can be typed** in the model window (`Use "<what you typed>"`),
  which is the only way to name a model on an endpoint whose `/models` is
  empty or unreachable.
  **A local endpoint is a custom endpoint with `local = true`** (1.101). The
  picker's `+ Local endpoint` creates it (`createCustomEndpoint(local = true)`),
  it is listed under *Local endpoints*, and a key is optional: a base URL is
  enough for `providersWithKey`. `ChatTranslator` streams it (`stream: true`,
  `data:` events read by `ai/ChatStream.kt`, which joins the deltas into the
  same JSON array a non-streaming reply carries) and reports the characters
  that have arrived through `Translator.translate`'s `onStream`, so the run
  strip counts *Receiving from <provider> (i/n) · N chars* instead of sitting
  still. It has **no total timeout** - the 10-minute read timeout is an
  inactivity limit between bytes - a timeout is not retried
  (`Pipeline.translatePages` sets `attempts = 1` for it), and Stop cancels it:
  the blocking socket read is closed by a watcher child suspended on
  `awaitCancellation`, whose `finally` disconnects the connection. A server
  that ignores `stream` and answers JSON is read as before. Do not give a local
  endpoint the retry policy or the 180 s read timeout of a remote one.
  **Its certificate can be left unchecked** (1.251): `insecure_ssl_<id>` is a
  per-endpoint flag, off by default and offered only for an `https://` local
  endpoint. `Translation.create` passes it to `ChatTranslator`, whose `prepare`
  installs an all-accepting `SSLSocketFactory` and `HostnameVerifier` only when
  the flag is on and the connection is HTTPS. It never reaches a shipped
  provider or the update and model/font download clients, and the toggle says
  the risk and tells a user who does not know what it is to leave it off.
  **The run sheet picks the provider too** (1.76, 1.435, reshaped 1.436/1.437, single-select 1.454): the shared `Provider` field is a drop-down menu styled like a stage model drop-up, not a modal picker: it lists the usable providers, checks the main provider and taps another to use it (`vm.selectProvider`, keeping fallback as it is and closing the menu); its width is measured from the longest provider name with matching 50 dp left/right margins (capped to the window), not fixed at 240 dp, and the menu opens from the field's left edge (`DropUpStartOrDownPosition`, 1.446). `Provider model` edits the primary provider's model (fallback providers keep their own models via the fallback window). The same `ProviderAndModelFields` composable is used by the project sheet and by the project-list batch sheet (`forProjects = true`), opened by the project-list `Run...` button (three periods, 1.439). Validation (`translatorReadiness`) filters the effective provider chain and reports `Translator is not selected` when it is empty. DeepSeek is the default primary (1.555); `SettingsRepository.primaryProvider()` falls back to the legacy `provider_order`/`provider` value before migration and `Provider.DEFAULT.id` when none exists; a deliberately emptied legacy order persists as a blank primary. `Pipeline.translatePages` keeps a `preferredCandidate` (provider + model) for the run and moves to the next usable step in the effective chain when one fails after its retry policy, including a reply with the wrong number of segments (checked before accepting the answer); `resetProviderFailover()` runs at the start of each execution. The stage model pickers in the same sheet write Settings' `detector_model`/`mask_model`/`ocr_model`/`inpaint_model` (1.210), so the sheet and Settings → Pipeline are one choice. **The batch sheet carries per-stage Run too** (1.436): each `StageOption` in the project-list sheet gets an `onRun` that asks `Run <stage> on N projects?` and calls `vm.runProjects(selected, stagesOverride = setOf(stage))`; the primary button still runs the selected stages together.
  Every client implements `Translator` (`translate`/`listModels`/`test`).
  Keys, models, base URL and favourites are stored **per provider id**
  (`key_<id>`, `model_<id>`, `models_<id>`, `base_<id>`, `fav_models_<id>`;
  Gemini keeps the old `gemini_*` names so an existing key survives).
  `SettingsState.geminiKey`/`geminiModel`/`geminiModels` therefore mean "the
  primary provider's", and selection changes (`vm.selectProvider`,
  `setFallbackEnabled`, fallback add/remove/reorder, endpoint delete) reload
  them through `applyProviderState`. `saveProviderConfiguration` updates the
  primary fields in place when its endpoint's config modal saves; a fallback's
  saves stay in preferences until selected. `updateProviderModel = false` when
  configuring a fallback for the main provider keeps the main model intact while
  the entry stores its own model. It also carries the
  runtime instruction state over (the profile list, its trash and the pending
  copy line, 1.234): `readSettings` builds a fresh state from preferences and
  does not read those files, so without the copy a provider switch emptied them
  until the profiles window was opened. DeepL ignores the
  model, the prompt instructions and the page image. The page image is off by
  default (`sendPageImage` starts `false`); enabling it only affects Gemini.
  **The toggle is always shown** (1.344): `Providers.canSendImage(id)` is true
  only for Gemini's client, and elsewhere the row is dimmed and reads off, with
  a line saying that client does not send the image - a vision model behind an
  OpenAI-compatible endpoint still receives no page.
  `ChatTranslator` leaves out `temperature` for reasoning models (o1/o3/o4,
  GPT-5, DeepSeek reasoner): they reject anything but the default and every
  translation returned a 400 before. **OpenCode Go**
  (`https://opencode.ai/zen/go/v1`, default model `deepseek-v4.1-flash`) answers
  `missing_session_id` unless every
  request carries `x-opencode-session`; `ChatTranslator` sends a per-install
  UUID from `SettingsRepository.opencodeSession()` and a `LemonMTL/<version>`
  User-Agent when the base URL is on `opencode.ai`. Its free models
  (`hy4-flash-free`, `beam-free`, …) cost nothing, which is the default here;
  `/models` works with the same key, so the refresh button lists them. Custom
  endpoints may be plain HTTP on the
  LAN, which is why the manifest sets `usesCleartextTraffic`.
  **Keys are sanitised.** `String.cleanCredential()` drops control characters
  and trims, and is applied in `SettingsRepository.key`/`setKey`, in the
  Settings field, and when `ChatTranslator` normalises its base URL. A key
  pasted with a line break otherwise reaches the HTTP client as
  `Unexpected char 0x0d in header value` and the request is never sent.
- **Reasoning.** A per-provider preset (`reasoning_<id>`, default `off`) shown
  under Send the page image: Off, Low, Medium, High, Max. Off adds nothing to
  the request; the levels map to Gemini's `thinkingConfig` (budget on 2.5, level
  on 3), OpenAI-compatible `reasoning_effort`, or OpenRouter's
  `reasoning.effort`. No provider lists its allowed levels through an endpoint,
  so these are fixed presets; a model that does not support them will reject
  the request. DeepL hides the row.
- **Completion chime.** `service/CompletionSound.kt` plays the chosen system
  sound through `MediaPlayer` at `SettingsState.notificationVolume`;
  `LemonViewModel.playCompletion()` is called on a successful run, page inpaint,
  export and update download, never on a successful import. **The manual remove
  brush is deliberately silent** (1.364): it is used to patch a page over and
  over, and a chime and a notification per patch were noise; its progress is the
  activity row. The progress channel is `IMPORTANCE_LOW` and silent
  on purpose: the chime is the signal, for a finish and for a failure alike,
  so do not add a sound to the notification as well. `playCompletion` also
  posts a silent notification
  (ID 42) when `AppVisibility.visible` is false, so a background finish is
  visible even with the chime muted; `MainActivity` sets that flag in
  `onStart`/`onStop`. **A short foreground finish stays quiet** (1.424):
  `domain/CompletionChime` skips the chime only when the app is visible, the
  job succeeded and its elapsed time since the activity entry's `startedAt` is
  at most 5,000 ms; a background finish always chimes, a longer finish chimes
  as before, and every failure chimes. **Every failure chimes, and run/page
  failures notify when the app is away** (1.207, chime since 1.208, all failure
  paths 1.424): `notifyFailure` plays the chosen completion chime on every
  failure - a run out of reach is exactly the case that needs a sound - and
  posts "Processing failed: <reason>" for a failed run (`finishSession`) and a
  page job's inpainting failure, only while the app is not visible. Import
  failures, model-download failures, font-download failures, export failures,
  update-download failures and a run paused by failed pages call `playChime()`
  directly (or `playCompletion(..., failed = true)`) without adding a new
  notice. The notice itself is silent and shares the finished channel
  and ID; the text says which happened, the chime only says to look.
- **Theme and launch colours.** Palettes live in `ui/theme/Theme.kt`; the
  default palette is **ocean** (`SettingsRepository.palette`, `SettingsState`),
  and an install that already saved a palette keeps it. Lemon's
  light `primary` is deliberately a dark amber (`#A05F00`) so small text on
  white has contrast - do not brighten it back to `#E0A800`. Launch colours are
  in `values/themes.xml` and `values-night/themes.xml`; an in-app light/dark
  choice opposite to the system can still flash the system launch colour,
  which is why the window is neutral rather than pure black/white.
  **The light canvas is a 15 % wash of the palette's `primary` over white**
  (`canvas = Color(primary).copy(alpha = 0.15f).compositeOver(Color.White)`), not
  white: a white page on a white canvas has no visible edge, and a fixed grey
  looked unrelated to the theme. Dark mode keeps a black canvas.
- **Colour picker.** `ColorRow` shows the two fixed defaults (`ColorHistory.DEFAULTS`
  — black and white) then `ColorHistory.recent()`, up to six custom colours,
  newest first. **One palette is shared** by text fill, outline and the brush —
  the user asked for that — so `ColorHistory.remember` writes the list to all
  three preference keys (`recent_colors_fill` / `_stroke` / `_brush`); `attach`
  merges them on the first launch after the change. There is no `role`
  parameter on `ColorRow` any more; do not reintroduce per-row lists. The alpha
  is kept (a half-transparent colour is its own swatch), while black, white and
  fully transparent are skipped. Applying a colour calls `vm.updateTypography`
  and records one undo entry. `ColorPickerDialog` is the saturation/value
  square, hue bar, **opacity slider**, hex and presets; the Transparent row was
  removed on request - 0 % opacity is how a fill or outline is hidden.
  `PageRenderer` multiplies a layer's opacity by the colour's alpha - setting
  `Paint.alpha` to the layer opacity alone turns a transparent fill opaque
  black.
- **Brush strip and eyedropper.** `BrushBar` is one row: size for Brush, Eraser
  and Remove; the eraser and remove also carry *Opacity* with two sliding value
  boxes, *Cleanup* and *Mask*, one level each per tool (1.347), each filled to
  its percentage (1.348); the compact
  `ColorRow` for Brush and the Picker — Eraser and
  Remove do not read `brushColor`, so they get no swatches. **Each of the three
  keeps its own size** (1.343): `brush_size`, `eraser_size` and `remove_size`,
  the last two seeded from `brush_size` on the first launch of this build, so
  changing one does not move the others. `SettingsState.brushSizeFor(tool)` is
  what the bar, the cursor and the loupe read; the VM writes the field for the
  tool in hand. The Picker holds
  the finger down and `CanvasInteraction.pickAt` drives `drawLoupe` (5x disc,
  crosshair, colour swatch) over the canvas; the release samples
  `composite.sample(viewport.toPage(last))`, and `vm.setBrushColor` remembers
  the colour in the shared palette. **Brush, eraser and remove get the same
  loupe**, drawn by `drawBrushLoupe`: a magnified disc **above the finger** (the
  eyedropper's geometry, `BRUSH_LOUPE_GAP` = 88 px of clear space), and inside it
  **the brush** at the loupe's magnification instead of a crosshair, so the ring
  is where the brush will land. The true footprint stays on the canvas under the
  finger via `drawBrushCursor`. The glass is a **fixed** radius
  (`BRUSH_LOUPE_RADIUS` 62 dp, capped at 45 % of a tiny view) and the brush is
  always a quarter of it (`BRUSH_LOUPE_INNER`): the magnification follows the
  brush, so a 16 px brush is enlarged and a 160 px one is shown below 100 %
  instead of turning the disc into a huge one. The disc clamps at the top edge
  instead of falling below the finger (1.359/1.360). **The sample window is never
  clamped.** The disc shows the page pixels around the finger and leaves the
  canvas colour where the page is not, so at a page edge the page simply stops
  inside the glass and the background shows beyond it; the brush ring stays dead
  centre under the finger instead of the artwork sliding out from beneath it. The
  eyedropper's loupe (`drawLoupe`) follows the same rule through
  `drawWindow`, which is also what keeps its crosshair on the pixel the release
  reads; it magnifies 5x (1.356). Do not reintroduce a clamped source
  rectangle: it looked like the page
  moving under a fixed ring. **The Text tool reuses this loupe for its drafting
  finger** (1.354), at 1x (1.358) with `FilterQuality.Low`, so the glass matches
  the canvas rather than the brush's crisp nearest-neighbour sampling, and with
  no sample swatch: the crosshair is
  the corner being placed, and `draft` draws the box's dashed edge and fill in
  the glass (1.355). **The glass may cover the run bar and the title bar**
  (1.360): the page and its chrome are clipped with an explicit `clipRect`, and
  `CanvasLoupeOverlay` draws the glasses in a later layer, so a disc near the top
  of the canvas paints over both 44 dp bars and stops under the notification bar
  (`topInset`, the bars' height) instead of flipping below the finger;
  `drawBrushLoupe` clamps the same way. **The glasses sit above the in-app
  activity strip too** (1.364): `CanvasLoupeOverlay` is a sibling after
  `ProcessingStrip` in the canvas box and shares the `CanvasInteraction`,
  `CanvasComposite` and viewport that `EditorScreen` creates, so a disc near the
  top covers the strip instead of being painted under it. The size ring
  is a black under-stroke plus a
  white over-stroke, because a white-only ring vanished on paper and a
  colour-only one on black tone. The `+` at the end of the compact row opens the
  full colour box.
  **A stroke starts on the first move.** The pointer loop is keyed by the page,
  not the tool: keying it on `host.tool` restarted the detector when a brush was
  picked and dropped the first touch. Every move adds a dab (the only guard
  drops a point identical to the last), so there is no radius-sized dead zone.
  **The glass shows the stroke being made.** The disc samples `composite.image`,
  and the composite is repainted on release, so a line the eraser had already
  removed still showed in the loupe. `drawBrushLoupe` takes a `LiveStroke` (the
  pending boxes, the tool, the brush colour, the highlighter red, the artwork)
  and draws it inside the clip at the disc's own pixels-per-page ratio: brush
  fills, remove paints the red highlighter, eraser draws the artwork back - the
  same three cases as the canvas preview, so the two cannot disagree. The
  remove trail is one union path at 50 % and has no per-dab outline (1.361);
  the outline drew a cluster of rings over the artwork.
- **Settings are mirrored to phone storage.** `data/SettingsMirror.kt` snapshots
  the whole preference map to `Lemon MTL/settings.json` — debounced after a change
  and once at startup — so an uninstall does not take the theme, favourites,
  colour history, fonts or provider choice. Two things are deliberately absent:
  every API key (`gemini_key`, `key_*`, `*_key`) and `export_tree_uri`, whose
  persisted grant dies with the uninstall. On launch, and on the storage grant,
  it fills in only keys this install lacks — never overwriting a preference —
  then `LemonViewModel.restoreSettings()` reloads the UI state. A new
  preference needs no extra code: being in the map is enough. Never store a
  credential in preferences, because the file is on shared storage; a `base_*`
  URL has `user:pass@` stripped before it is written. `SettingsMirror.close()`
  unregisters the listener and shuts the writer down from `onCleared`.
  **A grant reloads the instructions after the restored settings** (1.233):
  `restoreSettings` applies `loadInstructions` after `readSettings`, so the
  editor, the profile list and the pending copy come from the files, not from
  the stored preference text; an external edit is not replaced by saving the
  older preference. The resume's `reloadInstructions` applies the same state
  and now also compares the pending list.
  **The guidance file is read when it appears, on a provider switch and before
  a run** (1.235): `InstructionsEditor` calls `reloadInstructions` from
  `LaunchedEffect(Unit)`, `setProvider` calls it after rebuilding the state, and
  `runWith`/`runProjects` call `refreshGuidanceForRun` before the plan captures
  its text. `settleInstructionWrites` joins the 300 ms typing write and a
  chapter's own profile write first, and every guidance write goes through one
  fair mutex (`instructionWrites`), so the read cannot bring back the previous
  text. `loadInstructions` reports whether any profile's text moved, and
  `SettingsState.instructionRevision` is bumped so a sheet showing a chapter's
  own profile redraws: `profileTexts` is a plain map, not Compose state. A
  reload never replaces a draft the user is typing. A run captures the project
  id before the read and refuses if the open chapter changed.
- **A settings change writes only what changed.** `updateSettings` compares the
  new state with the previous one and sets just the keys that differ; a field
  that updates per keystroke used to rewrite every preference. The instructions
  profile file is written 300 ms after typing stops (`writeInstructionsNow`
  flushes it in `shutdown`/`onCleared`), and a settings change never pushes an
  undo snapshot: typing in the instructions field would otherwise fill the undo
  stack with the project.
- **Nothing in Settings is a draft to discard.** The instructions save
  themselves, and the API key saves when its field loses focus, when the tab or
  provider changes, and when Settings is left (the back arrow or system Back
  calls `saveKey()` first). So there is no *Save key*, no *Unsaved changes*
  dialog, and the screen still owns Back while it is open (`LemonApp` disables
  its own handler). An instructions profile switch writes the draft into the
  active profile first, and a provider switch saves the key into the provider it
  was typed for. Everything else in Settings is written as it changes.
- **The API key is a small vault, shared by Settings and Add provider (`ApiKeyField.kt`, 1.457).**
  The Settings provider card and `ProviderConfigDialog` both use `ApiKeyField`,
  which is a `LemonTextField` carrying the key's value and a
  `PasteClearActions` pair inside its right edge (paste, divider, X).
  **Focused**, the key is entirely visible and editable (plain Text keyboard
  type, no `PasswordVisualTransformation`), and Paste/Select all stay in its
  selection menu. **Copy and Cut are filtered out of Compose 1.9's new context
  menu** with `Modifier.filterTextContextMenuComponents` removing
  `TextContextMenuKeys.CopyKey` and `CutKey`; the legacy `NoCopyToolbar` still
  covers the old menu, but on its own it no longer reaches the menu that is
  actually shown (an audit cut the key out of the field with it). **Unfocused
  with a key**,
  it locks: the field's `value` becomes `keyIndicator(key)` — a known provider
  prefix stays whole (`sk-proj-`, `sk-or-v1-`, `sk-ant-`, `gsk_`, `oc_sk_`,
  `ok_live_`, `vck_`, `AIza`, and similar, matched from a fixed list so
  body hyphens never become part of it), followed by four characters, `...`,
  and the last four; without a known prefix it is the first four, `...`, and
  the last four; bullets when the key is too short to show both ends; a prefix
  keeps at least four hidden characters or falls back to the unprefixed form
  (1.553, 1.554) —
  and `enabled = false` makes it dimmed and untappable. A long press on the locked
  field or the paste button reads the clipboard, puts it in the draft and
  focuses the field, which makes the whole key visible; X asks for confirmation
  (`Clear API key?` / `Clear base URL?` in `PasteClearActions`) before clearing
  the draft and stored value. An empty field stays enabled, so a key can be typed the first
  time. The "locked display" is the field's value, not a second widget, which
  is what keeps the box and trailing buttons identical to Base URL.
  **The locked field is disabled, so its touches are caught by a transparent
  strip** over the text area (it stops 72 dp short of the trailing pair, which
  stays tappable): a tap does nothing, a long press pastes. A disabled
  `BasicTextField` still runs its own selection gestures, and a long press
  straight on it crashed the selection toolbar
  (`ToolbarRequester is not initialized`); do not remove the strip.
  **The keyboard type is always plain Text, never Password** - a Password input
  type makes some devices treat the window as secure and blank screen mirroring
  or screenshots while the field is focused, which is why `MainActivity.onCreate`
  also clears `FLAG_SECURE`. `LemonTextField` gained its `enabled` flag for the
  dim/lock state; the decoration (paste/X) stays tappable on purpose. In the
  Settings provider card the field saves on focus loss (and 800 ms after a pause
  in typing), the screen's background `detectTapGestures` clears focus, and the
  tab, provider and Back paths call `saveKey()` directly. `ProviderConfigDialog`
  holds its own key draft and saves it on `Select` (or discards it on `Cancel`),
  so its API key is masked the same way while not editing.
- **Settings draws over the screen, it does not replace it.** `LemonApp` keeps
  the editor (or the project list) composed and draws `SettingsScreen` on top
  with `fillMaxSize`, so an open inline editor, its draft, the canvas zoom and
  the list's ticks all survive a trip to Settings.
- **File work reports instead of crashing.** Project create/delete/rename/list,
  the debounced save and the foreground-service start are wrapped: a failure
  becomes a banner (or a log line for the service) rather than an uncaught
  exception on a coroutine.
- **Update check and the update window.** `data/UpdateChecker.kt` asks
  `github.com/finnuen/LemonMTL/releases/latest` with redirects disabled, reads
  the tag from `Location` and compares the numbers. When a newer tag exists it
  makes one more request, to `releases?per_page=100`, and builds the window from
  every published release newer than the running build, newest first, capped at
  ten: a build two versions behind sees both release notes, each under a plain
  `# <version>` heading above its bullets (the window shows headings and bullets
  and skips the checksum and footer paragraphs), and a single missed release has
  no version heading. More
  than ten newer releases end with a bullet pointing at the release page. If the
  list request fails it falls back to `releases/latest` (one body); if that
  fails too, the update is still shown with the release page and the
  latest-download URL. `LemonViewModel` runs the
  check once at startup; *Settings → About → Check for update* runs it on
  demand. The answer is `ui/UpdatePrompt.kt`: each release-note bullet's
  headline and explanation, in a tall window that fits its content up to 88 %
  of the screen and scrolls past that, then four full-width actions. **Ignore this
  update** stores `ignored_update` (`SettingsRepository`) with that tag, so the
  next launch stays quiet until a newer release exists; a manual check still
  shows it. **Remind me later** closes the window for this launch only.
  **Download on GitHub** opens the release page. **Download and install now**
  fetches the APK into private storage `filesDir/Updates/LemonMTL_<version>.apk`
  (`UpdateDownloader.dir`), never beside the projects; `file_paths.xml` exposes
  `private_updates` for updates (logs keep their own paths). On launch,
  `cleanupForLaunch` removes the old public `Lemon MTL/Updates` folder (and the
  old cache path) and same-version/older/unknown files, keeping newer ones;
  after a successful check, `cleanupForCheck` keeps only the newest release's
  complete APK or resume part when it is newer than the running build. A failed
  check leaves any newer-than-current files in place. Removing the public folder
  is best-effort and silent without storage permission. The APK is private, so
  it cannot be installed or copied manually from a file manager. The file stays
  for the next launch and hands to Android's
  installer through the FileProvider (`ApkInstaller`). **The download is resumable and the file outlives a cancel.**
  A transfer writes `<name>.part`, asks for the missing bytes with `Range` on
  the next attempt, and only renames when the byte count matches the asset size
  from the release API; a cancelled installer, a dismissed window or a killed
  app therefore costs nothing, and the button reads *Update downloaded, install
  now* while `UpdateDownloader.complete` finds that file. The view model runs
  the transfer with the foreground service and a 5 %-step notification; a
  failure says *Download paused: … Tap again to resume.* and keeps the part.
  Installing from a background app is refused by Android and a dismissed
  update window means *later*, so the installer only opens while the window is
  still showing and `AppVisibility.visible`; otherwise the APK waits and a
  completion chime says it landed. A completed download deletes the APK of any
  older version.
  `REQUEST_INSTALL_PACKAGES` is
  declared; when the per-app unknown-sources toggle is off, the system page is
  opened and the window says why. The installer is the confirmation step — the
  app never replaces itself quietly — and a release-signed APK only installs
  over a release build, so a debug build sees the installer's signature error.
  A failure is silent on launch; a manual check reports "Could not check." or
  "Up to date." inline. `releases/latest` skips drafts and prereleases, and a
  repository with no releases redirects to `/releases`, which counts as current.
  It sends no version, identifier or usage ping. A redirect that is neither
  `/releases` nor `/releases/tag/…` (a login wall, a 404) is a failure, not
  "up to date".
- **The run log is written by one writer.** `persistRuns` hands a snapshot to a
  conflated channel; one coroutine writes them in order, so an older checkpoint
  can never land after a newer one, and `RunLog.write` writes a temp file and
  renames it (a kill mid-write cannot truncate `runs.json`). `shutdown` writes the
  pause record synchronously, because the writer dies with the scope.
- **A model file counts only at its exact size.** `ModelLibrary.fileFor` checks
  the length against the index, so a transfer cut off by a reboot is fetched
  again instead of failing inside the interpreter. `sweep()` deletes only folders
  named after a model (a folder somebody else put under `Models/` is left alone),
  and `migrateFrom` replaces a wrong-sized public copy with the private one
  instead of deleting the good source.
- **Settings mirror.** A pending change is flushed in `close()`, the write is
  atomic, and `opencode_session` is excluded with the credentials: a per-install
  identifier has no business surviving an uninstall.
- **A font file is only deleted inside a font folder.** `fonts.txt` lives on
  shared storage, so its entries are bare names (`SceneFiles.isSafe`) and
  `removeLocalFont` canonicalises the path and refuses anything outside
  `Lemon MTL/Fonts` or the private font folder.
- **Translators.** Gemini returns exactly what the model sent (no substituting
  the source for a missing line, which made a short answer look correct), DeepL
  refuses a target language it has no code for instead of guessing two letters
  (`Bengali` used to go out as `BE`, Belarusian), and the chat client disconnects
  its connection, treats `openai/o3-mini` as a reasoning model, and logs a model
  list it could not read instead of showing an empty one.
- **Imports are bounded.** A project archive's scene is clamped like a stored one
  (a page claiming 60,000 px would allocate gigabytes on open); every decoded
  image is sampled down to the page's own edge (`SceneFiles.sampleSize`), so a
  hostile JPEG cannot allocate more than the page; the page cache key includes
  the file's size and mtime; and a `.khr` tile layer reads each blob hash once
  and stops after 96 MB of unique bytes.
- **Toolchain pins.** Compose BOM 2025.09.01, activity 1.11.0, lifecycle
  2.9.4, documentfile 1.1.0, coroutines 1.10.2, serialization 1.9.0, LiteRT
  1.4.2 and ONNX Runtime 1.32.0. Do not bump Compose/activity/lifecycle on
  their own: the 2026 versions need AGP 9.1 and `compileSdk` 37.1. LiteRT 2.4
  is compiled with Kotlin 2.4 metadata (KGP 2.2 cannot read it), and 2.1.6 has
  a `litert`/`litert-api` namespace clash; 2.3.x only built with the AGP 9 /
  Kotlin 2.3 experiment. A newer LiteRT therefore means a whole-toolchain pass
  and a detection benchmark. ONNX Runtime **must stay 1.32+**: 1.20 is not
  16 KB page aligned, which Android 16 devices with 16 KB pages reject.
- **Persistence.** `SettingsRepository` is the only saved state. A new
  preference is a getter/setter there plus a field in `SettingsState`, or it
  resets on the next launch; `SettingsMirror` picks it up automatically. A new
  field must also be copied in `readSettings` and `updateSettings`.
- **Models stay uncompressed.** `androidResources.noCompress` lists `tflite`,
  `onnx`, `otf`, `ttf` so a weight or font embedded in a future build is not
  compressed; today no such file is an APK asset. The TFLite detection graph is
  memory-mapped from the downloaded file, ORT opens the downloaded LaMa/Hayai
  graph directly, and a font is read from its downloaded file.
- **Rendering.** The canvas draws a page-sized bitmap; `CanvasComposite` renders
  into the back buffer and `publish` swaps it on the main thread. The canvas is
  `clipToBounds()` so zoomed artwork cannot paint over the title bar. The
  source and cleanup bitmaps in `EditorScreen` are `remember(page.id)` state,
  not `produceState`: a new page starts at null, so the previous page's artwork
  or cleanup overlay can never be composited onto it while the new bitmap
  decodes.
- **Processing sheet.** Scope, five stages (each with Run; the four model
  stages show a `[▼ | Run]` split whose arrow lists that stage's downloaded
  models — the current one too — and switches the setting), *Run selected
  stages*, then the translation output, expanded on one scroll - no sub-pages.
  **The model list is a drop-up** (`DropUpPosition` and a `Popup` in
  `InferenceSheet`): the sheet sits at the bottom, and Compose's `DropdownMenu`
  flipped per row, so Masking — the second row, with room below it — opened
  downward while the rest opened upward. Do not go back to `DropdownMenu`
  here. The menu is as wide as its longest name plus its size (at least 240 dp
  and capped to the window), so a long model name is not cut off, and it is
  right-aligned to its arrow; every row
  shows the model's size before the tick, and its `background` colour plus a
  border keeps it distinct from the popover sheet. **Detection's drop-up also
  carries the bubble models** (1.225): a dimmed *Detector* label above the
  detectors, then a divider and a dimmed *Bubble detector* label, then *From
  the detector* plus the downloaded bubble models, each with its size and a
  tick, chosen through the same `bubble_model` setting Settings → Pipeline
  shows. Both labels are `DropdownMenuItem(enabled = false)` rows in the
  model-name style, not padded `Text`, so every row has the same height. The
  bubble pass is part of detection, not a stage, which is why it lives there.
  Above the primary button the
  project-list sheet says in blue that the run can be undone, but per
  project not all at once. **Pressing its primary
  button asks first** (1.333): *Run on N projects?* over the sheet, with *Run*
  and *Cancel*; Cancel leaves the sheet open, and only *Run* flushes, closes the
  sheet and calls `runProjects`. The single-project sheet has no such dialog —
  its run can be paused or resumed, and closing the project keeps it.
  Its content column
  is capped with `heightIn(max = 0.72 * window height)` because a modal sheet
  measures content unbounded; without the cap the Run button falls off the
  screen with no way to scroll to it. From the project list the same sheet is
  opened with `forProjects = true`: no Scope, no per-stage Run, and the primary
  button reads *Run selected stages on ticked projects* and calls
  `vm.runProjects(ticked)`; the ticked projects become one session's plans and
  run in order.
- **Vertical text.** CJK keeps upright glyphs in right-to-left columns; Latin in
  a vertical layer is rotated 90° in a transposed frame instead of stacking
  single letters. Column order starts at the right for `Align.START`, and
  `Align.END` starts a whole block's width in from the left edge.
- **Progress strip.** It is an overlay at the top of the canvas, not a row:
  showing it must not resize the canvas or shift the page. The glasses are drawn
  above it by `CanvasLoupeOverlay` (1.364), so a disc near the top covers the
  strip's rows instead of being painted under them. The project list
  shows the same entries differently: `ProcessingPanel` puts them in the pinned
  footer above *Close Lemon MTL* (1.258), capped at three rows, never above the
  project rows. Every job that adds an
  entry settles it in its `finally` (`vm.settleActivity`), so a cancelled job
  cannot leave a Running line behind; a *Done*/Stopped/Failed line removes
  itself 6 s later, and its X dismisses it at once. A run entry offers Pause
  (only when `pausable`) and Stop; an import or font download sets
  `stoppable = false`, so it shows no Stop it cannot honour. A run waiting for
  another's pause point has `ActivityState.QUEUED` and reads **In queue** in a
  lighter theme colour (the project row says **In queue** too), the same state
  the read-only editor banner shows when a queued project is opened.
  **Every action that ends in a result row shows progress while it runs** (1.534).
  `vm.startNote(title)` opens a RUNNING entry (`stoppable = false`, no Pause),
  `noteProgress(id, fraction)` / `noteFraction(id, done, total, inner)` report
  monotonic progress, and `finishNote(id, title, failed, undo)` turns the same
  row into the Done/Failed result with its six-second dismissal and optional
  `Undo` slot. `addNote` is now just start + finish and is kept for no-op notes
  only; a validation refusal opens no row. Repository operations take
  `onProgress: (Float) -> Unit = {}` and report real milestones (folder moved,
  files deleted/total, scene saved); batch loops map `(index + inner) / total`.
  `duplicateProject` / `duplicateGroup` use one row, not a progress row plus a
  second note. `finishActivity`'s dismissal timer expires `activityUndo` too.
  `Undo` is a compact clickable `Text`, never a Material `TextButton` (whose
  48 dp minimum touch target doubled the row's height, fixed in 1.535).
  **Folder locks are target-scoped** (1.536, extended 1.540).
  `ActivityEntry.locks` holds `project:<id>`, `group:<name>`,
  `profile:<name>` and `folder:<normalizedPath>` keys: runs lock every project
  in their plans, exports/page jobs/imports/Find & replace lock the projects
  or group they use (single and batch exports also lock the project folder
  paths), the tracked list operations that move or write project/group folders
  lock their targets, `restoreTrash`/`restoreArchived`/`forgetTrash`/
  `emptyTrash`/`adoptFolders`/`adoptFoldersToRoot`/`recoverFolders` publish
  `folder:` keys for their target folders, and download entries lock none.
  Since 1.544 `emptyTrash` also locks `Trash/Projects` itself (covering entries
  missing from the cached list), the guidance-trash actions (`restoreInstructionProfiles`,
  `forgetInstructionProfiles`, `emptyInstructionTrash`) lock
  `Trash/Instructions` as a folder (serializing them without relying on the
  trashed profile name), and `forgetInstructionProfiles` posts a tracked
  activity row too. Since 1.545 those lock keys use pure `trashRootPath()`/
  `instructionTrashRootPath()` paths (no main-thread filesystem IO),
  `folderLockKeysFor` normalizes `.`/`..` lexically without IO (symlink aliases
  are not resolved because app paths share one storage root),
  `folderLockDisplayName` names trash roots `Recycle bin` / `guidance Recycle
  bin`, and `restoreInstructionProfiles` no longer locks the trashed profile
  name. `domain/FolderLocks.kt` compares paths at a boundary,
  so a locked trashed/archived group folder covers its child project folders.
  `vm.blockLocked(action, keys, exceptIds)` refuses
  only when a RUNNING/QUEUED entry holds a matching key, naming the locked
  project, group, profile or folder; unrelated targets stay usable (run
  project A, move project B -> B moves at once). Delete/archive pass the target
  run's own session id in `exceptIds` because they stop that run before moving;
  group actions lock the group name plus every child project id. Paused and
  detached background-run projects are not locked here (detached ones are
  guarded per-project through `readOnlyProjects`/`blockReadOnly`, and
  `renameGroup`/`renameTargets` check read-only children since 1.539). The
  same check guards starting a run, export, page job, import or Find & replace
  on a locked project. `blockAnyActivity`/`blockActiveRuns` are gone.
  Runs and exports also publish `profile:<name>` locks for every live
  instruction profile they use (1.539); profile edits through the field or
  Settings' text field, Settings profile switching/creating, rename and delete
  refuse while one is locked (a paused job locks nothing; switching a project's
  profile reference from the sheet is allowed). Since 1.544
  `forgetInstructionProfiles` and `emptyInstructionTrash` lock only
  `Trash/Instructions`, not a live profile name, so a run using a same-named
  live profile no longer blocks emptying the guidance bin; 1.545 also removed
  the profile-name lock from `restoreInstructionProfiles`.
  **A batch run names the project it is working on** (1.536): `execute()` sets
  the row title to `"<project name>"` at the start of each plan (before model
  checks) and a project-list run's progress shows
  `"<project name>" page n/n · <stage>` (1.576; the page place is within the
  plan and the count is the plan's pages). `runProjects` sorts ticked projects
  A → Z by name before building plans. `titleFor(session)`
  for a multi-project paused/queued row names the first unfinished plan's
  project instead of `Processing N projects`. A batch session is one job, but
  `RunSession.activePlanId` marks only the plan currently executing as
  `RUNNING`; later plans in the same session are `QUEUED` in `runIndicators`
  and in `BackgroundRuns.progressFor`, so their rows and opened read-only
  banner read `In queue` (1.577).
  **A result row offers one-step `Undo`** (1.530). `ActivityEntry.undoable`
  shows a text button beside `Done`; `finishNote(..., undo = ...)` (and the
  older `addNote` signature) stores the inverse in
  `LemonViewModel.activityUndo`, keyed by the entry id. Six
  actions carry one: delete (`restoreTrash`), archive (`restoreArchived`, for
  single projects, batches, groups and mixed group+project selections),
  move-to-group (`ungroupProjects`), ungroup (`restoreUngroupedProjects`, back
  into the origin group(s), 1.564) and disband (`restoreDisbandedGroups`, back
  to the original group metadata and names, 1.564); mixed group+project
  delete rows do not carry one. `archiveGroup` returns the moved folder path
  like `archive`, so group and mixed archive rows feed `undoForArchivedFolders`
  the same way. The inverse is an existing restore path,
  not a scene snapshot replay, so it cannot bring back a stale scene. The entry list
  is resolved **when the row is tapped**, never when the note is posted:
  `refreshTrash()`/`refreshArchived()` launch a coroutine, so at note time the
  list is still the old one and an eager lookup returned null (the bug that
  made no `Undo` appear). Matching uses the exact moved folder paths returned by
  the delete/archive call and reads the bin/archive directly when tapped, so an
  older same-named entry is not restored and a tap before the list refresh
  finishes still works (1.551). One slot, consumed once - `undoActivity` removes the
  action and dismisses the row, and a tap while `UiState.busy` is refused with
  the same notice as the editor arrows and puts the action back. A row
  dismissed or expired drops its undo.
- **Every list-bearing `AlertDialog` shares one max content height.** `ui/components/AlertDialog.kt` defines `DialogContentMaxHeight` (460 dp); the provider picker/fallback/add/config windows, model/font/stage-model pickers, delete-selected list and both recycle bins/Archived/instruction windows cap their scrolling content there, with `weight(1f, fill = false)` on the scrolling list so a long list fills the same height as the model picker's search-plus-list window while short content still wraps. Provider config's model list uses the search field above the header and its list fills the remaining height; no separate 220 dp cap. (1.458) `UpdatePrompt` (its own `Dialog`, 88 % screen height) and the bottom sheets (72 % of window height) are outside this cap; the 460 dp is the content column, with title/actions padding above and below it.
- **Dialog text in the dark theme.** `ui/components/AlertDialog.kt` sets `contentColor = colors.foreground` on its `Surface`: a Dialog is its own composition and does not inherit the root Surface's content color, so uncoloured `Text` fell back to black on the dark popover (1.491). Call sites can still pass an explicit colour (primary actions, muted labels) on top of it.
- **A window that scrolls shows a thin bar on its left** (1.241).
  `ui/components/ScrollIndicator.kt` adds `Modifier.scrollIndicator(state)` for
  a `ScrollState` or a `LazyListState`: a 3 dp rounded thumb in
  `mutedForeground` at 40 %, drawn by `drawWithContent` with **no pointer
  input**, so the list or column keeps the whole gesture and the bar can never
  eat a tap or a drag. The geometry is `domain/ScrollBar.kt` (`scrollThumb`,
  `scrollThumbForItems`, held by `ScrollBarTest`): null when everything fits, a
  length that is the visible share of the track with a 24 dp floor, and a top
  that follows the value. The host puts it *before* `verticalScroll` in the
  chain (the thumb then stays on the viewport) and leaves it a gutter - 14 dp
  in a dialog (`padding(start = 14.dp)` on the scrolling column,
  `contentPadding = PaddingValues(start = 14.dp)` on a `LazyColumn`) so the
  thumb has air to the left of the text, and a sheet's 16 dp horizontal padding
  is gutter enough. Keep 14 dp unless the bar is asked to move again: 8 dp put
  it right against the first letter. In a list dialog the bar belongs to the
  list, not to the window: the buttons and the description above it stay put
  while the entries scroll (1.247). **A `LazyColumn` must also be given that
  same `LazyListState` as its `state`**: an indicator reading a state the list
  does not use sees zero items and draws nothing (this is what made the font,
  model and stage-model pickers show no bar while the dialogs did). It is on
  every window that scrolls: the four bottom
  sheets, Recycle bin, Archived, both instruction windows, the provider picker,
  the update window, *delete selected* and the font, model and stage-model
  pickers. The project list, the pages drawer and Settings scroll with the
  screen rather than in a window and have none. No track, no fade and no drag:
  it is a hint that a window continues, not a second control.
- **The message banner sits above the editor's bottom bars.** `LemonApp` draws
  `banner` (a completion message or an error) at `BottomCenter`; with a project
  open it is lifted 116 dp, or 156 dp while a paint tool shows its 40 dp strip,
  so it never covers the page bar or the tool row (it used to sit at 12 dp over
  both). The project list keeps it at 12 dp. **A banner knows its source and
  identity** (1.470-1.472): `UiState.message`/`error` are `Notice` objects
  (`domain/BannerState.kt`), a fresh one per emission, so reissuing identical
  text restarts its timer. `domain/BannerState` (JVM-tested in
  `BannerStateTest`) owns `shown` plus `latestMessage`/`latestError`, the
  latest notice each source sent. `BannerSource` says whether the shown banner
  came from the message or error field; a field becoming null clears only its
  own banner and latest notice, and a timeout closes only the exact `Banner`
  object it started for, so an older timer cannot hide a newer banner.
  Timeouts consume their captured `Notice` through
  `consumeMessage(expected)`/`consumeError(expected)`, which compare identity
  atomically under `_state.update`; a stale timer cannot clear a newer notice
  even with the same text. Tapping the banner passes the `latestMessage`/
  `latestError` identities tracked by `BannerState` to `dismissNotices()`,
  which clears them atomically through `domain.clearIfSame`, so no hidden
  pending notice lingers and a notice arriving after the tap survives; the
  composition's `state.message`/`state.error` are not used for the tap, so a
  newer notice whose effect has not drawn yet cannot be dismissed unseen.
  Banner-state transitions and the identity-based `clearIfSame` rule are
  JVM-tested.
  **Action results go to the activity bar instead** (1.265): `addNote` posts
  a DONE or FAILED row for a created, deleted, restored, archived or marked
  project, a deleted page and an export, and a run that finishes leaves "Processing finished" to its own row.
  **A project name in a row is quoted** through `quoted()` (1.273, quote marks
  restored 1.531): `Archived "note"`, `"note" moved to the **Recycle bin**`,
  `Restored "note"`, `Created "note"` - one wording for every operation, so a
  name that holds a verb cannot read as the result and a rename cannot change
  the sentence around it. **Group names in a row are quoted the same way**
  (`Moved 2 projects to "Title"`, `Disbanded "Title"`). The quotes are plain
  straight `"…"` with **no** `**…**` bold markers around the name; the rest of
  the sentence keeps its own bold markers (`**Recycle bin**`). `quoted()` still
  escapes the name through `literalText` so a name containing quotes or markers
  stays literal. Banner `Notice` texts are not rows and keep their `**…**` bold
  names.
  The banner is left to the things a row cannot say: Settings actions (its
  screen covers the bar), a run start that skips a stage, a pause with failed
  pages and the reason, and every error.
- **Words in the UI.** Stages are **selected** (the sheet's rows are numbered
  toggles, not ticks), pages and projects are **ticked**, and the boxes on the
  canvas are **text boxes** in visible text (identifiers stay `TextLayer` /
  `selectedTexts`). Counts go through `domain/pluralize`: "2 pages", never
  "2 page(s)". A delete confirm uses `colors.destructive`, matching the layer
  and profile deletions.
- **Cancel and Close are always the rightmost modal button** (1.392). In a
  two-button `AlertDialog` the action (`Delete`, `Apply`, `Empty bin`, `Run`, …)
  sits on the left and `Cancel` / `Close` / `Not now` sits on the right, so the
  recycle bin and its confirmations line up (`[Empty bin] [Close]`,
  `[Empty bin] [Cancel]`). Material3 draws `dismissButton` on the left and
  `confirmButton` on the right, so the action goes in `dismissButton` and the
  dismissive button in `confirmButton`; do not "correct" the parameter names.
- **The Text tool also works on a box** (1.185). A press goes through the same
  path as Select: the rotate grip, a corner grip, then the drawn text, then the
  frame - so a box can be selected, moved, resized and rotated without leaving
  the tool, and a long press opens the layer menu. **A drafting loupe follows
  the finger while a new box is drawn** (1.354): the eyedropper's magnified disc
  with a crosshair, above the finger, so the corner being placed is visible
  instead of under the thumb; the box itself is drawn in the glass, dashed and
  filled, so its shape is visible too (1.355). The rule below still holds:
  a drag that begins on an *unselected* box pans, and the release selects it.
  A tap creates `defaultTextBox` only on **empty canvas**: a rectangle about a
  quarter of the page's short side wide and half as tall (2:1), centred on the
  tap. A drag over the tap slop creates the drawn rectangle instead; the
  release point is tested the same way, so a tap that slides onto a box creates
  nothing. A tap on a box selects it, and a **double tap** opens its editor -
  the Text tool has no zoom-on-double-tap, so any box edits on the second tap
  (`host.tool == Tool.TEXT` in the tap pair), and the tap that follows a *new*
  box edits it too (`lastTextTapAt`), keeping create-then-type at two taps.
  There is no `Mode.BLOCK` any more; do not bring it back, or a box under the
  Text tool becomes uncontrollable again.

### 1.435 additions

- **Project search** - the search icon inside the project name `LemonTextField` filters `projects` by `name.contains(..., ignoreCase = true)`, also filtering `state.archived` and `state.trash` and rendering `SearchResultRow` rows with `Archived` / `Recycle bin` indicators. Since 1.493 a root search lists grouped projects too (each with `· in <group>` from `groupNameOfProject`), and a group result is tappable: it opens that window inside the group (`openGroup`, which calls `prepareOpen` then sets `openedGroupPath` with `loadingGroup` already true). A grouped project acted on from a root search still uses the root picker - its own group is listed (choosing it is a no-op) and `Ungroup` is not offered - because the picker's `insideGroup` is the open list level, not the row's group. 1.443 replaced the direct Restore and red trash buttons with a `RowTick` and a three-dot menu (`Archived`: Restore; `Recycle bin`: Restore and Delete forever). `Create` is disabled while searching and hidden selections are pruned when the query changes. Activation refreshes both lists; the icon becomes a close button that clears the query.
- **Find & replace** - project menu action target follows the row/ticks rule; `FindReplaceDialog` collects find, replace, case-sensitive, word-only (default on) and a `ReplaceScope` (`Source` / `Translation` default / `Both`), dims `Replace` when find equals replace, and `DeleteSelectedDialog` confirms with a red warning not to close **Lemon MTL** while **Find & replace** is running (1.473, 1.474). The `Replace word only` description says `**M → N**` doesn't make `**Member → Nenber**` (1.473). `vm.findReplaceProjects` pre-scans with `estimateFindReplaceMs` (returning `FindReplaceEstimate(ms, fonts, trimQueries)`), downloads any missing library fonts needed by boxes whose translation will change before writing, resolves fallback-stack coverage with `FontProvider.coverage`/`unresolvedFallbackFont`, and prompts through `UiState.findReplaceFontPrompt` (`Continue with fallback font` / `Cancel`) when a font cannot be used; Cancel returns before any project write or history entry, while Continue skips trimming only the unavailable layer IDs. It adds an activity entry when the estimate exceeds 5 s, re-reads/saves each project under `updateScene`, applies `domain.replaceProjectText` (which selects fields, clears break lines and calls the trim callback only for layers whose translation actually changed and is non-blank), appends an undo entry holding the pre-replacement scene to that project's saved history (keeping older steps and dropping redo), and toasts `<n> replaced`.
- **Duplicate project** - `ProjectRepository.duplicate` copies the folder as `<name>-2`, `<name>-3`, … (length capped) and saves a new scene with a fresh id, timestamps and rewritten `HistoryStore` entries; `vm.duplicateProject` refreshes immediately with an activity note.
- **Provider failover** - before 1.454, `provider_order` stored a multi-select failover list and the picker toggled providers in selection order. Since 1.454 `SettingsRepository` stores `provider_primary`, `provider_fallbacks` and `provider_fallback_enabled`; 1.457 adds `provider_fallback_entries` so each fallback carries its own model (`ProviderFallback`) and the same provider can repeat with another model. `providerChain()`/`SettingsState.providerChain` is `Providers.effectiveChain(primary, fallbackEntries, fallbackEnabled)` returning `ProviderCandidate(providerId, model?)`, while `providerOrder()`/`providerOrder` maps it to provider ids and old `provider_order` stays synchronized for older builds. `Pipeline.providerCandidates()` and `vm.translatorReadiness()` filter candidates by the candidate's resolved model; `Pipeline.translatePages` walks the chain, uses `preferredCandidate` (provider + model) on failover, retries transient errors per candidate first, and a wrong segment count fails over too. `Settings → Provider` uses the single-select `ProviderPickerDialog` and the separate `ProviderFallbackDialog` (see *Where things live* and the provider section above); `ProviderAndModelFields` is shared by the in-project and batch run sheets as a single-select drop-down. The batch sheet's per-stage `Run` asks first and runs that one stage on every ticked project (`runProjects(..., stagesOverride = setOf(stage))`).
- **Lock zoom across pages** - `CanvasViewport` stores `lockAcrossPages`, `relativeToFit()` and `applyRelativeZoom()`; `ZoomControl`'s percentage button uses a 400 ms hold with the same filling-ring indicator as `HoldPageButton`, tapping still fits, and the primary tint marks the locked state.
- **Reviewed pages** - `Page.reviewed` is serialized; the page menu toggles it for the target set (`vm.setPagesReviewed`, one undo step) and the page row prints `Reviewed` in primary colour. Holding the page bar's next/previous button for 400 ms marks the current page reviewed and turns the page; the page bar shows a short theme-primary bar above the counter when the current page is reviewed.
- **Model storage summary**, **ETA/Finished header**, **notification Pause/Resume/Stop** and **run timing summary** are described with their sections above.

### 1.476 additions

- **About card order and copy** — `Recommended workflow` now precedes `Translation service`; its copy describes running stages 1-4 on the whole project or ticked projects in the background, then choosing one of the three methods below. `Translation service` lists chatbot CSV (best quality), provider API key (most convenient), and local **Translate Server** (private; the row reads with a space since 1.477), followed by the proofreading/instruction-profile reminder and a side-by-side `Download QuickCSV` / `Download Translate Server` row (1.476, 1.477).

### 1.479 additions

- **About licence text size** — the licence paragraph in the `Lemon MTL for Android` top card switched from `LemonType.tiny` to `LemonType.small`, matching the On-device and Models paragraphs above it (1.479).

### 1.478 additions

- **About top card copy** — the `Lemon MTL for Android` card drops the repeated version subtitle (`Manga translation tools.` only), introduces Lemon MTL as a fully local manga translator for Android based on Koharu with Koharu project (`.khr`) import/export, and splits On-device, Models and licence into shorter paragraphs; the old layout-model sentence is gone (1.478). All "fork of Koharu" wording in the UI, docs and code comments now reads "based on Koharu" (1.478).

### 1.477 additions

- **Run timing summary Clear confirmation** — `RunTimingSummaryCard` keeps its own `confirmClear` state; tapping `Clear` opens `AlertDialog` titled `Clear run timing summary?` with a destructive `Clear` on the left and `Cancel` on the right, so saved run timings are not removed until confirmed (1.477).

### 1.475 additions

- **CSV import choice modal** — `CsvImportPromptDialog` (in `LemonApp`, over either screen) offers two stacked buttons, `Only fill empty translation` (primary) and `Overwrite existing translation` (outline), with outside/back dismissal cancelling the import. `UiState.csvImportPrompt` + `csvImportGate` pause `importProject` (project list) and `importUris` (open project) before any activity entry or write; a target project with `Project.hasAnyTranslation() == false` skips the prompt and fills immediately (1.475).
- **Clear page translations** — `domain/TranslationTools.kt` adds `Project.hasAnyTranslation()` and `Project.clearPageTranslations(pageIds)`, used by `vm.clearPageTranslations`. The page 3-dot menu adds `Clear translation` (on ticked pages when the row is ticked), disabled when no target has a translation, and a `DeleteSelectedDialog` confirmation. Clearing resets `breakText`/`breakLines`/`breakParagraphEnds`/`breakSize`, keeps source text and frames, and is one undo step (1.475).
- **About CSV method** — `Settings → About → Translation service` now explains running stages 1-4, exporting **OCR texts** as `.csv`, translating with a chatbot, downloading the returned `.csv`, and importing it back, with a `Download QuickCSV` button; Recommended workflow B points to it (1.475).

### 1.468 additions

- **Find & replace busy guard** - `findReplaceRunning` blocks a second `findReplaceProjects` call while one is still preparing fonts, waiting on the fallback prompt, or replacing projects; the second call atomically sets the banner message `Find & replace is already running.` and returns. The flag is cleared in the coroutine's `finally`, including cancellation and the prompt Cancel path; that `finally` also clears any notice carrying the busy text. `LemonApp`'s banner knows its source and identity since 1.470-1.472, so clearing the message field leaves an error visible and a newer notice survives. `onResult` is documented as not called for refused or cancelled requests.

### 1.467 additions

- **Find & replace font checks are off the main thread** - `unresolvedFallbackFont`/`FontProvider.coverage` resolution for all `TrimFontQuery` entries runs inside `withContext(Dispatchers.IO)`; the prompt still opens on the main coroutine after the IO block returns the unavailable layer IDs and labels (1.467).
- **Find & replace fallback-aware trim** - `FontProvider.coverage(context, family, text)` exposes glyph coverage. After primary fonts are ready, `findReplaceProjects` runs `unresolvedFallbackFont` for each `TrimFontQuery` (new translation text); when the layer font lacks glyphs and a stack face has no file while coverage is still partial, that layer's font is treated as unavailable. Layers whose primary font or resolved fallback is unavailable are collected in `unavailableLayerIds`; choosing `Continue with fallback font` skips only those layers' `TextFit.tighten` calls, leaving their frames untouched for a later real-font deselect trim. Prompt copy is `Unable to load necessary font` / `Continue with fallback font` / `Cancel`.

### 1.465 additions

- **Find & replace font preparation and helper tests** - `domain/TextReplace.kt` gains `replaceProjectText(project, ..., trim)` which owns the field selection, break-line clearing and trim-only-when-translation-changed rule; `findReplaceProjects` calls it with `TextFit.tighten` and uses `FindReplaceProjectTest` JVM coverage for translation/source-only/both/same-text/blank translation. Before any project write, `estimateFindReplaceMs` collects the fonts of trim-target layers (`translation.count > 0 && translation.text != layer.translation && translation.text.isNotBlank()`); missing library faces are downloaded through `downloadFontForReplace` with their own activity entry, local faces are checked on disk, and any failure stores labels in `UiState.findReplaceFontPrompt`. `StartScreen` shows the modal with the fallback choice left and `Cancel` right; Cancel completes the deferred prompt false and returns before replacement/history so no project changes.

### 1.464 additions

- **Find & replace controls and bulk progress** - `FindReplaceDialog` adds `Replace word only` (default on; a match needs a non-letter/non-digit boundary on both sides, with the string edge counting as one; implemented as `wordOnly` in `domain/TextReplace.kt` with `TextReplaceTest` coverage), the `Source | Translation | Both` pill (`ReplaceScope`, default `Translation`), and a `Replace` button dimmed whenever `find == replace`. The confirmation names the selected scope and word-only mode and carries a red warning naming **Lemon MTL** and **Find & replace** not to close while running; the `Replace word only` description gives the bold `M → N` / `Member → Nenber` example (1.473, 1.474). `findReplaceProjects` tightens only layers whose translation actually changed (`translation.count > 0 && translation.text != layer.translation`), and `estimateFindReplaceMs` reads the selected scenes to budget tightening time (150 ms per changed translation box, 4 ms per changed layer, 150 ms per project); over 5 s it adds a stoppable=false `ActivityEntry`, updates progress per project, and finishes with the replaced count or failure.

### 1.459 additions

- **Taken models delisted; Add provider Cancel exits all modals:** `ProviderConfigDialog` receives `takenModels` (main model when the provider is primary plus other fallback entries' models for that provider, excluding the edited entry), filters them out of choices, starts blank when the initial model is taken, disables Select for a taken model, and refuses a taken `Use "<typed>"` with a notice. `ProviderAddDialog` and `ProviderConfigDialog` split `onCancel` from `onBack`: Cancel in the Add provider flow closes every provider modal back to Settings, while `onDismissRequest` (system Back/swipe/scrim) returns to the previous window (fallback from the provider list, provider list from config). Editing a fallback row keeps Cancel/Back returning to the fallback window.

### 1.458 additions

- **Model search, favourites-first and shared modal height:** `ProviderConfigDialog` adds a `Search models` field below API key/Base URL, filters its list by query, offers `Use "<typed>"` when absent, sorts favorites (`vm.providerFavorites`/`toggleFavoriteModelFor`) first with star toggles, and replaces its 220 dp list cap with `weight(1f, fill = false)` inside `DialogContentMaxHeight`. `DialogContentMaxHeight = 460.dp` is shared by `AlertDialog.kt` and all list-bearing modal content columns (provider picker/fallback/add/config, ModelPicker, FontPicker, StageModelPicker, DeleteSelectedDialog, TrashDialog, ArchivedDialog, InstructionProfilesDialog, InstructionTrashDialog); ModelPicker/FontPicker use weighted lists and FontPicker's 440 dp cap becomes the shared cap. Tests unchanged behavior passes.

### 1.457 additions

- **Fallback entries own their model; any provider can be added again:** `ProviderFallback(providerId, model)` is persisted as JSON in `provider_fallback_entries` (old id-only entries migrate with `settings.model(id)`). `Providers.effectiveChain` returns `ProviderCandidate(providerId, model?)`; `Pipeline` filters and builds translators per candidate and tracks `preferredCandidate`, so Gemini 3.5 main plus Gemini 3.1 fallback are two distinct steps. `ProviderFallbackDialog` receives entries, shows `Label · model`, edits/removes/reorders entries; `ProviderAddDialog` lists every provider; `ProviderConfigDialog` saves the main provider's model only when it is not the main provider (`updateProviderModel = settings.provider != id`) while `vm.updateFallbackProvider` replaces an edited entry's model. `ApiKeyField.kt` extracts the lock/mask/paste/no-copy key vault shared by `SettingsScreen` and `ProviderConfigDialog`, so the config window masks/unfocus-locks the API key like Settings.

### 1.456 additions

- **Main provider in Add provider list:** 1.456 stopped hiding the main provider from Add provider so Gemini could be picked again; 1.457 generalised the list to every provider and moved the model into each fallback entry. The main picker's second hint line reads `Fallback sequence for the second, third, and so on stays as it is.`

### 1.455 additions

- **Picking a main provider keeps fallback:** `vm.selectProvider` now saves the same fallback list and enabled flag instead of setting fallback off; tapping the current provider returns without changing state and the picker still closes. The main picker's helper text is two separate lines explaining that a tap changes the main provider and the fallback sequence stays as it is.

### 1.454 additions

- **Single-select provider and fallback windows:** `SettingsRepository` splits the old `provider_order` into `provider_primary`, `provider_fallbacks` and `provider_fallback_enabled`, migrates an existing multi-entry order to primary + enabled fallbacks, and keeps `provider_order` synchronized as the effective chain; `Providers.effectiveChain(primary, fallbackEntries, fallbackEnabled)` is the shared JVM-tested rule and `SettingsState.providerChain`/`providerOrder` are computed from it (per-entry models added 1.457). `vm.selectProvider` selects one main provider; `vm.setFallbackEnabled(false)` resets to the default provider DeepSeek with `deepseek-flash` (changed from Gemini in 1.555) and keeps the saved rows. `vm.addFallbackProvider` / `removeFallbackProvider` / `reorderFallbackProviders` manage the numbered list; `saveProviderConfiguration` and suspend `fetchProviderModels` back the config modal. New files `ProviderFallbackDialog.kt` (tap edit, hold-drag reorder, trash remove), `ProviderAddDialog.kt` (every provider listed again), `ProviderConfigDialog.kt` (API key, custom Base URL, live models with Select/Cancel). `ProviderPicker.kt` is single-select with the full-width `Provider fallback` button above the side-by-side custom/local creation buttons. `ProviderAndModelFields` in `InferenceSheet.kt` is also single-select. New `ProviderSetup` carries one provider's stored key/model/base/models into the config modal. Tests cover chain fallback enable/disable, duplicate collapsing and same-provider different-model entries; the fallback defaults keep empty entries.

### 1.452 additions

- **Drag-select click mute reset:** `DragSelect.kt` separates auto-scroll (`LaunchedEffect(state.active)`) from the 180 ms mute cleanup (`LaunchedEffect(state.active, state.clickMuted)`); a quick long-press drag whose `active` flips true to false before recomposition no longer leaves `clickMuted` stuck true across all drag-select lists.

### 1.451 additions

- **Imported project and guidance profile share one name:** `domain/UniqueName.kt` adds `uniqueSharedName(base, projectNames, profileNames, maxLength)`, which passes the union (lowercased) to `uniqueName`. 1.451 had `ProjectRepository.newFolder` use it when `reserveProfile` was true so the project folder and its later `fileImportedGuidance` profile got the same first `(n)` free in both trees. **Superseded in 1.480 for grouping and restored in 1.528/1.551:** project and group names were globally unique through `uniqueProjectFolderName` / `uniqueDuplicateName`; since 1.572 they are unique per list level only (destination parent folder), and `uniqueSharedName` remains a tested domain helper. Since 1.571, guidance-profile names are checked only by a project-archive import that carries chosen, non-blank guidance (`avoidProfiles = true`), so the imported project and its filed profile share one name.

### 1.450 additions

- **Profile `+ New profile` never opens a naming dialog:** `InstructionProfilesDialog` creates immediately with the trimmed input or `newProfileName` (`untitled N` from `Untitled.profileName`) when blank, clears the input/search, and closes. The `creating` dialog and its state are gone; both Settings and the run sheet pass the untitled default, while `ownGuidanceName` keeps the own-guidance switch warning naming the project file.

### 1.449 additions

- **Project-list runs record undo per project:** `RunSession.recordUndoOnRun`, `RunSession.undoRecorded` and `SavedRun.recordUndoOnRun`/`undoRecorded` mark batch runs started from the project list. Before each plan's first page write (after `ensureModelsFor`), `execute` calls `recordRunUndo`: `HistorySnapshot.withUndo` adds a pre-run `HistoryEntry` to the project's session or disk history (keeping older steps, clearing redo, capped at `PERSISTED_STEPS`), joins pending `historyWriteJob`, writes via `HistoryStore.write`, records `undoRecorded`, and calls `persistRuns()`. Failure throws before pages change; resumed runs skip recorded plans. Detached finish and `shutdown` no longer clear run-touched histories; `reloadFinishedReadOnly` restores saved history into the reopened project. `InferenceSheet`'s all-caps red warning is the blue sentence `Run can be undone, but per project not all at once.`, and its confirmation says each changed project keeps its own Undo step.

### 1.447 additions

- **Find & replace is undoable per project:** `HistorySnapshot.withUndo` appends a `HistoryEntry` holding the pre-replacement scene (keeping older undo steps and clearing redo, capped at `PERSISTED_STEPS`). `findReplaceProjects` merges the closed project's in-memory `sessionHistory` or disk history, writes the new snapshot with `HistoryStore.write` (now returning `Boolean`), drops `sessionHistory` for that id, and rolls the scene back/counts the project failed if the history write fails. `StartScreen`'s confirmation says each project keeps its own Undo step.

### 1.446 additions

- **Provider drop-up opens on the left:** the run sheet's `Provider` menu uses `DropUpStartOrDownPosition` in `ui/components/DropUpMenu.kt`, aligning its start edge with the full-width field instead of hanging from the field's right edge (LTR left, RTL right).

### 1.445 additions

- **Archive and recycle row menus:** The Archived and both Recycle bin windows use the shared `RowActionMenu` three-dot menu for row actions (`Restore`, plus `Delete forever` in the bins); no inline Restore text or red trash buttons remain. `ProjectMeta`'s first line is single-line with ellipsis so a long language keeps the row height consistent.

### 1.444 additions

- **Archived/trash language and search colours:** `ProjectRepository.Archived` and `Trashed` carry `sourceLanguage`/`targetLanguage`/`languagesChosen` and `language(defaultSource, defaultTarget)`, sharing `model/resolveLanguages` with `Project.languages`. `ProjectMeta` takes the resolved `language` and truncates its first line to one line; `ArchivedDialog` and `TrashDialog` take `defaultSource`/`defaultTarget`; `SearchResultRow` shows the language and uses `colors.info` for `Archived` and `colors.destructive` for `Recycle bin`.
- **Theme `info` colour:** `LemonColors.info` is the fixed blue used for Archived labels (`#1F6FEB` light, `#6EA8FE` dark) across every palette.

### 1.443 additions

- **Recycle bin windows match Archived:** `TrashDialog` and `InstructionTrashDialog` now use `TrashSort` / `InstructionTrashSort`, numbered `RowTickAndNumber` ticks, drag selection, `SelectRangeDialog`, row three-dot menus via `ui/components/RowActionMenu.kt` (`Restore`, plus `Delete forever` for ticked entries) with batch `vm.restoreTrash(entries, onRestored)` / `vm.restoreInstructionProfiles(entries, onRestored)` and `vm.forgetTrash` / `vm.forgetInstructionProfiles`, and the footer Empty bin. Sort choices persist as `trash_sort` and `instruction_trash_sort`.
- **Project search archived/recycle results:** `SearchResultRow` carries a `RowTick` and a three-dot menu instead of direct Restore/trash buttons. Archived has only Restore; Recycle bin has Restore and Delete forever. Ticks are category-specific (`selectedArchived`, `selectedTrash`) and a ticked row's menu acts on its ticked category entries; both show the `Translated` mark from the entry. Hidden selections are pruned with the query like active projects.
- **Instructions profiles search:** `InstructionProfilesDialog` has a `Profile name or search` field above split `+ New profile` and `Search` buttons. Tapping `+ New profile` creates immediately with the trimmed input, or `newProfileName` (`untitled N`) when blank, and closes the window (1.450 removed the naming dialog); `Search` filters the list, and hidden ticks are pruned. `InstructionProfilesDialog` now takes `trashSort`/`onSortTrash` and `ownGuidanceName` for the switch warning.
- **Compact modal action row:** `ui/components/AlertDialog.kt` defines the app-wide `AlertDialog` wrapper with compact top/bottom padding and right-aligned action buttons; all modal call sites use it instead of Material3's taller default footer.

## Recipes

**A new setting** — `SettingsState` field (`vm/EditorState.kt`), getter/setter
in `data/SettingsRepository.kt`, copy it in `LemonViewModel.readSettings()` and
`updateSettings`, then a control in `ui/settings/SettingsScreen.kt`.

**A setting that applies to a whole project** — three parts: the field, a
button in `ApplyDefaultFontCard` (`ui/settings/FontsTab.kt`), and a
`LemonViewModel` command that calls `rewriteTypography { … }`, so every such
action is one `mutateProject` and therefore one undo step. The confirmation is
shared and its sentence comes from `describe()`, which must name the value being
written and what it will *not* touch — `Apply minimum font size` raises only the
boxes whose actual size is below the value and grows their frames, and the
dialog says so, because "apply a size to all text" is what the user feared.

**A new canvas tool** — add to `enum class Tool` (`vm/EditorState.kt`), an icon
in `ui/editor/ToolRail.kt`, and a branch in `canvasGestures`' `when (host.tool)`
plus its release handling.

**A new text control** — a composable in `TextProperties.kt` calling
`vm.updateTypography { ... }`; it applies to the selection and records one undo
entry (coalesced within 900 ms).

**A new export format** — add to `ExportFormat`, a branch in
`ExportManager.export`, and a case in the sheet's radio list. Write through
`writeStream`/`writeBitmap` so the chosen SAF folder and the MediaStore fallback
both work. Entry names inside archives use forward slashes. A format that is
pixels (as `IMAGES` and `CBZ` are) takes `ExportImageFormat` and the quality
through `compressFormat`/`writeBitmap` rather than hardcoding PNG.

**A new font** - a user face goes through Settings → Fonts → *Add local font*:
it is copied to `Lemon MTL/Fonts/` and appears in the picker dialogs. A face
from the Hugging Face library is browsed in the picker's search; run
`node tools/build_font_catalog.mjs` when the dataset gained faces, and give an
id that projects already store a `Fonts.REMOTE` entry, with a koharu family for
it in `KoharuFonts.toKoharu`.

**A new stage** — add to `model/Pipeline.kt` (order matters: the number shown in
the run bar is `ordinal + 1`), a step in `Pipeline.run`, and nothing else; the
sheet and the indicator are data-driven.

**A new translation provider** — an entry in `ai/Provider.kt` with its base URL,
default model and key hint. An OpenAI-compatible service is nothing more: the
settings screen, the model picker and the per-provider storage are driven off
`Provider.entries`. A service with a different wire format needs a class
implementing `Translator` and a branch in `Translation.create`.

**A new selectable model** — three steps, in this order:
1. its manifest entry (or entries) in `assets/models_remote.json`, with size and
   SHA-256 read from the file itself, plus any byte-identical `fallbacks`,
   then `node tools/build_model_manifest.mjs` — it fails if `StageModels.kt`
   names a file the index does not have;
2. a `ModelChoice` in `ai/StageModels.kt`: id, stage, `kind`, name, the files, a
   note that says what it is good at *and what it lacks*, and the licence;
3. a branch on the new `ModelKind` where that stage builds its engine —
   `Pipeline.detector()`, `Pipeline.ocr()`, or `InpaintEngine`'s `runTile`.
Nothing else: the Settings dropdown, the missing-model count, the Download
button and the download list are driven off the choice. A choice that needs
tuning knobs of its own (`vocabPad`, `budgetCells`) gets them as documented
fields there, never as a constant inside the engine. A new **masking** choice is
the same three steps with `MASKERS`: a per-box one is built by
`Pipeline.textMasker()` and answers a mask bitmap for a list of boxes
(`ai/TextMaskModel.kt` is the pattern). A whole-page masker is possible again
only with a model that reads the page faster than a detector, which is why
the layout model's `maskOnly` mode was removed rather than kept. A new
**bubble** choice is the same three steps with `BUBBLE_DETECTORS`: a
`BubbleDetector` and a branch in `Pipeline.bubbleDetector()`, and its files are
counted only when auto-fit is on and detection runs.

**Judging an inpainting model** — do not judge it in the app. Put a real page
and its mask on the device and run the instrumented test, which prints what each
model produced:

```powershell
.\tools\inpaint_lab.ps1 -Page 18.jpg -Mask mask.png -Model lama_512_int8.onnx
adb shell am instrument -w -e class lemon.mtl.ai.InpaintModelsTest `
    lemon.mtl.test/androidx.test.runner.AndroidJUnitRunner
adb pull /sdcard/Android/data/lemon.mtl/files/lab .\build-shots\lab
```

Install the debug app and its test APK first (`install -r -t` on
`app-debug.apk` and `app-debug-androidTest.apk`). Do **not** use
`connectedDebugAndroidTest` for this: AGP uninstalls the app when it finishes,
which deletes the app's external files directory and with it the page and the
mask, so the test skips itself. `am instrument` leaves both installed. Push the
files *after* the install for the same reason, and install the release APK again
afterwards if the device is meant to run the real app.

`out-lama.png` and `out-migan.png` are the page with each model's fill
composited over it, so two runs are a diff.

## Do not edit

- `app/src/main/assets/models/` - no weights on purpose (the Hayai tokenizer and
  position table are the only files); every model is a download.
- `app/src/main/assets/models_remote.json` - the model index; validate it with
  `tools/build_model_manifest.mjs`, do not hand-trim it without updating the
  matching `ModelLibrary`/engine name.
- `app/src/main/assets/font_catalog.json` - generated by
  `tools/build_font_catalog.mjs`; edit the script, not the index.
- `app/build/**`, `.gradle/**`, `.kotlin/**` - build output.
- `keys.properties` - gitignored credential.

## Deliberate, not debts (recorded 1.225)

These were reviewed and are intended. Do not "fix" them unless the user asks:

- **A provider-wide translation failure now skips translation only (1.566).**
  Page-major runs one page at a time (1.224); with Skip failed pages on, a
  401/403/404 gives translation up for the rest of the run while detection,
  masking, filling and OCR still run on later pages, and Resume retries the
  missing translations. With the switch off it still stops the run.
- **Run choices belong to the chapter, models and provider to the app.** Stage
  ticks, scope, ticked pages, languages and guidance are saved with the project
  on this phone; a project zip carries only the pair and the guidance, and an
  imported zip starts with the project list's stages.
- **The language marker has edges.** A scene written before the language sheet
  follows Settings unless its value differs from the old Japanese/English
  default; a deliberate English/Japanese choice made in 1.181-1.198 cannot be
  told apart, and a hand-edited scene needs `languagesChosen` to pin a pair.
- **A skipped page or given-up stage ends the run Paused.** Skip failed pages
  is on by default; Resume retries the page/stage. With it off, a provider-wide
  401/403/404 still stops the run.
- **Two recycle bins.** `Trash/Projects` for project folders (old folders
  migrated once) and `Trash/Instructions` for guidance profiles; each Empty bin
  touches only its own kind.
- **Page ticks persist with the chapter**, and a deleted page is dropped from
  them.
- **Source text copies on tap** (the `Source text:` line); Android's "Copied"
  is the only confirmation, and there is no toast for the copy.
- **Back unwinds one thing at a time**; a non-Select tool consumes one press to
  return to Select, and page ticks do not consume Back.
- **A swiped task keeps a run**, and the reopened app shows the project
  read-only with *Stop run*; its banner names the page and the percentage, while
  the pages themselves refresh when the run finishes.
- **Paint tools hide text on the canvas** (view-only; exports keep it). The
  RunBar trash's 400 ms hold (and Broom mode's 200 ms hold) also clears the fill
  under the deleted boxes, stored as rectangles; the overlay file is never rewritten.
- **Arrow and rotate repeat are press-time**, one undo per press.
- **`Open with` always opens Lemon MTL full screen** (1.517): `MainActivity` is
  non-resizable so the system cannot host it inside the caller's window (Gemini,
  a file manager). The cost is that Lemon MTL cannot be used in split screen;
  do not make it resizable again without solving the windowed `Open with`.

### Gesture and guidance caveats (recorded 1.415)

Accepted trade-offs from the 1.405-1.415 changes; do not "fix" them without a
new request:

- **The 200 ms text-box long press overlaps the 320 ms double-tap window.**
  Outside inline editing, holding a tap slightly too long opens the layer menu
  instead of releasing as a tap, and the second tap of a double-tap edit can
  become a long press. The 200 ms delay was chosen for feel; while an inline
  editor is open the hold waits 500 ms (1.428), which clears that window.
- **A failed trash copy during a `This project` switch asks twice.** The
  profiles window's `Switch profile?` guard appears first, then the view model's
  `switchProfilePrompt` appears if its own `Trash/Instructions/` copy also
  fails; data stays protected, but the user sees a second `Switch anyway`
  prompt after already accepting (1.416).
- **`This project` can still exist after a failed archive profile write.** It
  is retried on project open, `reloadInstructions` and profile refresh, and
  the content-bearing fallback is kept if filing keeps failing. Blank legacy
  `This project` is left alone rather than turned into a blank profile.
- **Numbered profiles and extra Recycle bin copies are preferred over loss.**
  Profile filing/import uses `<name> (2)` instead of overwriting an existing
  profile; auto-filing reuses a same-named profile only when its text matches.
  A `This project` switch writes `<project> <timestamp>.txt` to
  `Trash/Instructions/`; if the trash copy succeeds but the scene write fails,
  a retry adds another trash entry. Same-second collisions get ` (2)`.
- **Failing to trash `This project` offers `Switch anyway`.** The warning
  tells the user to copy the guidance first; `Switch anyway` proceeds and
  loses it, `Cancel` leaves the chapter unchanged.
- **Profile creation times are seeded once from file metadata.** Android's
  reported creation time may reflect ctime/mtime for pre-existing files, so
  `Newest created` / `Oldest created` can only be as accurate as that first
  observation; afterwards the persisted `instruction_created` value keeps the
  order stable across edits, renames and restarts.
- **Legacy `This project` filing mutates the scene and profile list
  automatically** when a project opens or its instructions reload; this is
  intentional so guidance is not stranded as scene-only text.

### Caveats from the 1.442-1.444 audit (updated 1.445)

- **Compact `AlertDialog` action row cannot wrap.** `ui/components/AlertDialog.kt`
  puts `dismissButton` and `confirmButton` in one `Row` with fixed padding and an
  8 dp gap, unlike Material3's flow row. Current labels fit, but two long labels
  or a large system font scale can overflow or clip instead of wrapping.
- **The search category colour is keyed off its display label.** `SearchResultRow`
  uses blue only when `indicator == "Archived"` and destructive otherwise, so
  renaming that label would silently colour Archived results red.
- **Lock zoom across pages preserves the zoom ratio, not the pan position.**
  `CanvasViewport.applyRelativeZoom` centres each page after turning it when the
  lock is on; an offset panned on the previous page is not carried over.
- **The run sheet's provider list covers only providers that currently have a key/base configured.** The main `Settings → Provider` window lists every provider, and the fallback `Add provider` window lists every provider too (including the main provider and providers already in fallback) so the same provider can be added again with another model. Each fallback entry owns its model but shares the provider's API key, base URL and model-list cache; exact duplicate provider+model entries collapse (Add provider delists taken models since 1.459, while stored or direct duplicates still collapse silently). Configured-key checks still inspect the provider id, not each fallback row.

### Caveats from the 1.445-1.446 audit (recorded 1.446)

- **Long language names can ellipsize the Translated mark in Archived/Recycle
  rows.** `ProjectMeta` stays single-line to keep uniform row heights, so a long
  target language can push the trailing `Translated` text under the ellipsis.

### Caveats from the 1.447 audit (recorded 1.447)

- **Find & replace and project-list runs write a history folder even with Keep
  undo history off.** Their per-project undo steps must be written before the
  project is reopened, so `findReplaceProjects` and `recordRunUndo` create
  `<project>/history` regardless of `persistHistory`. With the setting off, a
  full close still clears history folders for projects visited that session; a
  project changed only by Find & replace or a list run and never opened keeps
  its folder on disk until it is opened and the app closes fully, or *Clear all
  undo history files* is used.
- **A close-time history write can race Find & replace.** Closing a project (or
  backgrounding with histories pending) starts an async `HistoryStore.write` of
  the old snapshot; if a Find & replace on that just-closed project writes its
  new snapshot first, the older write can acquire the `HistoryStore` lock second
  and overwrite the index, dropping the new undo entry. `HistoryStore.write`
  serializes the calls but does not order them by recency.
- **Scene save and history write are separate files.** A process kill after
  `project.json` receives the replaced text but before the history index write
  finishes can leave the replacement without its pre-replace undo entry. The
  window is milliseconds; normal edits share the same ordering.

### Caveats from the 1.449 audit (recorded 1.449)

- **A run's `undoRecorded` checkpoint can lag its history write.** `recordRunUndo`
  writes the history folder first and queues `persistRuns()` on the conflated
  run-log channel. If the process is killed after pages start changing but
  before that checkpoint lands, Resume sees the project as not yet recorded and
  appends a second undo entry for the mid-run scene; the first Undo then returns
  to that partial state and a second Undo reaches the pre-run scene.
- **A run log written by 1.448 restores without per-project undo.** That build
  stored `clearHistory` instead of `recordUndoOnRun`/`undoRecorded`; a batch
  session resumed from such a log defaults to not recording undo for its
  remaining projects. (1.448 was local-only, not published.)

### Caveats from the 1.450-1.451 audit (recorded 1.451)

- **The shared import name checks only active folders.** `newFolder(..., reserveProfile = true)` unions active `Projects/` entries with active `Instructions/` profiles; **superseded in 1.480** by parent-only project naming (`newFolder` no longer takes `reserveProfile`; the guidance profile is numbered independently by `uniqueProfileName`), so this caveat only applies to older builds/domain helper tests. **1.528 restored the shared rule** - see the name-uniqueness bullet below - so this caveat now applies only to builds before 1.528. Archived projects and trashed profiles are not counted. Importing `Project A` while an archived copy or trashed profile of that name exists still creates active `Project A` (and its `Project A (2)` profile when that name is taken), and restoring the archived/trashed copy later numbers it instead.
- **Only archives that will file a profile reserve the shared name.** (Superseded in 1.480, and the shared rule restored for every new folder in 1.528/1.551; since 1.571 profile names are checked only on a project-archive import that carries guidance, so this caveat applies only to builds before 1.528.) The check had
  run when `parsed.run.instructionsChosen && parsed.instructions.isNotBlank()`;
  `.khr`, plain-image and no-guidance imports keep project-only naming, so a
  project created that way can still share a name with an existing profile
  without pointing at it.

### Caveats from the 1.454-1.458 audit (recorded 1.458)

- **Provider fallback entries share the provider's key/base/model cache.** Only `model` is per fallback row; two Gemini entries share Gemini's API key, base URL and cached model list. Different keys/base URLs need different custom endpoint ids.
- **Exact fallback duplicates are delisted in Add provider but still collapse silently from old/direct data.** The config window hides models already used by the main provider or another fallback for that provider (the row being edited keeps its own model selectable), starts with no selection when the prefilled model is already taken, and rejects `Use "<typed>"` for a taken model. `addFallbackProvider` still ignores an exact duplicate without a notice, `updateFallbackProvider`/`effectiveChain` `.distinct()` still drops duplicates from older stored entries, and the same provider + model as the main provider can persist if already stored.
- **Old-key synchronization cannot carry the new per-entry models.** `provider_fallbacks`/`provider_order` are kept as provider-id lists for older builds, so a downgrade to 1.455/1.456 (or restoring a backup into one) loses fallback model overrides and collapses repeated provider entries. `provider_fallback_entries` is JSON in preferences; malformed JSON silently reads as an empty fallback list.
- **Provider config key field locks on blur.** Like the Settings card, an existing API key cannot be tapped to edit; paste/long-press or clear with X first. Favourite stars in the config modal persist immediately even if `Cancel` is pressed, matching the model window. Fetching `/models` uses the key/base currently typed; `ChatTranslator.listModels()` swallows failures and returns an empty list (logged only), so the modal shows the generic "No models returned" message while Gemini failures show the error; `Use "<typed>"` still selects a manual model, and fetched lists are cached only on `Select`.
- **Model search filters only loaded models plus the current draft.** It is client-side over `modelsDraft` (and `modelDraft` prepended), so a provider with no fetched list shows only `Use "<typed>"`; query does not clear after picking a row.
- **Modal height cap applies only to list-bearing `AlertDialog`s.** `UpdatePrompt` still grows to 88 % of screen height and bottom sheets to 72 % of window height; the shared 460 dp is the content cap, not the full window height (dialog chrome adds title/actions padding).

### Caveats from the 1.471 audit (recorded 1.472)

- **Repeated identical errors count as fresh notices.** Because every assignment creates a new `Notice`, repeated failures with the same text reset the banner timer instead of leaving the existing timer running. That is the intended consequence of making same-text reissue restart its banner.
- **Banner effects still have no automated test.** `BannerStateTest` covers the pure transitions and `clearIfSame` identity rule, but the Compose `LaunchedEffect` timers, tap wiring and concurrent ViewModel updates are verified by compilation and review only.

### Caveats from the 1.472 audit (recorded 1.472)

- **A notice arriving after the tap snapshot survives and shows immediately.** If a newer message or error arrives just as the banner is dismissed, `BannerState.latestMessage`/`latestError` still hold the older identities, so `dismissNotices` keeps the newer notice and its `LaunchedEffect` displays it. The banner may appear to close and reopen with the new text; this is intended so an unseen notice is not silently dismissed.

### Caveats from the 1.466 audit (recorded 1.467-1.468)

- **Fallback coverage checks are not cancellable mid-loop.** `FontProvider.coverage` iterates characters synchronously on IO; cancelling the ViewModel scope waits for the current coverage pass per query to return before the coroutine stops. It mutates no project or UI state (1.467).
- **`Continue with fallback font` no longer trims those boxes.** It proceeds with the replacement and leaves the frame untouched so a later deselect/editor close can trim with the real font; the button wording means “continue with fallback rendering”, not “trim using fallback”.
- **A missing stack face is treated as unavailable without attempting a download.** `unresolvedFallbackFont` stops at a missing library/local stack face and lets the primary font download loop finish first; the prompt may name a face that could have been downloaded, and the user gets only `Continue with fallback font` / `Cancel`.
- **Only the first unresolved fallback face is listed per layer.** Later missing stack candidates are not added to the prompt; distinct labels are deduplicated.
- **A failed primary font skips trimming even if the stack could render the text.** `isFontMissingForReplace` treats the layer font as required; failure adds the layer to `unavailableLayerIds` before fallback resolution.

### Caveats from the 1.465 audit (recorded 1.465-1.466)

- **Font downloads in Find & replace are not stoppable.** `downloadFontForReplace` posts a non-stoppable activity entry, matching the existing `ensureFont` behavior; there is no cancellation handle for a font transfer.
- **Font preparation and the prompt have no automated test.** The pure `replaceProjectText`/`replaceOccurrences` rules are JVM-tested (`FindReplaceProjectTest`, `TextReplaceTest`), but the ViewModel font-stack resolution, `FontLibrary.ensure` path, busy guard and Compose prompt are verified by compilation/review only.
- **Canceling after a partial font download keeps successful faces cached.** Project data, boxes, history and replacement are untouched, but a face already fetched stays in `Lemon MTL/Fonts`; this is intentional shared-cache behavior.

### Caveats from the 1.459-1.460 audit (recorded 1.460)

- **Cancel vs scrim/Back is asymmetric.** Only the explicit Cancel buttons in the Add provider list/config close all provider modals to Settings; `AlertDialog.onDismissRequest` (system Back, predictive back/swipe and scrim tap) steps back one window (config -> provider list -> fallback). Cancel/Back on an edit-existing-fallback config still returns to the fallback window, not Settings.
- **Taken-model delisting is UI-only and case-insensitive.** The filter compares lowercased model names in `ProviderConfigDialog` and uses `settings.geminiModel` plus other fallback entries for the same provider; the repository still drops exact duplicates with `.distinct()` and `addFallbackProvider` still ignores repeats without a notice, so old/imported entries or direct VM updates can still be dropped silently. An already-stored fallback equal to the main model keeps its model selectable when editing that row. If the initial prefilled model is taken it starts blank, and when all fetched models are taken the notice only appears after fetch is ready.
- **Cancel/Back split and red Disable fallback have no automated tests.** `ProviderAddDialog`/`ProviderConfigDialog` now require both `onCancel` and `onBack`; the SettingsScreen transitions, taken-model filter and `Disable fallback` colour (`colors.destructive` versus `colors.primary`) are verified by compilation and code review only. A future caller passing the same lambda for both would collapse the Back distinction.
- **The fallback background-window rules are split across callbacks.** Closing all provider modals from Add provider Cancel sets `configAdding`, `configEntry`, `configProvider`, `showAddProvider` and `showFallback` independently; a future new provider modal state must also be reset there or Cancel can leave a window behind.

### Caveats from the 1.489-1.491 audit (recorded 1.491, trimmed 1.492)

- **Restoring one child of a group leaves the group behind, potentially empty.** The child moves to `Projects/` root (as existing group semantics prescribe), while the group folder and its `.group.json` stay in `Archived/` or `Trash/Projects/` as a `0 projects` entry until the group itself is restored, disbanded or deleted forever.
- **Previewing still writes app preferences, not just reads.** `selectPage` always calls `rememberPage`, so flipping pages in a read-only preview writes `last_page_<projectId>` in preferences (feeding the existing `last_page` accumulation debt), and a later restore opens on the previewed page. Run remains tappable in the preview and only reports the read-only warning on use, matching the background-run read-only behaviour; Export is allowed from a preview (1.522), since it only reads the project and writes under `Exports/`, while a project a run is writing refuses both. An export from a preview carries the group folder when the entry sits inside an archived or trashed group (1.523): its parent folder names the group.
- **A preview open runs asynchronously and is not tied to the dialog.** `openReadOnlyFolder` launches on `viewModelScope`; dismissing the project list/dialog before the read finishes can still open the preview once the read returns.
- **These flows have no new automated tests.** Move-to-archived-group, Archived/Recycle bin group drill-down and state preservation, read-only preview and the dark-theme dialog text fix are verified by compilation, existing JVM tests and device checks only.

### Caveats from the 1.492-1.494 audit (recorded 1.495)

- **A read-only project's history could be cleared on app close (fixed in 1.495).** `onCleared` cleared the history folder of `_state.value.project` whenever `persistHistory` was off, and a preview's folder resolves to `Archived/` or `Trash/`, so quitting from the pages drawer while previewing deleted that project's saved undo steps. It now skips a read-only open project, as `shutdown` already did.
- **The project search lives in memory only.** `listField`/`listSearching` are `remember` in `LemonApp`: opening a project or a group and coming back keeps them, but an activity recreation (rotation, process death) resets them. Inside a group an active query keeps filtering its projects, and `Create` stays disabled until the X is pressed (that is the requested "only the X ends the search" rule, 1.494).
- **`childArchivedAt` is keyed by a child's folder name.** Renaming a project inside an archived group leaves the old key, so its row falls back to the group's archive date; a later project that reuses that folder name inherits the old stamp.
- **An entered group's child list is cached while its window is open** (`loadedGroupPath`). A change made elsewhere - a background action, another window - shows only after the back link and re-entering the group.
- **Search-result group taps have no automated test.** The 1.493 behaviour (a group result opens its window inside the group, a project result opens the read-only preview) is verified by compilation and device checks.

### Caveats from the 1.496 audit (recorded 1.496)

Recorded, not scheduled: fix one only when its area is next touched. The
fallback source list itself is guarded by the size and SHA-256 check on every
attempt, so a wrong fallback is rejected rather than installed.

- **The fallback loop is tested only end to end on a device.** `ModelFallbackTest` covers the 404 → wrong hash → good source path and monotonic progress on an emulator, and `ModelSourcesTest` covers URL resolution. Resuming across sources and cancelling between them are still verified by reasoning only.
- **Progress can stall after a source switch.** The reported percentage is monotonic, but `done + written` restarts at the failed source's length, so the bar waits at the old value until the new host passes it. Because `total` counts each entry once, a retried entry can also make it jump ahead. It is a hint, not a measure.
- **The `.part` file is shared between hosts, deliberately.** Resuming on the next source is what makes fallbacks worth having, so do not delete the part on a host switch; the final SHA-256 is the guard. If a fallback ever drifted to different bytes under the same name, the resumed file would mix hosts and be rejected at the end, costing a full re-download. A host serving a complete but wrong file also discards the previous host's partial.
- **Two path encoders can drift.** The app encodes with Kotlin's `URLEncoder` (`+` turned into `%20`), the manifest validator with `encodeURIComponent`, and the two disagree on `! ' ( ) ~ *`. Every current path is plain ASCII, so they agree today; a future path with those characters would make the validator's printed URL differ from the requested one.
- **A fallback `{repo}` without `path` reuses the primary's file name.** The validator accepts it, which is only correct when the upstream happens to use the same name.
- **An HTTP error is not retried on the same host.** `fetch` returns on any non-2xx (a 429 or a 503 included) and the next source is tried; if every source is unhealthy the download fails without a second attempt at the mirror. Network exceptions are still retried with backoff.

### Caveats from the 1.496-1.497 audit (recorded 1.497)

- **A local base drops an entry's `path` as well as its host.** The local branch builds an empty source, so the file is looked up as `entry.file` under the local base; no entry has a top-level `path` today. The drop is deliberate (a flat local folder is the common layout), but the local-test paragraph in the build section names only `repo`/`base`.
- **The local model server cannot exercise resume.** `tools/model_server.mjs` always answers 200 with the whole file and never a 206, so the "keep the part and resume on the next source" path cannot be tested through `-PmodelBaseUrl`; it needs a Range-aware server.

### Caveats from the 1.496-1.499 audit (recorded 1.499)

- **A dead network costs more now that one file has four sources.** `fetch` retries network exceptions three times per source with backoff, and each attempt can wait out the 20 s connect timeout, so with nothing reachable one file can take minutes to report failure instead of about a minute. Nothing is wrong when a source answers; it is the offline worst case.
- **The GitHub and GitLab release copies are kept by hand.** A model add or update must be re-uploaded to both `models` releases, and the GitLab project (README included) is mirrored manually. A stale copy simply fails its hash check and is skipped, but nothing keeps the copies in step with Hugging Face or with each other.
- **The models repository's README is a summary, not a copy, of the attribution table here.** It keeps each upstream and licence, but notes like the Manga109 training-data terms on the layout model live only in this repository.

### Caveats from the 1.500-1.503 audit (recorded 1.504)

- **`Deselect all`'s 500 ms hold is only reachable while a row here is ticked.** The button reads `Deselect all` only when the current level has a tick, so ticks kept in another group cannot be cleared from here with the hold; go back to their level. Accepted: the hold is a convenience, and a global clear would need a count across levels.

### Accepted for now (reviewed 1.225)

Real debts, kept on purpose and not scheduled. Their detail is in *Known
debts*; fix one only when its area is next touched:

- The project-wide minimum-size action runs on the main thread, so a
  chapter-sized project can block the UI for seconds.
- `last_page_<projectId>` preferences accumulate: a few bytes each, never
  cleared when a project is deleted or archived.
- `MainActivity.onStop` can block the main thread for up to ~4 s (two 2 s
  joins and a synchronous write); it loses nothing.

### `.khr` losses, accepted (reviewed 1.225)

The `.khr` export is koharu's format, not a backup; the project zip is the
lossless path and the export sheet says so. Do not "fix" these without the user
asking; a perfect round trip would need koharu to share this app's layout.

- **A crop-pinned box returns fixed.** `fit` has `shrink`/`none`, no "auto-fit
  at this size"; a crop writes `none` and reads back as a fixed layer.
- **An arbitrary angle returns 0°.** `transform` snaps to a quarter turn
  within 0.5°; a 5° box is written with an identity matrix.
- **The text can re-wrap and move inside the same frame.** The translation is
  one string; the app's auto-wrapped breaks are not stored, and koharu lays the
  text out with its own metrics, line height and shaping. `style.align` is
  written, so horizontal alignment survives; the vertical placement can shift
  with the line count.

### Kept as they are (reviewed 1.229)

- **Existing duplicate profiles are not merged.** A `Default` + `Default (2)`
  left by the old migration bug stays until one is deleted; deleting it now
  sticks.
- **A rename onto a taken name does not merge.** The active profile and the
  open chapter follow the numbered name (`Default (2)`), not the existing
  `Default`.
- **An old scene gains the crop fix on its next mask.** A scene written before
  1.226 has no `maskBox` and falls back to the box; a page already cropped
  before the fix keeps the old behaviour until detection, masking or a `.khr`
  import stamps the frame.
- **A text-box-scope fill and cleanup now use the hidden detector box**
  (1.425). `inpaintLayers` builds its ink fallback and trim from
  `detectionBox` (`maskBox ?: box`), and `withCleanupBoxes` stamps the same
  hidden box, so a cropped or bubble-sized visible box no longer leaves the
  source lettering outside the fill or the cleanup area. Scenes with no
  `maskBox` (hand-drawn boxes, pre-1.226 scenes) still fall back to the current
  box. The old 1.225 page-scope redo repair is therefore no longer needed for
  this case.

### Guidance copy, accepted (reviewed 1.232)

- **One copy attempt per process.** The instructions card's *Retry* forces
  another; a profile switch not retrying is deliberate, so a failing disk does
  not pause every switch.
- **A persistent failure stays pending.** There is no permanent skip, so
  freeing space and retrying still works.
- **~400 ms on a failed load.** Two attempts with a 200 ms pause, on IO,
  serialized; rare and not worth changing.
- **`.part` cleanup removes any `*.part` in `Instructions/`.** The folder is the
  app's; a user file with that suffix is unlikely.
- **The failure UI is not device-tested.** The line is one composable and both
  call sites pass the state; faking a pending copy would need more machinery
  than the line.

### Caveats from the 1.525-1.538 audit (recorded 1.538)

Fixed in 1.539/1.540: instruction profiles are locked for running/queued runs
and exports; `renameGroup`/`renameTargets` check read-only children; restore,
adopt, recover, forget and empty-bin rows publish folder/profile locks; the
combined snapshot was replaced by literal per-profile backups (see the 1.540
caveats below). The remaining caveats stand.

- **Paused/queued ETA can name the wrong job.** `RunProgressHeader` takes the
  first entry with progress > 1 % among RUNNING, PAUSED and QUEUED in list
  order. An older paused run above a newer running export/import makes the
  header show the paused run's frozen ETA.
- **`Download defaults` keeps the defaults selected if the metered prompt is
  cancelled.** `requestDefaultModelDownload` applies `applyDefaultModels()`
  before the metered-data dialog; dismissing the dialog leaves the default
  choices selected but not downloaded.
- **Default-missing counts follow `autoFitToBubble`.** `StageModels.defaultFiles`
  counts the default bubble detector only while auto-fit is on, so with the
  toggle off a missing default bubble file does not trigger the
  `Download defaults` branch, though `Use defaults` still switches
  `bubbleModel` to the default.
- **A list import locks only the CSV targets known at start.** `importProject`
  computes CSV target locks from the current project snapshot plus the open
  group; a target matched differently after the import starts (or outside that
  snapshot) is not locked while the import runs.
- **A quick list action blocks Undo/Redo.** Since 1.534 every tracked list
  operation is a RUNNING activity row, so `UiState.busy` is true for its
  duration and the title's undo/redo arrows dim until it finishes. (The
  1.534-era `Finished in 0 seconds` caveat was fixed in 1.539.)

### Caveats after the 1.542 docs audit (updated after 1.544 fixes)

Fixed in 1.543: `selectInstructionProfile`/`newInstructionProfile` now check
the active profile lock; `sweep()` removes stale page images (keeping current
pages and saved history images); profile backups moved to the project's
`Instructions/` folder and other root `.txt` files are preserved;
`duplicateGroup` checks read-only children; `moveProjectsToArchivedGroup` locks
the destination archived group's folder path; export restores reload the
profile cache; `ModelBanner` copy matches its buttons; single-page delete and
project rename from the list post tracked activity rows.

Fixed in 1.544: a failed legacy root backup migration keeps the root file until
the new `Instructions/` copy exists; legacy root backups of dropped profiles are
removed when the previous scene or saved undo history names the profile or the
root file matches a live profile name; old combined snapshots are cleaned only
for the current and previous project names; `emptyTrash` locks
`Trash/Projects` itself; the guidance-trash actions lock `Trash/Instructions`,
the `emptyInstructionTrash` action reads the real folder instead of the cached
list, and `forgetInstructionProfiles` posts a tracked activity row; folder lock
keys are canonicalized; the `ModelBanner` copy during a download no longer names
hidden buttons. (1.545 replaced the name-only live-profile match with a
byte-identical check, stopped auto-deleting old combined snapshots, and replaced
canonical lock paths with lexical normalization; 1.546 stopped deleting root
`.txt` files by known profile name altogether and required identical bytes to
remove a current profile's root copy - see the 1.544 audit section below.)

Accepted in 1.544 (user decision: ignored and recorded):
- **`Set as translated` / `Set as not translated` still bypass run locks**
  (intentional): `setProjectTranslated`, `setProjectsTranslated`,
  `setGroupsTranslated` and `setEntriesTranslated` publish locks but do not
  call `blockLocked`; `setGroupsTranslated` and `setEntriesTranslated` also skip
  `blockReadOnly` for group children (the project-scoped calls check
  `blockReadOnly` for their own ids). They write only the manual translated
  mark (scene metadata or `.group.json`). `duplicateGroup` and
  `duplicateProject` do block both.
- **Page-image sweep runs on project open, not at delete time.** A deleted
  page's image stays until the project is next opened and no saved undo history
  references it; current pages keep any image matching their page id (including
  an old-shape name). `HistoryStore` collects `imageFile` names so saved undo
  entries keep their artwork. Accepted as-is; the image is unreachable until
  then and costs space only.

### Caveats after the 1.544 audit (fixed through 1.546; residual notes)

Fixed in 1.545:
- **Read-only previews** skip profile restore as well as `touch`, history and
  sweep. The 1.544 audit note saying previews still ran sweep/history was wrong:
  `openProject`'s `if (readOnlyOpen)` branch already skipped them; only
  `restoreProfilesNow` wrote into `Instructions/`, and that is now skipped too.
  A preview with a missing named profile uses live profiles only until the
  project is restored or opened normally.
- **Trash locks**: pure trash-root paths for lock keys, lexical path
  normalization with no filesystem IO, trash-root display names `Recycle bin` /
  `guidance Recycle bin`, and no profile-name lock on
  `restoreInstructionProfiles`.
- **Guidance Recycle bin**: the dimmed `Recycle bin…` button stays clickable
  (refresh then open) and `InstructionTrashDialog` refreshes on open, so a
  stale-empty cache can no longer block it.

Fixed in 1.546:
- **Save and sweep no longer delete root `.txt` files by profile name.**
  Dropped-profile backups, old combined snapshots and user files stay in place
  through `save`/`sweep`. A current profile's legacy root backup is removed
  only when the `Instructions/` copy exists with identical bytes (1.544,
  1.546), and a root `.txt` byte-identical to a live profile is removed as a
  duplicate (1.545). `knownProfileNames`, `sweep(..., keepProfiles)` and
  `HistoryStore.Stored.profiles` were removed, so `sweep` again deletes only
  cleanup/masks/page images/textboxes. In-app profile deletion/rename calls
  `removeProfileBackups`, which now removes a root `.txt` only when it matches
  the project's `Instructions/` backup or the project scene/history names the
  profile (1.551).
- **Old combined snapshot recovery** reads only the exact
  `<project name> profile.txt` for the current project/folder name; old renamed
  snapshots are no longer used as guidance.
- **Guidance restore serialization**: `restoreInstructionProfiles` runs under
  `instructionWrites`, the same mutex as Settings profile creation/rename, so
  two actions cannot choose the same free name concurrently.

Residual:
- Legacy root backups differing from live profiles and old combined snapshots
  stay in project roots as user/recovery files.
- `folderLockKeysFor` normalizes `.`/`..` lexically; symlink aliases are not
  resolved (app paths share one storage root).

### Caveats after the 1.525-1.550 audit (fixed in 1.551; #13 accepted)

Fixed in 1.551:
- **History recovery stores the current scene.** `HistoryCodec.Index` carries
  `current`; `HistoryStore.write` saves the current scene snapshot, and
  `latestScene` returns it before falling back to undo/redo for older folders.
  If recovery mints a new project id, `HistoryStore.reassignProject` rewrites
  every entry and the current snapshot under the new id/name.
- **Adopt finds and recovers damaged folders everywhere.** `adoptablesInside`
  now flags `pages/` folders as damaged in groups and entered containers; the
  Adopt window uses one `adoptOrRecover` activity row for mixed selections,
  reports failures instead of Done `Adopted 0 projects`, and labels damaged-only
  actions `Recover`.
- **Global shared-name uniqueness is enforced on every folder path.** Duplicate,
  duplicate group, move/ungroup/disband, trash/archive restores, group restore
  children, adopt and group create/rename all use `uniqueProjectFolderName` or
  `uniqueDuplicateName`; existing old duplicates are left alone.
- **Result-row Undo uses exact folder paths.** `delete`/`archive` return the
  moved folder; the Undo action reads the bin/archive directly and restores only
  entries at those paths, avoiding older same-named entries and the refresh
  race.
- **Read-only previews never restore live profiles.** `runWith` skips profile
  restore for read-only projects, and preview exports pass
  `restoreProfiles = false` so `ExportManager.guidanceOf` reads backup bytes
  without writing `Instructions/`.
- **Format-2 side files are validated and bounded.** `SceneFiles.isSafePageId`
  is checked on project read, archive import, history decode and textbox access;
  `SceneSplit.readTextBoxes` refuses files over 8 MB.
- **SceneSplit writes the scene before deleting stale side files.** Stale
  textboxes and dropped profile backups are deleted only after `project.json`
  commits; only files named by the previous scene's profile slots are removed
  from `Instructions/`, preserving unrelated user `.txt` files.
- **`removeProfileBackups` verifies root files.** A root `.txt` is removed only
  when it matches the project's `Instructions/` backup or the project scene or
  saved history names the profile.
- **Pages-only recovery reattaches profile slots.** `SceneSplit.write` saves
  `.profile-slots.json` beside the backups; `rebuildFromPages` reads it (or
  falls back to backup file names) so named profile slots return and missing
  live profiles restore on open.
- **Profile restore is serialized and uses a unique temp file.**
  `SceneSplit.restoreProfileBackup` uses a unique temp file, and
  `ProjectRepository` serializes backup restores with profile writes under
  `profileFileLock`.
- **Replacement joins the async history load.** `confirmReplaceImages` joins
  `historyLoadJob` before taking its history snapshot; `openProject`/`closeProject`
  cancel stale load jobs.
- **Replacement leftovers are cleaned.** `sweep()` handles `.replace-*.tmp`
  files in `pages/`: staging files are deleted, and a backup is restored when
  the scene still has the old image revision or removed once the scene saved
  the new one (1.551, refined 1.552); `ImportRepository.pruneReplacementCache()`
  runs at startup as well as on each preparation.

Accepted in 1.550 (user decision: ignored and recorded):
- **Replacement's predicted output size can differ by one pixel for odd
  oversized sources.** `prepareReplacementPick` computes `outputSize` from the
  original bounds while `encodePageImage` first decodes with a power-of-two
  `sampleSize` and then scales; rounding can differ by 1 px, so the
  confirmation's `dimensionsDiffer`/`canScale` can be off by a pixel for an
  oversized image.

### Caveats after the 1.572 review (recorded 1.572)

- **Disbanding a group whose child project has the group's name leaves the
  project `(2)`.** `disbandGroup` moves children to root while the group folder
  still occupies that root name, so a child project `Sekai` of group `Sekai`
  lands as `Sekai (2)` even though the group folder is deleted right after.
  Accepted as is (user decision, 1.572).
- **Importing a project archive with guidance can show `(2)` because of a
  guidance profile.** Only that import path makes the project folder avoid
  active `Instructions/*.txt` names, so an existing `Sekai` profile turns an
  imported `Sekai` (with guidance) into `Sekai (2)` and its filed profile into
  `Sekai (2)` even when no project or group is named Sekai. Accepted as is
  (user decision, 1.572).

### Caveats after the 1.569 review (recorded 1.570)

- **No automated test covers the profile-collision rename/restore path.**
  `renameGroup`/`restoreDisbandedGroup` tolerating a same-named guidance
  profile is verified by the other unit tests, release build, install and code
  review only. Accepted as is (user decision, 1.570).

### Caveats after the 1.567 review (recorded 1.567)

- **Provider-wide translation failures give translation up immediately.** With
  `Skip failed pages` on, a 401/403/404 skips translation for the rest of the
  run at once instead of waiting for the 3-page streak; with the switch off it
  stops the run. Accepted as is (user decision, 1.567).
- **Failure streaks and given-up stages are in-memory only.**
  `RunSession.stageFailures` is not written to the run log, so a paused session
  restored after a process kill starts a fresh streak; Resume retries the
  missing stages anyway. Accepted as is (user decision, 1.567).

### Caveats after the 1.564 review (recorded 1.564)

- **Ungroup Undo needs the original group to still exist.** If the group was
  renamed, disbanded or deleted between ungrouping and tapping `Undo`, the move
  back fails with the existing error notice.
- **Disband Undo falls back when the original group name is taken by another folder or a project
  is missing.** If another group or project folder now holds the original name, the
  restored group gets a numbered name (a same-named guidance profile does not
  block it, 1.569); if a project was deleted or
  moved away after disband, it is reported missing and the rest still comes
  back. A project move that fails midway can leave the restored group holding
  only the projects that moved. Accepted as is (user decision, 1.564).

### Caveats after the 1.561 audit (recorded 1.562)

- **`completedPlans` is in-memory only.** A session restored from the run log
  after a process kill shows plans that already finished as `Paused` until
  Resume passes them and clears them; the projects stay editable while paused.
  Accepted as is (user decision, 1.562).
- **A plan with a failed page stays `Running` and locked until the batch ends
  or pauses, and `completePlan` refreshes the list outside the repository
  lock.** The lock is intentional because Resume may retry that plan; the
  refresh's `projects.list()` read can briefly show a list row mid-save, with
  no data effect because opening a live project reads under the repository
  lock. Accepted as is (user decision, 1.562).

### Caveats after the 1.560 review (recorded 1.560)

- **Partial OCR only marks the page; it does not pause or retry the run.**
  `Page.OCR_PARTIAL` keeps the failed boxes' previous text and shows
  `OCR stage partially failed`, but the page still counts as OCR-finished for
  the session and the run continues; retrying the failed boxes is a manual OCR
  rerun, and a complete OCR, Detection or `Dismiss error` clears the mark.
  Accepted as is (user decision, 1.561).
- **The batch confirmation does not spell out what the stages overwrite.**
  The dialog only says each changed project keeps its own Undo step. Detection
  replaces the whole page analysis (boxes, translations, mask and cleanup
  overlay); OCR clears the translation of every visible targeted box even when
  the recognised source is unchanged, so an OCR-only run or one where
  Translation is skipped (no usable provider) or fails leaves them blank;
  Inpainting replaces the cleanup overlay; Translation overwrites translations.
  Per-project undo exists, but with *Keep undo history* off, a batch-run
  project's undo folder is cleared when the app fully closes after that project
  has been opened (`onCleared`). Accepted as is (user decision, 1.560).
- **Resuming a paused run can overwrite edits made while paused, and an older
  paused session can replace a newer run's pages.** `StageMerge` compares
  against the page at the start of the resumed stage, so a source, translation
  or layout edited while paused is treated as the baseline and overwritten by
  the resumed stage. A paused session holds no lock: a new run can start on the
  same project, and resuming the old paused session later re-runs its
  unfinished stages (Detection replaces the whole page) over the newer pages
  with no new undo entry because `undoRecorded` already names the project.
  Accepted as is (user decision, 1.560).

### Caveats after the 1.555-1.556 audit (recorded 1.559)

- **Existing saved old default models stay old.** `SettingsRepository.model`
  returns a stored `model_<id>` over `Provider.defaultModel`, so the 1.555
  default changes affect fresh/unset installs only; a saved old default (for
  example `grok-2-latest`) stays until changed manually in Settings → Provider.
  The old-default migration tried in 1.557-1.558 was reverted in 1.559 as too
  much machinery for the convenience; fallback rows with old models stay old
  for the same reason.

### Caveats after the 1.551 review (fixed in 1.552; #9 and #10 left as recorded)

Fixed in 1.552:
- **Container recovery moves the folder out to the root.**
  `ProjectRepository.recover(..., toRoot = true)` moves a damaged folder from an
  entered container to `Projects/` under a unique name before recovering (and
  puts it back if nothing could be rebuilt); `adoptOrRecover` passes `toRoot`,
  and the row `Recover` in an entered container routes through `onAdoptToRoot`.
- **Blank profile slots no longer compare as `Default.txt`.** `sceneNames` in
  `removeProfileBackups` and `HistoryStore.referencesProfile` only compare
  non-blank profile fields.
- **Profile backup cleanup shares `profileFileLock`.** `removeProfileBackups` is
  synchronized under the lock, and the view model wraps rename/delete plus
  backup cleanup in `withProfileFileLock`, so a concurrent restore cannot
  recreate a removed profile in between.
- **Case-only group rename keeps the case change.** `uniqueProjectFolderName`
  excludes the renamed folder from the group-name set too.
- **Restore renames rewrite saved history.** `restore`, `restoreArchived` and
  `restoreGroupFolder` reassign history names when the restored scene is
  renamed; `HistoryStore.reassignProject` drops a history folder it cannot
  cleanly rewrite instead of leaving old ids/names.
- **A blank profile-slot manifest is still a manifest.** `SceneSplit.write`
  always writes `.profile-slots.json` (even with blank slots), and
  `readProfileSlots` only falls back to `.txt` names when the manifest file is
  absent, so a preserved user `.txt` is not adopted as a profile slot.
- **Archive history carries the current-scene snapshot.**
  `ExportManager.writeHistory` writes the exported scene as `index.current`, and
  `ImportRepository.adoptHistory` rewrites and keeps it.
- **A killed replacement backup is restored or removed by revision.**
  `installPageImage` names the backup with the new image revision and target
  file name; `sweep` restores it over the target while the scene still has an
  older revision, and deletes it only once the scene saved the new revision.
- **Release-note indentation rule matches the files.** Project `AGENTS.md` now
  says two-space indented descriptions, matching `RELEASENOTE.md`,
  `CHANGELOG.md` and the global rule.

Left as recorded in 1.552 (not fixed):
- **Stale backups are never cleaned after a missing/corrupt previous scene.**
  `SceneSplit.write` only deletes `.txt` files named by the previous readable
  `project.json`; if that scene is missing/corrupt (e.g. after recovery), old
  backups not named by later scenes linger in `Instructions/`. Conservative, but
  the folder can keep orphan backups indefinitely.
- **Mixed Adopt/Recover copy stays Adopt.** For a mixed selection the
  confirmation title/button still read `Adopt selected?`/`Adopt` while the body
  says it will recover damaged projects; an all-damaged pass that throws reports
  `Could not adopt the folders`. Minor wording only.

### Caveats after the 1.553 audit (fixed in 1.554; #2 and #3 recorded, ignored)

Fixed in 1.554:
- **A long known prefix plus a short key no longer reveals almost all of it.**
  `keyIndicator` now requires at least four hidden characters after the prefix
  (`clean.length - prefix.length >= 12`); a shorter remainder falls back to the
  unprefixed four-character form (e.g. `sk-ant-api03-123456789` shows
  `sk-a...6789`). Tests cover the 12-character boundary and shorter fallbacks.

Left as recorded in 1.554 (ignored, per user):
- **`Choose models` overwrites the remembered Settings tab.** `LemonApp`
  persists `settingsTab = PIPELINE` before opening Settings from the
  missing-model banner, so clicking the banner and backing out without
  changing tabs forgets a previously remembered Fonts tab.
- **A new provider prefix needs a code update.** The fixed `KEY_PREFIXES` list
  in `ApiKeyField.kt` is deliberate (so body hyphens/underscores never misfire),
  but a key with a new prefix shows the unprefixed four-character form until
  its prefix is added to that list.

### Caveats after the 1.549 audit (fixed in 1.550; #4 accepted)

Fixed in 1.550:
- **A same-name overwrite keeps the old bytes until commit.**
  `installPageImage` copies any existing target to a hidden backup before moving
  the staged replacement into place, and `rollbackPageImage` restores that
  backup (or deletes a new target) on scene/history failure; the backup is
  deleted only after both saves succeed.
- **Saved-history rewrite is part of the replacement transaction.**
  `confirmReplaceImages` joins any pending history write, writes the rebased
  snapshot after the scene save with retries, and rolls the scene and image
  files back when the write still fails. Residual: if the scene rollback itself
  also fails, the new artwork is kept and history is rebased only in memory,
  with a visible failure notice and `historyDirty` set.
- **Unreadable picks are refused before the confirmation.**
  `prepareReplacementPick` reads each picked image once (complete-image check,
  bounds decode, cache copy), and `prepareReplacePageImages` raises an error
  naming the unreadable files instead of opening the dialog; the cache copy is
  discarded on cancel/failure/close and after confirm, so the provider URI is
  not reopened at Replace.

Accepted in 1.549 (user decision):
- **Aspect-ratio tolerance is 1%.** `PageScale.sameAspect` accepts ratios within
  1%; boxes use separate x/y scales and typography uses their average, so a
  slightly non-proportional image can be scaled with minor distortion. Use a
  tighter/exact ratio test if that matters.

### Caveats after the 1.547 audit (fixed in 1.549; #3 accepted)

Fixed in 1.549:
- **Replacement saves the scene before deleting old files.** Files are written
  first; `projects.updateScene` updates/saves `project.json` in IO, and old
  files are deleted only after that save succeeds. `replacingImages` refuses
  `openProject`/`closeProject`/`shutdown` while the work runs; on save failure
  new differently-named files are removed and the old files stay.
- **Undo history is rebased.** Existing undo/redo entries, `sessionHistory`
  and any saved history are transformed with the same new page metadata (and
  scaling) so Undo/Redo cannot put old width/height/imageFile/boxes back over
  the replaced artwork.
- **Same-ratio scaling is offered.** Replacement picks are read and cached
  before the confirmation, and when every differing image has the same aspect
  ratio the confirmation offers `Scale boxes and typography` (default on) and
  `PageScale.scaled` scales page-pixel coordinates, font sizes and border
  widths.

Accepted in 1.549 (user decision: ignored and recorded):
- **Bulk mapping is a filename heuristic.** When picked files do not match page
  ids or unique labels, natural order is assigned; a wrong order is caught only
  by reading the confirmation list (no thumbnails). Count mismatches are
  refused, but a same-count wrong order applies if confirmed.

### Caveats after the 1.540 literal profile backup and lock pass (recorded 1.540)

- **A backup holds the last saved profile, not an unsaved edit.** Backups are
  copied from `Instructions/` when a project's scene saves. A profile edited in
  Settings after that last save (or edited outside the app without saving the
  project) is not in the backup until the next scene save; deleting the live
  file externally restores the last saved copy. A Settings-following chapter's
  active Settings profile is never backed up; only profiles the project names
  are (`instructionsProfile`, and a distinct `instructionsProfile2`). An
  own-guidance chapter with only primary text has no backup.
- **Restore on open runs synchronously.** `openProject` copies missing named
  profiles back and calls `loadInstructions()` on the main thread (small files,
  but slow shared storage can delay opening); runs, exports and restored runs
  use the suspend/IO paths `restoreProfilesFor` and `ExportManager.guidanceOf`.
  An export's restore writes to `Instructions/` on its IO thread and now
  reloads the profile cache after the export (1.543); profile backup restores
  use a unique temp file and are serialized with profile writes (1.551).
  Opening an archived or trashed read-only preview skips the restore (1.545),
  and Run/Export on a preview also skip it (1.551), so it cannot write a
  profile into `Instructions/`; a preview export reads the backup bytes only
  for its guidance. A missing named profile falls back until the project is
  restored or opened normally.
- **Old combined snapshots are not migrated.** A project saved by 1.534-1.539
  has `<project name> profile.txt` but no literal profile backup; if its profile
  is already missing on upgrade, restore finds no backup and the old fallback
  applies until the project saves with the live profile (opening it normally
  does). Old snapshots are no longer deleted automatically (1.545) and remain
  in the root as recovery copies; recovery reads only the exact snapshot named
  for the current project/folder (1.546).
- **Deleting or renaming a profile removes its backups across active, archived
  and trashed project folders** (not stray/adoptable folders, which have no
  scene yet) from both the project `Instructions/` folder and a verified legacy
  root copy; an unrelated root `.txt` is kept (1.551). A failed removal is not
  reported separately; a later open could then restore the old profile from its
  remaining backup.
- **Folder/profile lock edges remaining after 1.546.** Batch export locks folder
  paths only for selected projects present in `_state.value.projects`. (1.543
  fixed `moveProjectsToArchivedGroup` folder-path locking and `duplicateGroup`
  read-only checks; 1.544 fixed the `emptyTrash`/`emptyInstructionTrash`
  cached-list gaps by locking the trash folders, serialized guidance-trash
  actions on `Trash/Instructions`, made `forgetInstructionProfiles` a tracked
  row, and canonicalized folder lock paths; 1.545 replaced canonical lock paths
  with lexical normalization and pure trash-root paths, named trash-root locks
  `Recycle bin`/`guidance Recycle bin`, and removed the profile-name lock from
  `restoreInstructionProfiles`; 1.546 serialized restore with `instructionWrites`;
  translated-mark actions stay intentionally unlocked.)
- **Provider swap covers the main-selection paths only.** `updateSettings`,
  `selectProvider` and `saveProviderConfiguration` swap the old primary into
  the matching fallback slot; adding/editing a fallback that matches the main
  candidate is still delisted by the config UI only, old/direct duplicate
  entries still collapse in `setProviderSelection`/`effectiveChain`, and the
  swap also applies while fallback is disabled (stored rows move even though
  they are not in the active chain). The pure rule is JVM-tested in
  `ProvidersTest`; the three VM wiring points are verified by compilation and
  code review only (no device test).
- **The Remove brush records its area in the stored mask (1.542).** After a
  successful manual fill, `vm.removeRegion` unions the stroke boxes into the
  page's mask with `MaskPainter.paint`; the red wash then appears over that
  area when the mask layer is shown, and page Inpainting sees those mask cells
  inside text boxes (outside boxes still trimmed). A failed or no-op fill
  leaves the mask alone. One Undo restores both cleanup and mask.
- **Brush paints cleanup and mask (1.541).** Selecting Brush no longer previews
  the mask layer; a Brush stroke paints the cleanup overlay and adds white to
  the page's mask (creating a half-page mask if none exists), matching the
  eraser clearing both. Mask wash appears only with the mask eye or eye card;
  page Inpainting still trims the mask to text boxes, so brush mask outside
  boxes is ignored there. `cleanupRowOpen` still hides the page-bar eye card
  only for Eraser/Remove.
- **Selection-aware footer labels use the visible ticks.** `Adopt selected`,
  `Restore selected` and `Delete selected` appear while the window's own tick
  set is non-empty and confirmations count those ticked entries; clearing ticks
  brings back `Adopt all`, `Restore all` and `Empty bin`. A row menu's batch
  actions keep their separate ticked-row rule.

### Caveats after the 1.539 fixes (recorded 1.539)

- **Profile locks cover runs and exports only.** A RUNNING/QUEUED run locks
  `profile:<name>` for every plan and export locks the primary/secondary
  profiles it reads; profile edits, rename, delete, restore and forget refuse
  while one is locked. Paused jobs lock nothing; switching a profile reference
  is allowed; Find & replace, imports and list operations carry no profile
  locks. A refused profile edit leaves the editor draft unsaved (retry after
  the job ends). Since 1.544 guidance-trash actions lock `Trash/Instructions`
  and `forgetInstructionProfiles` posts a tracked row (1.540 added the row for
  `emptyInstructionTrash`); 1.545 removed the profile-name lock from
  `restoreInstructionProfiles`, and 1.546 serializes restore with
  `instructionWrites`.
- **Profile locks name the Settings active profile at plan/export start.**
  Switching Settings' active profile while a run is queued/running does not
  lock the new profile; the job keeps the captured text anyway.
- **Paused/queued ETA can still name the wrong job** (`RunProgressHeader`
  takes the first matching entry in list order).
- **Finished durations below 1 s now read `Finished in 1 second`** (display
  clamp; stored `durationMs` is unchanged).
- **Settings-following chapters still follow the next device's Settings**; a
  second profile they name is backed up and restored like any other named
  profile, while the active Settings profile itself is not.
- **`Download defaults` keeps the defaults selected if the metered prompt is
  cancelled**, and default-missing counts follow `autoFitToBubble` as before.
- **A list import locks only CSV targets known from the starting project
  snapshot plus the open group**, and quick list actions still keep
  `UiState.busy` true (dimming Undo/Redo) while they run.

## Known debts

- **`minSize` from 1.82-1.92 cannot be told apart from today's exact size.**
  Both are saved under the same key, and no project carries a schema marker.
  Clearing old values automatically would destroy a size the user chose after
  1.93, and treating them as exact pins a box that was only ever a floor. The
  migration needs a schema field shipped *before* the next semantic change;
  until then, do not "fix" it on read.
- **`.khr` cannot express "auto-fit box pinned by a crop".** The writer maps
  any `sizeOverride` to `fit = none`, and the reader maps `none` back to a fixed
  layer, so a crop round-trips as a fixed box and stops re-fitting. A user's
  exact size and a crop's pinned size are the same two fields today.
- **The project-wide minimum action runs on the main thread.** `TextFit`'s fit
  search is about 216 layout passes per box, and `applyMinSizeToProject` and
  the selection steps loop it synchronously; a chapter-sized project can block
  the UI for seconds. Move the loop to a worker the next time that action is
  touched, then post one `mutateProject`.
- **Only page width/height are clamped in a hand-edited scene.** A box, angle
  or font size of `NaN`/`Infinity` is not rejected, and reaches the renderer's
  paint and hit geometry. The likely symptom is missing text rather than a
  crash, but a finite check belongs in `read` when that area is next changed.
- A translation longer than the lettering it replaces shrinks to fit its
  detected box, and a vertical box that hugged three Japanese glyphs can end up
  with 12 px English in four lines. The fit is correct (nothing overflows), but
  the box is not grown into the empty space around it: doing that needs a
  per-page free-area search, and the translation's length is the real cause.
- A balloon seam the model merged is still lost. On 18.jpg the layout model
  returns one `BUBBLE` polygon for two touching balloons, and the lettering of
  the smaller one reaches the line where they meet, so `stampBoxInk` keeps that
  line as part of the glyph component and the mask paints it out. The fills no
  longer paint rectangles, so this is now a short segment rather than the whole
  interior, but the proper fix is per-instance balloon masks or splitting a
  merged region at an interior line — not another threshold.
- Sound effects are not text. The layout model labels a SFX banner as an
  onomatopoeia region, and only text instances become text layers, so a
  rotated SFX like 18.jpg's `戻る力` is neither OCR'd, translated nor filled by
  a page run. Turning ONO regions into `SOUND_EFFECT` layers is the next step;
  it needs a tighter box than the region and a decision about adding three or
  four SFX segments to every page's translation. AnimeText does return those
  banners as boxes — and would then OCR and translate a stylised SFX as if it
  were dialogue, which is why the choice is a choice.
- **A balloon is only as good as the detector that found it.** AnimeText has no
  bubbles, so with it selected the *merged seam* debt disappears but so does the
  balloon frame: every box frames itself. 1.125 added the two dedicated models
  (`speech_bubble_yolo11n` and `comic_text_bubble_detector`) and auto-fit uses
  their boxes, which solves the missing frame. What remains is classifying a
  text box as "in a bubble" from the balloon itself rather than from the only
  balloon that contains its centre, and the layout model's merged seam is still
  unfixed; a bubble model that returns an outline (not just a box) is the next
  step.
- **PaddleOCR is line-based, and a block is not a line.** A three-line caption
  the detector's line pass merges is read as one line (the whole crop), and a
  long vertical column can come back as two lines if the DB map has a gap. The
  fix would be to feed the model's own detection into the layer boxes instead
  of the block boxes, or split blocks by projection before reading; both were
  tried on 11.jpg and were worse than the model's own lines.
- The AnimeText weights are **GPL-3.0** and the CharSpot weights **CC BY-NC-SA
  4.0**, while this app is Apache-2.0. They are downloaded on request and never
  bundled, which is the only thing that keeps that combination defensible; do
  not copy either graph into `assets/`.
- CharSpot is **Japanese only** and has no language field to check against: it
  will read a Korean or Chinese box as confidently as a Japanese one. Its
  reading order is the model's, so a box the detector cut in two comes back as
  two lines, not one. A Korean box needs **Hayai OCR**, which reads Hangul;
  the PaddleOCR tiers do not.
- AnimeText runs one pass at half the page's longest side (640..1280). It reads
  a 1,600 px page well at 800, but a very large scan loses small print, where
  the layout model's seven tiled passes at 528 still find it. No tiling and no
  benchmark yet.
- **Comic text mask runs once per box and ignores the box's angle.** Ten boxes
  are ten ORT calls (0.9 s each on the emulator), so a page with forty small
  boxes costs forty; batching them into one 384x384 call of N crops would be the
  next lever, and the ONNX export is fixed at batch 1. A rotated box is cropped
  by its axis-aligned bounds, so a 45-degree caption reaches the model tilted —
  it still reads, but the mask is the crop's answer, not the turned frame's.
- MI-GAN invents content on a large hole: on 18.jpg's tall narration box it
  painted a saturated yellow object in the middle of the paper. That is what a
  Places2 GAN does, not a bug in the tensors — the same run kept the inset
  label's frame and tone correctly, so the plumbing was right. **The branch was
  removed in 1.60**, and `ModelKind` has no MIGAN any more; the Hayai OCR engine
  was removed with it and came back as a choice in 1.146, which is the `HAYAI`
  kind. Re-adding MI-GAN means
  writing the branch again, and it is only worth it behind a size guard.
- **Segmentation is what the mask is worth.** The RF-DETR choice
  (`rfdetr-528`, `layout.tflite`) was hard-wired until 1.40, selectable in
  1.41–1.43 and deleted in 1.44, which left AnimeText as the only detector and
  the ink heuristic as the only mask — for five versions. 1.53 put it back.
  It is the only detector that returns **instance masks**, and that is the
  difference between a fill that follows the lettering and one that follows a
  box: with the ink mask, the dotted frame of a caption box, an arrow under a
  label and a column of vertical text are all "ink" and the fill eats them;
  with the model's masks only the lettering is masked. Measured on 11.jpg:
  the two caption boxes keep their dotted borders and lose their text, where
  the ink mask erased the borders too. Cost: seven tiled 528 px passes, 72 s
  on the emulator against AnimeText's 8 s, and its boxes are the old 132-cell
  instance kind, which is why AnimeText is still the default.
  **Comic text mask took the useful half of that without the cost** (1.58):
  8.8 s for the same ten boxes, lettering-tight, and it cannot mark the rock
  blob the page-wide model produced. What it cannot do is find text that is
  not already in a box, so it is a masker, not a detector.
- **MI-GAN stays out, and the measurement is why.** On 18.jpg it was five times
  faster than LaMa and kept the inset label's frame and tone; on the tall
  narration box it filled blank paper with a saturated yellow object (#EBE136).
  It is a Places2 photo inpainter, where "put a plausible object in the hole" is
  the right answer. Re-add only with a size guard that keeps large holes away
  from it, and judge it with `InpaintModelsTest`, not by eye.
- **Removing the flat fill moved the risk, it did not remove it.** A page whose
  mask is wrong now shows the model's work on paper that should have stayed
  blank, where a flat fill would have hidden it. The mask is the thing to look
  at first: a box shifted a few pixels leaves a rim of lettering behind, and
  the tile fills the rim with the paper around it rather than with the glyph.
- **A swiped task keeps a run, and the reopened app can only follow it
  read-only.** The run job and log writer live on `BackgroundRuns`; the new
  view model marks the run's projects read-only, keeps the list and other
  projects usable, and offers *Stop run*. The banner's page and percentage come
  from that run's sessions and are polled, but the pages themselves are still
  not refreshed per page: a read-only project's pages are refreshed when it is
  opened and when the run finishes, and the page being processed is redone
  after a process kill. An export or import still cancels with the task; only
  runs are kept. A process kill or *Close Lemon MTL* during the run leaves the
  log as a paused run.
- A face download has no retry button: the activity entry says what failed, and
  picking the face again retries, which is enough until someone needs more.
- **A local endpoint has been tested against a socket, not a model.** The SSE
  parse is a JVM test (`ChatStreamTest`), the client is an instrumented test
  against an in-process `ServerSocket` (assembled answer, progress, JSON
  fallback, error event, HTTP error, cancellation), and there is no test that
  runs Ollama or llama.cpp end to end. The model name still has to be typed if
  `/models` is empty, and a server that accepts the connection and sends
  nothing holds the run for the ten-minute inactivity timeout.
- The `1.0` release is published on GitHub and mirrored to GitLab with its
  `LemonMTL.apk`; the README download block points at
  `releases/latest/download/LemonMTL.apk`. A later release mirrors the asset the
  same way (see the global release rules).
- **The pipeline log is a file now, and that is where a morning run is read.**
  `PipelineLog.attach(storageRoot/logs)` at startup opens
  `run-YYMMDD-HHMMSS.log`, one per launch, flushed per line, with the ten newest
  kept (`prune`). Every stage and the `run failed: …` line go through it, so a
  batch left overnight says why it stopped. Do not call `Log.d` directly in a
  stage. About → Logs has two actions (`data/LogFiles.kt`): *Open current log*
  hands this launch's file to a text viewer through the `FileProvider` declared
  in the manifest (`res/xml/file_paths.xml`, public `Lemon MTL/logs` and private
  `filesDir/logs` only), falling back to the share sheet when nothing views
  text; *Open log folder* opens `Lemon MTL/logs` in the Files app through the
  external-storage document provider. That second one has no intent every
  device answers, and a private log folder cannot be browsed at all, so the
  button is left out and the card says why. The in-memory ring stays for the UI;
  a report is still written by hand from the opened file.
- `LemonViewModel.kt`, `SettingsScreen.kt` and `Canvas.kt` are long enough that
  an edit can land in the wrong section; split them by job when a change
  already goes into one.
- Only `appVersion` is edited by hand: `versionCode` and `versionName` are derived
  from it in `build.gradle.kts`. A build-owned *bump* (with a keep-version flag)
  is still not wired up.
- Both sheets open at their content height when the content is shorter than the
  72 % cap, which only happens on a project with almost no layers; an up-swipe
  there has nothing to scroll. Forcing the sheet to the cap would leave a mostly
  empty panel, so the honest fix is a fixed drag handle rather than a taller
  sheet.
- A brushed *remove* area goes to the model now, like lettering: on flat paper
  that is a 512 crop spent on a hole a median fill could have closed. It is
  predictable, and a stroke is rare; if a page of them ever matters, the cheap
  path can come back behind a check that the whole stroke sits on one flat
  colour.
- Battery-optimisation exemption is not requested. The FGS and wake lock cover
  the normal cases; an OEM that kills background apps anyway is out of reach.
- Inpainting costs one 512x512 ORT pass per **tile**, and a tile merges every
  component whose union fits the model. The model is fixed at 512, so a
  component larger than that is scaled inside its tile, and koharu's 800 px
  whole-window quality would need a dynamic-shape LaMa export (pad to a few
  sizes, or ORT re-plans per shape).
- Detection is nine 528 inferences per page once tiling kicks in (seven tiles
  and the two turned passes); the runner
  pool brings a 6-core/4 GB emulator from ~45 s to ~17.5 s. A 4-core/2 GB device
  still uses two runners and stays near 30 s, and a page of very small text can
  need all nine passes. The model is float32, so a quantized 528 export is the
  next large lever; a 1152 single pass is a GPU-class shape, not a CPU win.
- Vertical CJK is a simple column layout, not full HarfBuzz shaping.
- The Hayai OCR engine is back as a choice, and it is the slow one. It was
  dropped from the choices in 1.44 and its code removed in 1.60; 1.146 restored
  `OcrEngine`/`OcrText` and the two graphs (191 MB, plus 2 MB of bundled
  tokenizer and position assets) as `hayai-v27`. About 1 s a text box on the
  emulator,
  and the decode is serial, so it is the slowest reader; CharSpot stays the
  default. The graphs are mirrored in `finnuen/lemon-mtl-models` with the same
  SHA-256; `JustANormalTinkerer/hayai-ocr-v2.7-supernova-onnx` is the source, so
  an upstream change means a re-upload and a new hash.

- `last_page_<projectId>` preferences accumulate: one per project ever
  opened, never cleared when it is deleted or archived, and the settings
  mirror copies them, so a deleted chapter's id returns on a fresh install.
  A few bytes each, but `delete`/`forget`/`archive` should drop them.

- **The cleanup delete is an area, not a mask** (1.200, rewritten in 1.206).
  Only the 400 ms hold on the RunBar trash (and the 200 ms Broom hold) carries
  it; the layer menu, the Properties row trash and the Properties batch trash
  are plain deletes. The
  hold appends the fill-time boxes plus `CleanupAreas.PAD` (6 px) to
  `Page.cleanupCleared`, so an overlapping or adjacent box's fill and any
  remove-brush stroke inside that rectangle are hidden too. A scene from before
  1.200, a `.khr` import and a history entry recorded before the fill have no
  `cleanupBoxes`, so the hold behaves like a plain delete until the box is
  filled again. The stored mask **is** cleared by the same hold since 1.342 (a
  new mask file with the deleted boxes' frames painted black), so its eye no
  longer shows those cells; the plain tap still leaves the mask alone, and a
  scene from before 1.200 has no `cleanupBoxes` but its layer frames still
  clear the mask. **The overlay file is never rewritten**, so nothing is
  decoded or re-encoded and there is no page-sized bitmap in play; the
  rectangles are scene data, which also means a build older than 1.206 would
  draw that fill again if it opened the project.
- **The held trash's mask write is not serialised** (1.342). Two narrow
  consequences, both accepted. A chapter or page change inside the ~100 ms mask
  write drops the held delete: the boxes stay and the new mask file is orphaned
  until the next open's sweep. A second held delete inside that window can leave
  the first box's mask cells white again, because both writes read the same old
  mask; the page-level trim drops those cells before a fill, so the visible cost
  is a mask-eye ghost. The 400 ms hold (and 200 ms broom hold) makes both
  practically unreachable; a mutex around mask writes would close the second if a huge page ever shows it.
- **The paint tools hide every text layer from the canvas** (1.204). Brush,
  Eraser and Remove render the composite from `page.copy(text = emptyList())`
  (see *Four kinds of hiding*). The selection chrome stays over the empty frame,
  `composite.textHits` is empty while painting so no box can be selected, and
  every switch into or out of a paint tool re-renders the whole page. Select,
  Text and the colour picker draw the text; exports always do.
- **The arrow repeat is press-time** (1.200-1.202). The first step lands on the
  press, then every 100 ms; the whole press is one undo. The rotate step
  defaults to 5° since 1.202 and is configurable 1-90° since 1.434, so a
  quarter turn is 18 taps or a ~1.7 s hold at the default, and the arrows lost
  the ripple because they run `detectTapGestures` instead of `clickable`.
- **The language marker's edges** (1.199). An explicit English/Japanese choice
  made in the unpublished 1.181-1.198 builds has no `languagesChosen` and is
  indistinguishable from the old default, so it follows Settings. A project zip
  is written with the resolved pair and marked chosen, so importing it pins the
  pair the export used even if Settings changes later. A hand-edited scene needs
  `languagesChosen` to pin a language.
- **A custom endpoint with no base URL is not refused by the run check.** The
  check tests the key and the model only (`validatedStages` / `runWith`), so a
  keyless custom endpoint with an empty `base_<id>` passes and fails on every
  page with a malformed URL. The sheet's translator list excludes it, Settings
  cannot.
- **`MainActivity.onStop` can block the main thread for up to ~4 s.**
  `flushForBackground` waits two `runBlocking` joins of 2 s each and then writes
  the scene synchronously. Normal writes finish in milliseconds; a slow volume
  or a large history folder turns Home into a freeze (an ANR in the worst case).
  It loses nothing.
- `CompletionSound.choices` never closes the `RingtoneManager` cursor it reads
  (one per Settings open; the GC eventually reclaims it). `cursor.use { }` is the
  fix when that picker is next touched.
- `ProcessingService`'s class comment still says a swiped task stops the service;
  `onTaskRemoved` keeps it while `BackgroundRuns.executing`. The code and its own
  comment are right; the class doc is stale.
