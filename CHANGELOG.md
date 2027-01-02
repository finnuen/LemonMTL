# Changelog

Newest first, one section per release.

## Lemon MTL v1.580

- **Long dashes wrap text**
  Text now breaks after em and en dashes without adding a hyphen, so a translation like `Great—Demon—Lord` fills its bubble instead of shrinking and stretching the text box.

- **Update downloads stay in private storage**
  The update APK and its `.part` file now live in the app's private storage instead of `Lemon MTL/Updates`. On launch, the old public `Updates` folder (when the app can access phone storage) and same-version, older or unknown files are cleaned up; after a successful check only the newest release's complete APK or resume part is kept. A failed check leaves any newer-than-current files in place, and the private APK cannot be installed or copied manually.

- **Text can be justified**
  `Properties` adds a `Justify` alignment that stretches each line's internal spaces to the text box width, leaving the last line of each paragraph left-aligned. The box keeps its width and only trims its height; paragraph ends stay known after a resize, crop or size step pins the lines, while older scenes with pinned lines and no saved paragraph ends keep only the final line un-stretched.

- **Leading and repeated spaces are kept**
  Spaces at the start of a line and multiple spaces between words are preserved when text is laid out, instead of being trimmed. They count toward line width, tabs are not wrap points, and trailing spaces are still removed at line ends.

- **Font size changes can keep an edge or corner fixed**
  Settings → Fonts adds a `Font size pivot` choice: `Center`, `Top`, `Bottom`, `Left`, `Right`, `Top left corner`, `Top right corner`, `Bottom left corner` or `Bottom right corner`. The chosen point of a text box stays fixed when a font size is typed, picked or stepped; drag-resizing and bubble fitting do not use the pivot.

- **Clearing an API key or base URL asks first**
  The clear button in the API key and base URL fields now opens a confirmation dialog, so a saved value or a draft is not removed by a stray tap. The dialog says whether the saved provider value or only the window's draft is cleared.

- **A secondary profile can follow the project name**
  Settings → Translation adds an off-by-default option that fills an empty secondary instructions profile from the start of the project name, such as profile `sekai` for project `sekai 44 english`. It applies when a project is created, imported, opened or run, not when the setting is enabled or the list is refreshed. Clearing or deleting a secondary profile opts that project out, so the slot stays empty until another secondary profile is picked or created. Filling a matching scene still saves it in the split format.

- **Project-list runs go in name order and show their place**
  Ticked projects run A to Z. While processing, the activity row reads `"<project name>" page n/n · <stage name>`. Projects waiting later in the same batch or behind another run read `In queue` in a lighter theme colour on their row and activity state, and a queued project opened read-only shows `In queue` in its banner.

- **Archiving can be undone for groups and mixed selections**
  Archiving a group or a mixed selection of groups and projects now offers `Undo` on the result row, restoring everything that moved, just like single and batch project archives.

- **Inline editing centres edge and side boxes**
  Opening the inline text editor on a box near the page edge, or on a page smaller than the screen, can move the viewport past its normal bounds so the box is centred consistently.

## Lemon MTL v1.574

- **Failing stages are skipped and counted**
  With `Skip failed pages` on, three consecutive failed pages give a stage up; remaining pages that stop there get the red mark and count as failed, and `Resume` retries the unfinished stages. A provider-wide translation failure skips translation at once.

- **Project and group naming is simpler**
  Project and group names are unique only within their list; guidance profile names no longer block project or group names, and only project-archive imports carrying guidance check them.

- **Each project keeps its own instructions profile**
  New projects copy Settings' active profile once and existing follow-Settings projects are pinned once at startup; profile edits still update every project using that file. Filing own guidance reuses an identical project-named profile instead of creating a `(2)` copy.

- **`None` can be chosen as an instructions profile**
  `None` sits left of `Recycle bin…`; choose it to clear a project's primary profile while keeping its secondary, or make new projects start without a primary profile. Deleting or losing the active profile leaves Settings on `None` instead of creating or selecting another.

## Lemon MTL v1.572

- **Names are unique per list level only**
  Root groups and root projects still compete for the same root list, and projects inside one group compete with each other, but a group and its child project, projects in different groups, and a project at root vs a project in a group may now share a name without `(2)`.

## Lemon MTL v1.571

- **Profile-name checks are only for imports that bring guidance**
  A project-archive import checks existing guidance profile names only when the archive carries chosen, non-blank guidance, so its folder and the profile filed for it share one name. Duplicating a project or group and manually creating or renaming a profile no longer cross-check the other list; profiles only avoid other profiles.

## Lemon MTL v1.570

- **Guidance profile names only affect project-archive import**
  Creating, renaming, duplicating or restoring a project or group no longer avoids `Instructions/*.txt` profile names; only importing a project archive checks them, so the imported chapter and its filed guidance profile still share one name.

## Lemon MTL v1.569

- **A group name is no longer blocked by a guidance profile**
  `Disband` Undo restores the exact original group name when no project or group folder holds it, and `Rename` can use a name shared by an instruction profile; previously `sekai.txt` made Undo restore `sekai (2)` and blocked renaming back to `sekai`.

## Lemon MTL v1.568

- **Skipped pages count as failed pages too**
  A page that did not finish for any reason - a stage failure, a failed save, or stopping at a stage already given up - is now counted in `failedPages` and the paused banner's `N pages failed` total, even when the red mark write itself fails.

## Lemon MTL v1.567

- **Pages skipped by a given-up stage are marked**
  When a stage is given up after repeated failures, the remaining pages that stop at it now show the red `<stage> stage failed` mark in the pages drawer too, not only the pages that actually failed; `Resume` retries the missing stage. The failure-streak logic moved into a tested `StageFailureTracker`.

## Lemon MTL v1.566

- **A stage that keeps failing is skipped instead of stopping the run**
  With `Skip failed pages` on, three consecutive failed pages for one stage give that stage up for the rest of the run: later pages still run the stages before it, the run ends `Paused` with a note naming the skipped stage, and `Resume` retries it. A provider-wide translation failure (401/403/404) skips translation immediately instead of stopping the whole run; with `Skip failed pages` off the first failure still stops the run.

## Lemon MTL v1.565

- **`Create new group` stays on one line**
  In the `Move to a group` bottom row, `Ungroup` now takes only its content width and `Create new group` gets the remaining width, so the label no longer wraps onto two lines.

## Lemon MTL v1.564

- **Ungroup and Disband can be undone**
  `Ungroup` and `Disband` now show `Undo` on their result row: ungrouping moves the projects back into the group they came from, and disbanding recreates the group with its original name and metadata and returns each project under its original name.

- **Ungroup sits beside Create new group**
  In `Move to a group`, `Ungroup` and `Create new group` now share one fixed row below the scrolling list instead of `Ungroup` scrolling away with the groups.

## Lemon MTL v1.563

- **`Create new group` stays fixed in the group picker**
  In `Move to a group`, `Create new group` now sits below the scrolling list, separated by a divider, instead of scrolling away with the groups.

## Lemon MTL v1.562

- **Failed page saves show the failed stage on the page**
  When a page cannot be saved during a run, the run still ends `Paused` for `Resume`, and the pages drawer now also shows the red `<stage> stage failed` mark when that write succeeds.

## Lemon MTL v1.561

- **Each project unlocks when its turn ends**
  In a batch run a project stops showing `Running` and becomes editable as soon as its own plan finishes, instead of waiting for the whole batch; a project with a failed page stays marked for Resume. If a run-opened project cannot be reloaded when its run ends, the editor closes it with an error notice to reopen it from the list.

- **A failed page save pauses the run**
  If a page cannot be saved during a run, the page counts as failed and the run ends `Paused` so `Resume` retries it instead of reporting `Done`.

## Lemon MTL v1.560

- **Running projects open read-only**
  Tapping a project while its run is still writing it now opens it view-only with the run banner and `Stop run`; when the run pauses or finishes, the scene reloads from disk with its saved undo history, so closing the project can no longer save an older snapshot over pages the run wrote.

- **Partial OCR failures are marked on the page**
  When OCR reads some boxes and fails on others, the failed boxes keep their previous source and translation and the pages drawer shows `OCR stage partially failed`; a later successful OCR, Detection or `Dismiss error` clears the mark.

- **Move to a group sorts and separates its list**
  Active groups are listed A to Z first, then a divider and the archived groups A to Z with the `Archived` label; the list is indented so the scroll thumb no longer touches the folder icons.

## Lemon MTL v1.559

- **Carries the 1.555–1.556 provider updates without the reverted model migration**
  This build restores the 1.556 feature set (DeepSeek default, updated provider models, OpenKodo and Vercel presets, A→Z provider lists) with the version raised so it installs over 1.558. Stored old default models are not migrated; choose the new model in Settings → Provider.

## Lemon MTL v1.556

- **Provider lists sort A to Z**
  The provider picker, the Add provider list and the run sheet's provider drop-down now sort every group alphabetically by label instead of using the enum or custom-endpoint creation order.

## Lemon MTL v1.555

- **DeepSeek is the default translator**
  Fresh installs start on DeepSeek with `deepseek-flash`; deleting the last custom endpoint or turning fallback off resets to DeepSeek instead of Gemini. Existing saved provider choices stay as they are.
- **Provider defaults are current**
  OpenAI defaults to `gpt-6-luna`, DeepSeek `deepseek-flash`, OpenRouter `deepseek/deepseek-v4.1-flash-1214`, Groq `openai/gpt-oss-120b`, Mistral `mistral-5-nano`, xAI `grok-4.7`, Together `deepseek-ai/DeepSeek-V4.1-Flash-1214`; Gemini and OpenCode Go keep their current defaults.
- **OpenKodo and Vercel AI Gateway presets**
  OpenKodo (`https://api.openkodo.ai/v1`, `ok_live_…`) and Vercel AI Gateway (`https://ai-gateway.vercel.sh/v1`, `vck_…`) join the provider list, both defaulting to DeepSeek V4.1 Flash 1214; the locked key indicator recognizes `vck_` too.

## Lemon MTL v1.554

- **A short key behind a long prefix stays more hidden**
  The locked indicator keeps at least four hidden characters between the visible ends after a known prefix; a shorter remainder falls back to the unprefixed four-character form (`sk-ant-api03-123456789` shows `sk-a...6789`). The `Choose models` tab overwrite and the fixed prefix list remain recorded, ignored caveats.

## Lemon MTL v1.553

- **The API key field keeps its provider prefix**
  A locked API key now reads `ok_live_8nJn...ab12` instead of `ok_l.ab12`. A known provider prefix (`sk-proj-`, `sk-or-v1-`, `sk-ant-`, `gsk_`, `oc_sk_`, `ok_live_`, `AIza` and similar) stays whole, followed by four characters, `...`, and the last four; a key without a known prefix shows the first four, `...`, and the last four. Only the fixed prefix list is checked, so a hyphen or underscore inside the key cannot become part of the prefix.
- **Settings reopens on the last tab used**
  Leaving Settings on Fonts and reopening it returns to Fonts, across restarts. The first open still defaults to Pipeline, and `Choose models` from the missing-model banner selects Pipeline explicitly.

## Lemon MTL v1.552

- **Fixes from the v1.551 review**
  Damaged folders recovered inside an entered container move out to the `Projects/` root; blank profile slots no longer compare as `Default.txt`, and profile backup cleanup shares `profileFileLock` with rename/delete and backup restores. Case-only group renames keep their case; restore renames rewrite saved history and drop a history that cannot be rewritten; `.profile-slots.json` is always written so a user `.txt` is not read as a profile slot; archive history carries and rewrites the current-scene snapshot; killed replacement backups are restored or removed by image revision; the release-note indentation rule matches the files. Stale backups after a missing previous scene and the mixed Adopt/Recover wording remain recorded, not fixed.

## Lemon MTL v1.551

- **Audit fixes across Adopt, recovery, naming, Undo, profiles, side files and replacement**
  History recovery saves the current-scene snapshot and rewrites history ids after recovery; damaged projects inside groups and entered containers appear in Adopt and mixed adopt/recover selections run as one activity row with failure reporting and `Recover` labels. Global shared-name uniqueness is enforced by duplicate, move/ungroup/disband, restores, adopt and group create/rename. Result-row Undo matches exact moved folder paths and reads the bin/archive directly. Read-only previews no longer restore profiles on Run or Export, and preview export reads backup bytes only. Format-2 side files validate page ids, cap textbox files at 8 MB, delete stale side files only after the scene writes and keep user `.txt` files; profile backups save a slot manifest for pages-only recovery, `removeProfileBackups` verifies root files, and profile restores use a unique temp file under a lock. Replacement joins the asynchronous history load; hidden replacement files left by a crash are swept when the project opens and cached picks older than a day are pruned at startup. The one-pixel predicted-size difference for odd oversized replacement images remains accepted and recorded.

## Lemon MTL v1.550

- **Replacement is validated before confirmation and can be rolled back**
  Picked images are read once, checked complete and decoded before the confirmation; unreadable picks are refused with an error naming the file instead of opening the prompt. Staged images keep the old file bytes as a hidden backup until the scene saves, saved history is joined and retried, and a failed history write rolls the scene and image files back. The backup and any old file are deleted only after both saves succeed; the cached pick is removed on cancel/failure/close and after confirm.

## Lemon MTL v1.549

- **Replacement saves safely and scales same-ratio images**
  Replacement now saves the scene through `updateScene` before deleting old image files, and open/close/shutdown refuse while it runs. Undo/redo history, session history and saved history are rebased so Undo cannot restore old metadata or boxes over the new artwork. When replacement images have the same aspect ratio at another resolution, the confirmation offers `Scale boxes and typography` (`PageScale`), scaling boxes, regions, cleanup areas, font sizes and border widths.
- **Bulk mapping remains a filename heuristic** (accepted): wrong same-count natural-order mappings are caught only by the confirmation list.

## Lemon MTL v1.548

- **Replace image actions sit above Rename**
  The page menu now places `Replace image…`, `Replace images on N selected pages…` and `Replace all images…` at the top, above the everyday actions, because replacing images is rare.

## Lemon MTL v1.547

- **Page images can be replaced**
  The page menu offers `Replace image…`, `Replace images on N selected pages…` when the row is ticked, and `Replace all images…`. Picked images map to pages by page id, unique page label, or natural file order, with a confirmation showing the mapping before anything is written. Replacement keeps the page id, text boxes, translations, cleanup and mask, updates width/height, bumps `Page.imageRevision` so the canvas and thumbnails reload, and warns that differing dimensions may misalign boxes and overlays; replacing image bytes is not undoable.

## Lemon MTL v1.546

- **Legacy root files are never deleted by profile name**
  Dropped-profile backups, old combined snapshots and user `.txt` files stay in place; a current profile's legacy root backup is removed only when the `Instructions/` copy exists with identical bytes, and a root `.txt` byte-identical to a live profile is removed as a duplicate. Known-name cleanup (`knownProfileNames`, `sweep(..., keepProfiles)`, `HistoryStore.Stored.profiles`) was removed.
- **Old snapshot recovery reads only the exact project name**
  `readLegacySnapshot` and `readLegacyOwnGuidance` accept only `<project name> profile.txt` for the current project/folder, not an arbitrary `* profile.txt` from an older rename.
- **Guidance restore is serialized with profile writes**
  `restoreInstructionProfiles` now runs under `instructionWrites`, so it cannot race Settings profile creation or rename for the same free name.

## Lemon MTL v1.545

- **Read-only previews skip profile restore**
  `openProject` now skips `restoreProfilesNow` for archived/Recycle bin previews as well as touch, history restore and sweep; a missing named profile uses live profiles only until the project is restored or opened normally. The 1.544 audit note claiming previews still ran sweep/history was wrong (the read-only branch already skipped them).
- **History is decoded once**
  `HistoryStore.Stored` and `references(snapshot)` carry profile names from the same read, and `sweep(..., keepProfiles)` uses them; `profileNamesIn` was removed.
- **Legacy cleanup leaves user files alone**
  A legacy root `.txt` is removed only when its profile was named by the previous scene/saved history or the file is byte-identical to a live profile (names ending in ` profile` included); old combined `* profile.txt` snapshots are no longer auto-deleted and remain as recovery copies.
- **Trash locks and guidance bin**
  Lock keys use pure trash-root paths and lexical normalization (no main-thread filesystem IO); trash-root notices read `Recycle bin`/`guidance Recycle bin`; `restoreInstructionProfiles` no longer locks the trashed profile name; the dimmed guidance `Recycle bin…` button stays clickable and `InstructionTrashDialog` refreshes on open.

## Lemon MTL v1.544

- **Profile backup cleanup is safer**
  A failed 1.540-1.541 root-backup migration keeps the root file until the new `Instructions/` copy exists; legacy root backups of dropped profiles are removed when the previous scene or saved undo history names them or the root file matches a live profile name; old combined snapshots are cleaned only for the current and previous project names. `ModelBanner` copy during a download no longer names hidden buttons.
- **Trash locks cover the whole folder**
  `emptyTrash` locks `Trash/Projects` itself; guidance-trash actions lock `Trash/Instructions`, `emptyInstructionTrash` reads the actual folder instead of the cached list, `forgetInstructionProfiles` posts a tracked activity row, and folder lock keys are canonicalized.
- **Accepted and recorded:** translated-mark actions still bypass run locks, and page-image sweep still runs on project open (keeping old-shape images for current page ids).

## Lemon MTL v1.543

- **Backups live in each project's `Instructions/` folder**
  Profile backups moved from the project root to `<project>/Instructions/<profile>.txt`; a 1.540-1.541 root backup is migrated there and removed on save. Unrelated root `.txt` files are left alone; only the old combined `* profile.txt` snapshot is still cleaned from the root.
- **Stale page images are swept**
  `sweep()` now removes page images no current page or saved undo history references; `HistoryStore` collects page-image names so undo keeps its artwork.
- **Lock fixes**
  Switching or creating a profile from Settings refuses while the active profile is locked; `duplicateGroup` respects detached background runs; moving into an archived group locks that group's folder path. `Set as translated` stays intentionally unlocked.
- **Export restores reload the profile cache**, the missing-model banner copy matches its buttons, and single-page delete and simple project rename now post tracked activity rows.

## Lemon MTL v1.542

- **The Remove/inpaint brush records its area in the stored mask**
  After a successful manual fill, the stroke boxes are added to the page's mask (creating a half-page mask if none exists), so the red mask wash covers the inpainted area when the mask layer is shown and page Inpainting sees those cells inside text boxes. Undo restores both cleanup and mask; a failed/no-op fill leaves the mask unchanged.

## Lemon MTL v1.541

- **The paint brush paints the cleanup layer and the mask**
  Brush strokes now add white to the stored mask under the same boxes as the cleanup stroke (creating a half-page mask when the page has none), while Eraser clears both; one Undo restores both files. Selecting Brush no longer previews the mask layer; the red wash appears only when the mask layer is shown by Properties eye or the eye opacity card. Page Inpainting still trims the mask to text boxes, so brush mask outside boxes is ignored there.

## Lemon MTL v1.540

- **A project folder backs up its guidance profiles literally**
  `project.json` is now small: one `textboxes/<pageId>.json` per page, plus a literal copy of each profile the project names (`<profile name>.txt` in its folder), refreshed on every save. When a named profile file is missing from `Instructions/` on open, before a run or export, or for a resumed run, the backup is copied back into `Instructions/` byte-for-byte and used as a normal live profile; a live profile is never overwritten, and a Settings-following chapter's active profile is not backed up. Deleting or renaming a profile removes its backups from project folders. The old `<project name> profile.txt` combined snapshot and `Backup profile` state are gone.
- **Adopt, Restore and Delete follow the ticks**
  The Adopt, Archived and both Recycle bin windows read `Adopt selected`, `Restore selected` and `Delete selected` when entries are ticked, and keep `Adopt all`, `Restore all` and `Empty bin` with no ticks; `Delete selected` removes only the ticked entries. Each confirmation is sized to what it will do.
- **Restore, Adopt, Recover and empty-bin rows lock their folders**
  `restoreTrash`, `restoreArchived`, `forgetTrash`, `emptyTrash`, `adoptFolders`, `adoptFoldersToRoot` and `recoverFolders` publish `folder:` locks, with path-boundary ancestor matching so a locked group folder covers its child projects; batch exports lock project folder paths too, and `emptyInstructionTrash` is a tracked row with its trashed profiles' locks.
- **Changing the main model swaps with its fallback**
  A main provider/model change to a candidate already in the fallback list swaps the old primary into that fallback slot instead of duplicating the new main choice (`Providers.swapPrimaryWithFallback`, used by `updateSettings`, `selectProvider` and `saveProviderConfiguration`).
- **The paint brush shows the mask wash**
  Brush now includes the red mask preview at `maskOpacityView`, matching Eraser and Remove; it still paints only the cleanup overlay.

## Lemon MTL v1.539

- **Running projects lock their instruction profiles**
  A running or queued run, and an export, lock every instruction profile they use: editing that profile, renaming, deleting, restoring or forgetting it is refused with a notice naming the profile until the job finishes. Switching a chapter's profile stays allowed.
- **The backup profile is used when any live profile is missing**
  A chapter now falls back to `<project name> profile.txt` when its primary profile, its secondary profile, or (for Settings-following own guidance) any named live profile it uses is unavailable, instead of dropping the secondary or falling back to Settings; without a snapshot the old fallback remains.
- **Finished times never read 0 seconds**
  Short result rows now show `Finished in 1 second` (display only; stored run timing is unchanged). Group renames also refuse while a child project has a detached background run.

## Lemon MTL v1.538

- **Internal files split by job**
  `LayoutDetector` now lives beside `TextMask` and `TypographySampler` in their own files; `InferenceSheet` is split into `ProviderModelFields` and `StageControls`; `EditorScreen` into `RunBar` and `EditorChrome`; `StartScreen` into `ProjectRows` and `ModelBanner`; `SettingsScreen` into `PipelineSection`, `AppearanceSection`, `AboutSection` and `SettingsCommon`. No visible change; function bodies and names are unchanged.

## Lemon MTL v1.537

- **The missing-model banner can download defaults or the selected models**
  When the selected models are missing, the project list banner now offers two buttons side by side: when the default models are also missing, `Download defaults · n MB` selects the defaults and downloads them immediately, beside `Choose models` (which opens Settings → Pipeline); when the defaults are already on the phone, `Use defaults` selects them with nothing to download beside `Download models · n MB` for the missing selected files. With the selected models downloaded there is no banner, even if some defaults are missing.

## Lemon MTL v1.536

- **List actions lock only the folder in use**
  Rename, Archive, Move to the Recycle bin and Move to a group refuse with a notice only when the folder they would touch is busy with a running or queued job, and the notice names that project or group. Running project A no longer stops you moving or renaming project B - it goes ahead at once - while archiving a group that contains A is refused. Paused jobs and outside-folder downloads lock nothing; starting a run, export or import on a busy project is refused the same way.

- **Page files keep the `pg-` prefix**
  A page image is named `0003-pg-a1b2c3d4.png` for page id `pg-a1b2c3d4` - the order in front and the full id after it - matching the cleanup and mask files. Older `0003-a1b2c3d4.png`, `pg-0003-pg-a1b2c3d4.png` and `pg-a1b2c3d4.png` still read and are renamed the next time the project is saved.

- **ETA stays on screen while a run is paused**
  The `ETA: …` line above the activity rows no longer disappears when a run pauses or queues: the estimate freezes with the paused job and resumes ticking when it runs again.

- **A batch run names the project it is working on**
  When several projects run from the project list, the activity row changes its project name as the run moves to the next project, from the first moment that project's turn starts, instead of `Processing 2 projects` or the previous project's name. The stage stays beside it (`"isekai baby 11-2" — Detecting`).

## Lemon MTL v1.534

- **Every completed action shows its progress**
  Any action that ends with a Done line on the activity bar - moving, archiving, restoring, deleting, adopting, recovering, duplicating, renaming, marking translated or clearing undo history - runs as one compact row with a live progress bar that turns into its result line. Duplicating a project or group no longer posts a second row.

- **A project folder keeps its text boxes and a backup of its guidance**
  `project.json` is now small: one `textboxes/<pageId>.json` per page and `<project name> profile.txt` holding the combined primary and secondary guidance the translator last received, refreshed on every save. The profiles in `Lemon MTL/Instructions/` stay live, so editing one applies at once; if a named profile file is missing, the chapter runs on its backup profile (`Backup profile` in the sheet) instead of falling back to Settings. An older project is converted the next time it is saved; an exported project archive stays one self-contained file. A folder whose `project.json` is lost still recovers its text boxes from `textboxes/` and its guidance from the snapshot.

## Lemon MTL v1.533

- **A project folder keeps its text boxes and guidance in their own files**
  `project.json` is now small: one `textboxes/<pageId>.json` per page and the guidance in a `.txt` beside it, so a corrupt file costs only its own part and saving a page touches only that page's text. An older project is converted the next time it is saved; an exported project archive stays one self-contained file. A folder whose `project.json` is lost still recovers its text boxes from `textboxes/`.

## Lemon MTL v1.532

- **Projects can be read in the split layout**
  The reader accepts both the old inline scene and the split one, so the format change landed before anything wrote it. No visible change.

## Lemon MTL v1.531

- **A project or group name in an activity row sits in quotes**
  `Archived "note"`, `"note" moved to the Recycle bin`, `Created "note"`, `Moved 2 projects to "Title"` - plain straight quotes, not bold, so the name is set off from the sentence around it.

- **Page files are the old name with the number in front**
  A page image is `0003-a1b2c3d4.png` for page id `pg-a1b2c3d4` - the old file name with its `pg-` dropped and the order prepended. The 1.529 `pg-0003-pg-a1b2c3d4.png` and the earlier `pg-a1b2c3d4.png` both still read and are renamed on the next save.

## Lemon MTL v1.530

- **A list result offers Undo for a moment**
  A row that reports a project moved to the Recycle bin or to Archived, or moved into a group, carries an `Undo` for six seconds. It calls the same restore path the bin and the archive window use, so nothing is replayed from a snapshot; one tap, one use, and afterwards the bin or the archive is the way back.

## Lemon MTL v1.529

- **Page files state their order**
  A page image is named `pg-<0001>-<pageId>`, so the chapter order survives in the folder instead of only in the scene. Moving a page, deleting one or importing a set renames the files to match, and a project written by an older build is renumbered the first time it is saved. A recovered project therefore comes back in the right order rather than sorted by a random id.

## Lemon MTL v1.528

- **Undo and redo wait while a process runs**
  The arrows beside the title dim while a run, an export, an import, a page job or a download is working, and the command refuses if it is reached anyway. An undo rewrites the scene from a snapshot taken before the job began and saves it, which wrote over the pages a run had just stored.

- **A new name is unique across projects and guidance profiles**
  Creating, importing or renaming to a name another chapter or profile already holds gets ` (2)`, ` (3)` instead of a second row reading the same. The check covers every group, not just the folder the project is going into, so a search across the list cannot show two identical names. A chapter's own guidance is still filed under its project name, as before.

## Lemon MTL v1.527

- **A rebuilt project keeps the id its overlays are named after**
  Recovery from `pages/` gave every page a fresh id, so the cleanup overlay it had just re-attached could never match and stayed null - and was swept. The page id now comes from the image file name, which is what the overlay and mask names were built from.

## Lemon MTL v1.526

- **`Adopt all` recovers damaged projects too**
  A folder whose scene file is missing is recovered by the same button instead of being skipped, and the confirmation counts them.

- **A recovery keeps its cleanup layers and masks**
  Rebuilding a project from `pages/` re-attaches the newest overlay and mask per page, which the open-time sweep had been deleting as unreferenced.

- **Duplicate shows progress**
  Copying a project or a group runs in the activity strip with a live bar and its own result line.

- **Groups come first in Archived and the Recycle bin**
  A group entry always sits above the projects at the same level, as it does in the project list.

- **List actions wait for a running process**
  Rename, Archive, Move to the Recycle bin and Move to a group refuse with a notice while any job is running, so a folder cannot move under a run.

- **Font size step and Border width step**
  Two new Settings → Fonts settings set how far one press of the size or outline buttons moves, so a scan of tall lettering is not 40 taps.

## Lemon MTL v1.525

- **Adopted folders show their pages**
  An adopted folder kept its images in the project's root while pages are read from `pages/`, so every page came out blank. The images now move into `pages/`, and a file that cannot be read is left alone.

- **Adopt can be entered, and a damaged project recovered**
  A container's name opens it, and adopting one of its folders moves it out to the project list. A folder that still holds `pages/` but lost its `project.json` reads as one damaged project, and its menu offers `Recover`: the newest undo snapshot first (text and translations included), otherwise the pages alone.

- **The Adopt window's actions say Adopt**
  Its row action and footer read `Adopt` and `Adopt all`, and adopting all asks first.

- **Restore all in the Archived window**
  Restores the whole archive after a confirmation - every entry, not just the level on screen.

## Lemon MTL v1.524

- **The export card names a preview's group too**
  The `Save location` card in the editor's export sheet shows the group of an archived or recycled preview, so it matches where the files actually land.

## Lemon MTL v1.523

- **A preview export carries its group folder**
  An archived or recycled project that sits inside a group exports to `Exports/<format>/<group>/<project>`; the group is read from the folder it was stored in.

## Lemon MTL v1.522

- **A read-only preview can export**
  Archived and Recycle bin previews export like any open project - an export only reads the project and writes under `Exports/` - while a project a background run is writing still refuses it. The preview's export carries no group folder, since the archived folder does not know its group.

## Lemon MTL v1.521

- **The advanced renamer opens over any screen, and its CSV hand-off is documented**
  A name-map CSV opened from another app now reaches the renamer even while the editor is showing, because its state moved up to `LemonApp`. The `Open with` path, the `matchAcrossGroups` exception and `adopt()`'s stranded count are written down in `AGENTS.md`, and `TranslationCsv.records` has its own test.

## Lemon MTL v1.520

- **Adopt reports images it could not move**
  A container's own images move with a copy fallback now, and any left behind are counted in the activity note instead of silently dropping out of the list.

- **A sheet that names several projects is refused**
  When a bare project name exists in more than one group, the import no longer takes the first: it names the groups and asks you to import inside the project.

- **The CSV intent reads quoted rows**
  The header sniff and the rename map use the sheet's own RFC 4180 reader, so a quoted name holding a comma stays one cell.

- **The bulk rename note names groups as groups**
  `Renamed 2 groups` instead of always `entries`.

## Lemon MTL v1.519

- **More room around the advanced rename fields**
  The prefix/suffix row sits further from the field above it and the two fields are spaced apart.

## Lemon MTL v1.518

- **`QuickCSV` is gone from the About card and the docs**
  The `Download QuickCSV` button and its mentions are removed; `QuickRename` leaves the docs too. Older changelog and audit entries keep them as history.

## Lemon MTL v1.517

- **`Open with` brings Lemon MTL up in its own window**
  The main activity is no longer resizeable, so the system cannot place it inside the caller's window (Gemini's, a file manager's): it opens full screen in its own task, or delivers the CSV to the running instance. The trade is that Lemon MTL can no longer be used in split screen.

## Lemon MTL v1.516

- **A sheet opened with the app finds a project inside a group**
  `Open with Lemon MTL` has no list level to be scoped to, so a grouped project is matched by its group-prefixed name instead of being refused with a hint.

- **An activity detail wraps to two lines**
  A long reason - an import's hint, an export's destination - is no longer cut after one line.

## Lemon MTL v1.515

- **A returned translation sheet is recognised when opened with the app**
  Its header sits below the quoted `#` prompt rows, so the sniff looks for `source`/`translation` anywhere in the sheet instead of only on the first line - the sheet now goes to the normal import instead of being read as a rename list.

## Lemon MTL v1.514

- **`Duplicate` follows the ticked-row rule**
  Like `Delete` and `Archive`, a ticked row's `Duplicate` copies every ticked entry - groups included - while an unticked row copies itself.

- **The advanced rename window is labelled**
  Every field carries its name (find & replace, remove words, prefix, suffix, start, step, digits), so a filled field cannot be mistaken for a placeholder, and the scroll bar no longer draws over the content.

- **`Open with Lemon MTL` waits for the list**
  A CSV opened while the project list is still loading is held until the list arrives, and only then matched or refused.

## Lemon MTL v1.513

- **`Adopt…` reaches into existing groups, sorts, and slide-selects**
  A folder of images moved into an existing group is listed there (`in <group>`) and adopts in place, and the window has the usual `Sort` menu and long-press slide selection.

- **Pull the project list down to refresh**
  Projects, groups, adoptable folders and both recycle windows are re-read from storage.

- **Advanced rename**
  The Rename window's `Advanced…` link opens a rule stack applied to the ticked entries (or the row): keep or clear the original name, find & replace, remove words, prefix/suffix and numbering, with a live old → new preview and an optional CSV name map. Nothing is renamed until `Rename` is pressed.

- **Open with Lemon MTL**
  A CSV opened from a chatbot or file manager now comes straight in: a returned translation sheet goes through the normal import, and a two-column name map opens the advanced renamer with it loaded.

## Lemon MTL v1.512

- **`Adopt…` turns folders dropped into `Projects/` into projects**
  The window beside `Archived…` lists every folder in `Lemon MTL/Projects` that is not a project yet, with the pages it holds. Tick and import from the row menu, or `Import all`: an image folder becomes a project in place, and a folder of image subfolders becomes a group with one project per subfolder. Nothing is copied.

- **The ETA line covers exports and imports too**
  The thin line above the project list's process rows now estimates the time left for any running job that reports progress, not only a run, and shows `Finished in …` for a finished export or import as well.

## Lemon MTL v1.511

- **A group named `Lemon MTL` no longer shares the root's export names**
  The duplicate-name check now keys the export root separately from a group with that name, so an ungrouped chapter and one inside such a group both keep their own name instead of one becoming ` (2)`.

## Lemon MTL v1.510

- **Two groups that share a folder no longer overwrite each other's export**
  In a batch export, two chapters with the same name get `Chapter 1 (2)` so one doesn't overwrite the other. That check now runs per destination folder, keyed by the same cleaned name the folder uses - so two groups like `A:B` and `A_B`, which both become the folder `A_B`, share one check instead of each thinking it was alone.

- **Exporting a project inside a group carries the group folder**
  A grouped chapter now exports to `Exports/<format>/<group>/<project>` - images, archives, `.khr`, project zips and `.csv` alike - so the export tree mirrors `Projects/`. A project ticked directly uses its group too, and the `Save location` card names it only then: a ticked group row shows just the format folder, since the group is already in every project's own path.

- **A → Z is always the second sort when needed**
  Equal dates or equal translated marks now order alphabetically instead of keeping the previous order, so `Translated first` and `Translated last` read `1, 2, 3` within each block. Applies to the project list (groups too), Archived and the Recycle bin.

## Lemon MTL v1.505

- **`Translated first` in the project list sort**
  The project list gains the order Archived and the Recycle bin already had, so the finished chapters can be brought to the top as well as pushed to the bottom.

## Lemon MTL v1.504

- **A tick no longer drops the ticks kept in another group**
  Ticking a row, dragging, or using `Select all`, `Invert selection` or a range used to rebuild the selection from the visible rows, so ticks kept at another level vanished on the next action. Each action now changes only the rows it covers.

## Lemon MTL v1.503

- **`Deselect all` can clear every level**
  A tap in a `Select…` window clears the ticks on the level in front of you; holding it for 500 ms clears every tick, including ones kept in other groups. The Gestures card in `Settings → About` lists the hold.

## Lemon MTL v1.502

- **Ticks persist until you clear them**
  In the project list, Archived and Recycle bin, ticks now survive entering and leaving groups and searching; they are cleared when you untick them, open a project, close the Archived or Recycle bin window, or close the app. The three-dot menu still acts only on the visible level, so a tick kept in another group is never acted on from here.

- **`Select…` clears as soon as anything is ticked**
  Its left button reads `Deselect all` whenever at least one row is ticked, instead of only when every row is, and `Select all (n)` when nothing is.

## Lemon MTL v1.501

- **Ticks are one level at a time**
  While anything is ticked, rows at another level are locked: entering a group with ticks at the root shows its rows unticked and dimmed, and ticking inside a group locks the root until those ticks are cleared. Ticks stay on the level they were made in, so entering and leaving a group never resets them.

## Lemon MTL v1.500

- **Group ticks are named as groups**
  In the Archived window and the Recycle bin a ticked group was counted as an `entry`, and the `Select…` line called every row a `project`. Both now follow the project list's rule - `projects`, `groups`, or `entries` only when both kinds are ticked - and the `Select…` title names projects and groups when the window holds both.

- **Ticks stay when you enter or leave a group**
  Entering a group cleared the ticks of the list you came from, and leaving it cleared everything. Ticks now survive both: only a fresh opening starts clean, and a restored entry still loses its tick.

- **Translated last**
  The project list, Archived and the Recycle bin gain a `Translated last` sort, so finished chapters can be pushed to the bottom instead of the top; within each block the newest stays first.

## Lemon MTL v1.499

- **Models have two more fallback copies**
  `finnuen/lemon-mtl-models` is now also published as release assets on GitHub and GitLab, and every entry in `models_remote.json` lists them as its last two sources, so even the three project-derived files with no upstream are covered. Each copy is checked by size and SHA-256 like every other source.

## Lemon MTL v1.498

- **One URL path encoder for models and fonts**
  The model downloader and the font library each carried an identical private copy of the path encoder; the app side is now one shared function in `model/UrlPath.kt`, so the two cannot drift apart. The model downloader's comments also now say the full truth about a local test server: an entry's own `repo`/`base`/`path` is ignored along with its fallbacks.

## Lemon MTL v1.497

- **A local model server is never mixed with the real hosts**
  A debug build pointed at a local copy with `-PmodelBaseUrl` now downloads only from it: an entry's own `repo`/`base` and its fallback sources are ignored, so a file missing from the local folder fails instead of quietly arriving from Hugging Face or ModelScope.

## Lemon MTL v1.496

- **A model download falls back to upstream when the main source fails**
  Each model file in `models_remote.json` can name fallback sources tried in order after the main source, and a file is kept only when its size and SHA-256 match. The five `AnimeText` sizes fall back to `ModelScope`, and `CharSpot`, `PaddleOCR`, `Hayai`, `LaMa` and the bubble detectors fall back to their upstream Hugging Face repositories. The three project-derived files (`layout.tflite`, `comic_text_mask_384.onnx`, `paddle_v6_dict_18708.json`) have no byte-identical upstream and still download from the mirror alone.

## Lemon MTL v1.495

- **A read-only preview no longer clears the project's undo history**
Closing the app while an archived or Recycle bin project was open read-only could delete that project's saved undo history. It is now left alone, like a background run's project.

- **The project search stays after opening a project**
The query and the search mode now survive opening a project and returning to the list, and entering a group; only the X in the field ends the search.

- **Search finds projects inside groups**
The project search at the root now lists projects that live in a group, with `in <group>` after their language, so a chapter can be found by its own name without opening its group first. Inside a group the search still filters that group's projects.

- **An archived or trashed group opens from the search result**
Tapping an `Archived` or `Recycle bin` group in the search results now opens its window inside that group, where its projects can be restored or deleted one at a time, instead of doing nothing.

- **Archived and Recycle bin projects open read-only**
Tap a project in `Archived…` or `Recycle bin…`, or in a project search result, to open it in the editor without restoring it. You can browse its pages, select text boxes, zoom and pan, while editing shows a read-only warning and the banner names where the project came from. Closing the preview returns to the same `Archived…` or `Recycle bin…` window with the entered group, scroll position and ticks intact. Restore the project to edit it.

- **`Move to a group` includes archived groups**
`Move to a group` now lists archived groups below the active ones with an `Archived` marker, so an active project can be moved straight into a finished group without restoring and archiving the group again.

- **`Ungroup` sits inside the group picker**
The project menu inside a group keeps the `Move to a group` label instead of changing to `Ungroup`; the picker shows `Ungroup` only when the project is inside a group.

- **Archived and Recycle bin groups open to their projects**
Tap a group row in `Archived…` or `Recycle bin…` to enter the group and work on its projects one at a time. Each child project can be restored, and in the Recycle bin deleted forever, while the group keeps its own group-level `Restore` and `Delete forever` actions. A failed group read shows an error instead of an empty list, and a project moved into an archived group later keeps its own archive date.

## Lemon MTL v1.488

- **added grouping**
Projects can now be moved into one-level groups from the project menu (`Move to a group`, or `Move N projects to a group` for several). Groups appear first in the project list, show their project count, language summary and own `Translated` mark, open into a group view, and have `Disband` on their menu. Archive or Delete on a group moves the whole group as one entry; single projects inside keep restoring to the project list. Ticked groups and projects act together as entries, and Export/Run expand groups to their projects. Creating or importing inside a group puts the new project there, and the group view header stays aligned with the root list.

- **added group name when exporting OCR text**
A grouped project now exports as `<group> -- <project>.csv` (root projects stay `<project>.csv`), the CSV prompt asks for `<group> -- <project> translated.csv`, and the OCR texts export description warns not to alter the group, project or CSV file name because the chatbot's `translated` suffix is correct. Importing inside that group accepts both the prefixed name and the older bare project name; another group's prefix is rejected.

## Lemon MTL v1.479

- **About licence paragraph matches the card's body text**
The licence paragraph at the bottom of the `Lemon MTL for Android` card now uses the same `LemonType.small` size as the paragraphs above it.

## Lemon MTL v1.478

- **About introduces the app and explains its model downloads**
The top About card now drops the repeated version, introduces Lemon MTL as a fully local manga translator for Android based on Koharu with Koharu project (`.khr`) import/export, and separates on-device stages, model downloads (about 37 MB for the defaults), translation provider and licence into short paragraphs. "Fork of Koharu" wording is replaced with "based on Koharu" across the app and docs.

## Lemon MTL v1.477

- **Clearing the run timing summary asks first**
The `Clear` button in `Settings → About → Run timing summary` now opens a confirmation dialog with `Cancel` on the right before removing saved run timings.

- **About names Translate Server with a space**
The `Local translation — private` row now says **Translate Server** instead of `TranslateServer`.

## Lemon MTL v1.476

- **About puts Recommended workflow first**
`Recommended workflow` now sits above `Translation service` and explains running stages 1-4 on the whole project or several projects in the background before choosing a translation method. `Translation service` lists free chatbot via CSV, provider API key, and local `TranslateServer` with quality and privacy notes, a proofreading reminder, and side-by-side `Download QuickCSV` and `Download Translate Server` buttons.

## Lemon MTL v1.475

- **Settings → About explains the CSV translation method**
The Translation service card now describes running stages 1-4, exporting OCR texts as `.csv`, translating with a chatbot, downloading the returned `.csv`, and importing it back, with a `Download QuickCSV` button. The recommended workflow's chatbot step points to it.

- **Pages can clear translations in one step**
The pages drawer's three-dot menu now has `Clear translation`, acting on the row's page or ticked pages after confirmation. It clears translation text and stored line wraps while keeping source text and frames; Undo restores them.

- **CSV import asks how to handle existing translations**
Importing a translated CSV, from the project list or inside a project, now offers `Only fill empty translation` and `Overwrite existing translation` as two stacked choices when a target project already has translations. A project with no translations at all fills immediately without asking; the chosen mode is respected when merging into an open project.

## Lemon MTL v1.474

- **Closing warning names Lemon MTL and Find & replace**
The confirmation dialog's red warning now reads `Do not close **Lemon MTL** while **Find & replace** is running. Otherwise, some of the targets will be left unreplaced.` with the app and feature names in bold.

## Lemon MTL v1.473

- **Find & replace warns before closing mid-run**
The confirmation dialog now shows a red warning that closing the app while replacement is in progress can leave some targets unreplaced. The `Replace word only` explanation now gives the bold example `M → N` doesn't make `Member → Nenber`.

## Lemon MTL v1.472

- **Banner taps dismiss only the notices they saw**
The banner now keeps its shown notice and each field's latest notice identity, so tapping closes those exact notices while keeping a newer one that arrives at the same moment.

## Lemon MTL v1.471

- **Banner notices have their own identity**
Messages and errors are now separate notice objects. Reissuing the same text restarts its timer, a timeout can only clear the exact notice it belongs to, and tapping the banner clears any other pending notice as well. The banner state rules now have automated tests.

## Lemon MTL v1.470

- **Error banners stay visible beside messages**
`LemonApp` now tracks whether the banner is a message or an error. Clearing or timing out a message no longer hides an error, and a timeout only closes the banner it belongs to. Tapping a banner clears only the notice it shows.

## Lemon MTL v1.469

- **Find & replace busy banner clears cleanly**
The `Find & replace is already running.` banner now updates atomically, disappears when the active run finishes, and is documented as a refused request that does not call the result callback.

## Lemon MTL v1.468

- **Find & replace refuses a second run while one is active**
Starting Find & replace again while a run is still checking fonts, waiting on the fallback prompt, or replacing text now shows `Find & replace is already running.` instead of interrupting the first run. Cancelling or finishing releases the lock.

## Lemon MTL v1.467

- **Find & replace keeps font checks off the UI thread**
Fallback-font coverage checks for bulk Find & replace now run on a background thread, keeping the project list responsive before replacement starts.

## Lemon MTL v1.466

- **Find & replace respects fallback fonts when trimming**
When a box's font cannot be used, choosing `Continue with fallback font` now skips trimming only that box, leaving its frame for a later trim with the real face. Find & replace also checks the fallback stack face when the layer font lacks glyph coverage, and the font prompt now says `Unable to load necessary font` with a `Continue with fallback font` button.

## Lemon MTL v1.465

- **Find & replace checks fonts before trimming**
Before changing any project, Find & replace checks the fonts used by text boxes whose translation will change and downloads any missing library faces. If a font still cannot be used, a prompt offers `Continue with fallback font` or `Cancel`; `Cancel` leaves every project unchanged.

## Lemon MTL v1.464

- **Find & replace gets word-only matching, scope and bulk progress**
`Find & replace` now has a `Replace word only` toggle (on by default), so `M` → `N` leaves `Member` alone and matches only when spaces, symbols or the text edge surround the word. A `Source | Translation | Both` selector picks which text is replaced, with `Translation` as the default, and the `Replace` button is dimmed while the find and replace text are identical. Replaced boxes auto-trim only when their translation actually changed, so source-only replacements leave frames alone. A bulk replacement estimated to take longer than five seconds appears in the activity bar.

## Lemon MTL v1.463

- **Find & replace auto-trims edited text boxes**
After replacing text across projects, every changed text box crops to its new text, the same way a box trims when deselected or filled by CSV import. The crop keeps the alignment edge and drawn size, and Undo restores both the old text and the old box frames.

## Lemon MTL v1.460

- **Improved provider fallback**
`Settings → Provider` picks one main provider; `Provider fallback` holds a numbered chain of provider-plus-model steps, so the same provider can appear again with a different model (for example Gemini 3.5 main and Gemini 3.1 fallback). Picking a provider in the main window keeps the saved fallback chain and its on/off state as it is, and the current provider can be tapped again. Fallback rows can be tapped to edit their API key and model, held and dragged to reorder, or removed. `Add provider` lists every provider; its model list has a `Search models` box, keeps favourite models on top with star toggles, hides models already used by that provider, and locks the API key when unfocused. In the Add provider flow, Cancel closes all provider windows back to Settings, while system Back or swipe steps back one window. `Disable fallback` is red like `Empty bin`, and disabling it resets to Gemini with `gemini-3.5-flash-lite` while keeping the saved fallback chain.

- **List modals share one maximum height**
The provider picker, fallback, add and config windows, the model/font/stage-model pickers, delete-selected list, Archived and both Recycle bins now cap their scrolling content at the same height as the model picker. Long lists fill the same tall window; short content still wraps.

## Lemon MTL v1.453

- **Version headings no longer look like change bullets**
When the update window covers more than one missed release, each version appears as a plain heading above its bullets instead of a bulleted line. Single-release updates are unchanged.

## Lemon MTL v1.452

- **Fixed an instance where a checked box could not be unchecked**
After a quick long-press drag selection, ticking or unticking boxes and tapping rows or row menus could stop responding until the app was restarted. The click mute now clears after every drag, including one that starts and ends before the screen redraws, in every list that supports drag selection.

## Lemon MTL v1.451

- **Imported projects and guidance profiles share one name**
When a project archive with chosen guidance is imported, the next free `<name> (n)` is chosen in both `Projects/` and `Instructions/` together, so the project folder and the profile filed for its guidance always carry the same name. If either list already holds `Project A`, both become `Project A (2)`; a profile collision alone also numbers the project.

## Lemon MTL v1.449

- **Project-list runs are undoable per project**
Each project in a batch run started from the project list gets one undo step holding its pre-run scene before its first page is written, while older undo history stays. Open a changed project and press Undo to revert only that project's run output; other projects keep their own stacks. If the undo step cannot be saved, the run stops before changing that project's pages.

## Lemon MTL v1.447

- **Find & replace is undoable per project**
Each changed project gets one new Undo step holding its scene before the replacement, while its older undo history stays. Open a project and press Undo to restore that project's text only; other projects keep their own history. If the undo step cannot be saved, the replacement in that project is rolled back and reported as failed.

## Lemon MTL v1.446

- **The Provider drop-down opens from the left side of its field**
The run sheet's `Provider` menu now lines its left edge up with the field above it instead of hanging from the field's right edge, so the list starts where the selected provider is read.

## Lemon MTL v1.444

- **Archived and recycle rows show their language and category colour**
In project search, `Archived` reads blue and `Recycle bin` reads red, and both show the chapter's target language beside the page count. The Archived and project Recycle bin windows show the same language under each project name.

## Lemon MTL v1.443

- **Recycle bins and Archived share one list layout**
The project and instruction-profile Recycle bins now have the Archived window's sort menu, numbered ticks, drag selection, `Select…` range dialog and row three-dot actions. Archived rows offer Restore, the two Recycle bin rows also offer Delete forever, and a ticked row's menu acts on every ticked entry. The footer keeps Empty bin.

- **Project search results can be ticked**
Archived and Recycle bin results in the project-name search now carry a tick. A ticked row's three-dot menu acts on every ticked result: Archived offers Restore only, while Recycle bin offers Restore and Delete forever. Search results also show the Translated mark when the project carries it.

- **Search profiles in the instructions window**
The Instructions profiles window now has a text field above two split buttons, `+ New profile` and `Search`. Tapping `+ New profile` creates a blank profile named by the field text (or `untitled N` when the field is empty) immediately, without a naming dialog; tapping `Search` filters the profile list.

- **Dialogs use a more compact action row**
Every modal dialog now trims the blank vertical band around its Cancel/Close/action row, leaving more height for scrolling lists. This applies across project, profile, provider, font and editor dialogs.

## Lemon MTL v1.442

- **Find & replace across projects**
The project three-dot menu now has `Find & replace`, with a case-sensitive switch and a confirmation before replacing. It searches both source and translation text and reports how many replacements were made in a toast.

- **Providers fail over in a numbered order**
`Settings → Provider` and the run sheets' `Provider` drop-down now select several providers in a numbered failover order; tapping a provider adds or removes it, and deselecting every provider leaves the translator unselected. The drop-down sizes itself to the longest provider name with matching left and right margins. Gemini was the default provider when no order had been chosen, and deleting the last selected custom endpoint also fell back to Gemini (both changed to DeepSeek in 1.555); the translator stays unselected only after an explicit deselect-all. When a provider fails during translation, including when it returns the wrong number of translations, the next selected provider takes over; with none selected, a run reports `Translator is not selected`. The project list's `Run...` button opens its batch run sheet, which now shows `Provider` and `Provider model` like the in-project sheet, and every stage row has the same `[▾ | Run]` controls.

- **Lock zoom across pages**
Tap and hold the zoom percentage button for 400 ms to lock the screen-to-image zoom ratio across page turns; the ring fills while holding, and holding it again unlocks. The gesture is listed in `Settings → About` → `Gestures`.

- **Project search includes archived and recycle bin projects**
The search icon inside the project name field filters the project list by name, case-insensitively, and also lists matching `Archived` and `Recycle bin` projects with their indicators. Both categories show the same direct `Restore` button as their own windows, and `Recycle bin` results also show the red trash button for `Delete forever`. `Create` is disabled while searching, and changing the query drops selections that are no longer visible so batch actions never touch hidden projects.

- **Duplicate project**
The project three-dot menu has `Duplicate`, creating an immediate copy named with `-2`, `-3`, and so on.

- **Row actions respect whether the row itself is ticked**
A row's menu or action now acts on the ticked items only when that row is itself ticked; opening it on an unticked row acts on that row alone. This applies to projects, pages, archived projects, profiles, custom fonts and text layers.

- **Reviewed page mark**
The page three-dot menu can mark a page `Reviewed` or clear it, and a reviewed page shows a `Reviewed` line in the pages drawer. Hold the next or previous page button for 400 ms to mark the current page `Reviewed` and turn the page in one gesture; no progress ring is drawn for this hold, and the buttons keep their normal press ripple. The current reviewed page also shows a short theme-coloured bar above the page counter. The shortcut is listed in `Settings → About` → `Gestures`.

- **ETA and finished time on the project list**
While a run is progressing, a thin line above the project list's process rows shows `ETA: ...`; after it finishes, it shows `Finished in ...` while the finished row is still visible.

- **Run timing summary**
`Settings → About` has one card named `Run timing summary` at the bottom of the tab, with a `Clear` button; it keeps collapsible entries for finished runs with the project names, an accurate total text box count across resumes, and per-stage times for detector, bubble detection, masking, inpainting, OCR and translation.

- **Notification Pause, Resume and Stop actions**
The foreground notification now offers `Pause`/`Resume` and `Stop` buttons for runs, plus `Stop` for exports and model downloads.

- **Model storage summary**
`Settings → Pipeline` now shows `Total downloaded model: ...` below the download buttons.

## Lemon MTL v1.434

- **Rotate button step is configurable**
Settings → Fonts now has a `Rotate button step` card beside `Arrow button step`, from 1° to 90° (5° by default). The rotate arrows above the toolbar use this step for taps and holds.

## Lemon MTL v1.433

- **Properties opens at Layers when no text box is selected**
Opening the Properties sheet with nothing selected now scrolls straight to the Layers section, so the layer list is reachable without dragging past the dimmed type controls. With a text box selected it still opens at the Type section.

## Lemon MTL v1.432

- **Fixed a bug where the mask layer could unhide itself**
Using the eraser, `Remove`, or the page-bar eye's opacity card no longer leaves the mask permanently visible. Those still preview the mask temporarily while the tool is in hand or the card is open, but only the Mask layer eye in `Properties` keeps it shown.

## Lemon MTL v1.431

- **CSV imports auto-trim the boxes they fill**
Applying a translated `.csv` now trims each box whose translation came from that sheet to its text, using the current font stack and text defaults. Only rows that actually filled a box are trimmed, and an in-project import trims the live boxes after merging so edits made while the sheet was read keep their frame.

- **Rename dialogs start with the whole name selected**
Project, page, instruction profile and custom endpoint rename dialogs focus the name field with all text selected, so one Backspace clears it before typing the new name. The custom endpoint rename now also focuses its field on open like the others.

- **The mask wash turns on only from the Properties mask eye**
The eraser and `Remove` tools, the brush strip's `Mask` opacity box, and the page-bar eye's opacity card no longer unhide the mask layer. The mask wash now appears only while the Mask layer eye in the `Properties` sheet is on; the sliders still store their opacity values.

## Lemon MTL v1.430

- **Apply to this project trims the re-fitted bubble boxes immediately**
Pressing `Apply to this project` now re-fits each bubble text box from its saved hidden bubble frame to the slider percentage, then immediately auto-trims it back to its text at the new fitted size in the same undo step. It ends in the same trimmed state as a box that left focus, instead of leaving it at the full percentage frame until the next unfocus.

## Lemon MTL v1.429

- **Bubble boxes auto-trim on unfocus and restore from a hidden bubble frame**
Detection now saves each bubble box's 100 % balloon frame as a hidden `bubbleBox`. The visible box still starts at the `Text box size` percentage, but when it leaves focus — deselecting, closing the inline editor, a drag release or translation — it trims to its text like any other box. Pressing `Apply to this project` scales the saved hidden bubble frame to the current percentage and restores the box, even after it was trimmed, moved or lost its balloon link. Older scenes fall back to their saved bubble region until their next Apply.

## Lemon MTL v1.428

- **Long-press menu returns while inline editing, with a 500 ms hold**
With the inline text editor open, holding a text box for 500 ms opens its layer menu again; a shorter hold or tap keeps editing or hands the editor over normally. Outside inline editing the hold stays at 200 ms. The Gestures card now documents both timings.

## Lemon MTL v1.427

- **Bubble size controls dim when Auto-fit to bubble is off**
In Settings → Fonts, the `Text box size` slider and `Apply to this project` button are disabled and dimmed while `Auto-fit to bubble` is off, and the card explains that the toggle must be turned on first. Applying is also a no-op if called directly while the toggle is off.

- **Language dropdowns sort A → Z**
The source and target language lists in Settings → Translation and the run sheet now list every language alphabetically, using the same order in both places.

## Lemon MTL v1.426

- **`Remove combined text boxes` gains a coverage slider**
Settings → Pipeline now has a `Coverage needed` slider from 50 % to 95 % (75 % by default) under `Remove combined text boxes`. It controls how much of a combined box the smaller boxes must together fill before the combined box is removed; lower values remove more borderline combined boxes, and changing the value rebuilds detection with the new rule.

- **Applying the bubble size asks first**
Pressing `Apply to this project` under `Auto-fit to bubble` now opens a confirmation naming the project and percentage. `Apply` re-fits every bubble text box in one undo step; `Cancel` leaves them unchanged.

## Lemon MTL v1.425

- **Bubble sizing happens at Detection and stays slidable**
Right after the bubble detector runs, `Auto-fit to bubble` sizes each lone dialogue box to the `Text box size` slider's share of the balloon and keeps that frame instead of cropping it back after translation. Masking, inpainting and OCR keep using the tight detector box hidden from the canvas, and `Apply to this project` re-fits the open project to the current percentage without re-running Detection.

## Lemon MTL v1.424

- **Short foreground finishes stay quiet**
A successful job that finishes in 5 seconds or less while Lemon MTL is open no longer plays the completion chime. Background finishes still chime, longer jobs chime as before, and the silent background notice is unchanged.

- **Every failure now chimes**
Failures always play the completion chime regardless of duration or visibility: run failures, a run paused by failed pages, page job failures, export failures, import failures, model-download failures, font-download failures and update-download failures. A failed import or export no longer slips through silently.

## Lemon MTL v1.423

- **Copy pastes up and left**
Choosing `Copy` now pastes each duplicate text box 32 page pixels up and left of its original instead of down and right. Source, translation, style, selection and the single undo step are unchanged.

## Lemon MTL v1.422

- **Copy pastes a duplicate text box**
Choosing `Copy` in the canvas hold menu now duplicates the held box (or every selected box) 32 page pixels down and right and selects the pasted copies in one undo step. Each copy keeps its source text, translation, style, rotation, opacity and pinned lines; detector, mask and cleanup links stay with the original.

## Lemon MTL v1.421

- **About points local translation at Translate Server**
`Settings → About → Translation service` now names `finnuen/TranslateServer`, keeps the local endpoint address and empty-key instruction, and adds a `Download Translate Server` button that opens the GitHub repository. The old BigMoeOnEdge and fumetodev model references are gone.

- **The Close Lemon MTL confirmation is red**
The `Close Lemon MTL?` dialog's `Close Lemon MTL` action is now red instead of light blue, with `Cancel` still on the right.

## Lemon MTL v1.420

- **Switching profiles keeps the draft when the active profile file was deleted externally**
Choosing another profile in `Settings → Translation` now saves the held draft into its named profile, recreating the file if it was deleted outside the app, and then switches. A missing active file no longer passes the save check silently and drops the text; only a real write failure stops the switch.

## Lemon MTL v1.419

- **Creating a new profile no longer blocks when the active profile file was deleted externally**
Pressing `+ New profile` now saves the held draft into its named profile, recreating the file if it was deleted outside the app, and then creates the new blank profile. A vanished active profile no longer stops profile creation with a message telling you to create another profile.

## Lemon MTL v1.418

- **Cached fonts verify quietly and project-list edge scrolling stays above the footer**
Opening a project no longer shows a fake `Downloading` line for a font that is already on disk; the cached file is checked quietly in the background and an activity row appears only when bytes are actually fetched. The project-list scroll and drag surface end at the top of the pinned footer, so edge auto-scroll selects only visible rows. Creating or renaming a profile whose file was deleted externally now reports that the profile is no longer available instead of treating the old draft as saved.

## Lemon MTL v1.417

- **Long-pressing another text box while the inline editor is open no longer opens the layer menu**
With the inline editor open, the 200 ms hold is disabled on every text box, so a press that turns into a hold simply hands the editor over to the other box on release; holding the edited box keeps the editor open without raising the menu. The 200 ms/320 ms tap timing when no editor is open is unchanged.

## Lemon MTL v1.416

- **Quick code and UI audit fixes for profile saves, undo history, gestures and text escaping**
Guidance profile saves now report missing or failed files without losing edits or leaving orphan files, a failed undo-history clear keeps the redo stack, hidden text boxes ignore canvas grips, slide-select release guards every row control, project-list edge scrolling uses the viewport, and user-entered names stay literal in dialogs, exports and provider pickers. Font downloads re-verify cached files by length and hash.

## Lemon MTL v1.415

- **Audit fixes: reliable profile saves and sorting, measured layer menu, Broom hold back to 200 ms**
Guidance file write failures now report `Could not save the profile` and profile creation times persist across edits; `This project` filing skips ordinary projects, blanks and duplicate copies; the layer menu measures itself before clamping; the Broom cleanup hold is restored to 200 ms; the 200 ms text-box long press is kept.

## Lemon MTL v1.414

- **Instruction profiles sort by creation time; fonts gain Newly added**
`Instructions profiles` adds `Newest created` and `Oldest created` from profile file creation times; custom fonts add `Newly added` showing the newest import first.

## Lemon MTL v1.413

- **Failed Recycle bin copy warns before switching away from `This project`**
Switching from `This project` to another primary profile now shows a *Switch profile anyway?* warning when its guidance cannot be written to `Trash/Instructions/`; `Switch anyway` loses that guidance after you were told to copy it first, and `Cancel` keeps the chapter unchanged.

## Lemon MTL v1.412

- **`This project` guidance is filed when there is a chance and kept on switch**
Legacy or import-fallback `This project` guidance now becomes a profile named after the project on open or profile reload. Switching to another profile first writes that guidance to `Trash/Instructions/` under the project's name so the `Recycle bin` can restore it.

## Lemon MTL v1.411

- **Primary instructions edit the shown profile**
Editing the primary instructions field in the run sheet now writes the profile named on its button instead of creating `This project` scene-only guidance. Chapters following `Settings` edit the active profile there and keep following it; existing own guidance is filed as a profile when edited.

## Lemon MTL v1.410

- **Long-press menu disabled on the text box being edited**
While the inline text editor is open, holding that text box no longer opens the long-press menu; other boxes can still be held.

## Lemon MTL v1.409

- **Long-press menu gap eased to 30 dp**
The text-box long-press menu sits 30 dp above the held point when there is room, instead of 50 dp.

## Lemon MTL v1.408

- **Long-press menu clears the finger by 50 dp**
The text-box long-press menu now sits 50 dp above the held point when there is room, falling back below only near the top edge.

## Lemon MTL v1.407

- **Long-press menu above the finger, faster holds**
The text-box long-press menu opens above the held point when there is room (falling back below only near the top edge), opens after 200 ms instead of 400 ms, and the Broom mode cleanup hold is 100 ms instead of 200 ms.

## Lemon MTL v1.406

- **Select/Deselect returns to the text-box long-press menu**
Deselect removes only the held box from a multi-selection, leaving the others selected; Process, Hide and Delete still act on the selected boxes.

## Lemon MTL v1.405

- **Long-press menu drops Select and acts on the selection**
The text-box long-press menu now lists Process, Hide and Delete only; each applies to all selected boxes when the held box is selected, or to the held box alone when it was not selected.

## Lemon MTL v1.404

- **Marquee selection starts immediately**
The 100 ms activation wait was removed; an empty-canvas drag on a fitted or smaller page draws the marquee right away. Adding a second finger still cancels it and switches to pinch-to-zoom.

## Lemon MTL v1.403

- **Marquee selection and dimmed Run controls while editing**
On a fitted or smaller page, an empty-canvas drag in `Select` draws a marquee after 100 ms and adds the visible text boxes it intersects without clearing the existing selection; a second finger still pinches to zoom, and a zoomed-in page still pans. While a text box's inline editor is open, the run settings pill and the Run/Stop pill are dimmed and disabled.

## Lemon MTL v1.402

- **Settings tab spacing and two-line Gestures list**
Settings keeps a fixed gap below its tabs and bottom padding on the scrolling content, and the Gestures card puts each gesture on one line with its explanation indented beneath it.

## Lemon MTL v1.401

- **Update notes parse nested code and `BoldText` covers Material3's full API**
Backticked names inside bold release-note headlines now render as inline code in the update window. The `AnnotatedString` overload of the app's `Text` parses bold markers while preserving caller spans, annotations and inline content, and both overloads accept Material3's `autoSize` and `inlineContent` parameters.

## Lemon MTL v1.400

- **Direct-upgrade fixes for markers, profiles, fonts, history and lists**
Notifications and logs show plain text without `**` markers; user-entered names and text keep literal asterisks. Unreadable profiles keep their guidance through exports, sheet selection and rename. Font mirror downloads validate each attempt before falling back, an undo-history clear failure preserves the live stacks and clears do not race open/close, stale list ticks are pruned, row numbers scale, and Broom help and hidden-layer state match.

## Lemon MTL v1.399

- **Gesture rows render bold names and the mop becomes a broom**
The Gestures card now shows its tool names in bold without literal markers, and the About model paragraph says exactly what a first run downloads. The run bar's delete-text mode uses a broom icon and is named `Broom mode`.

## Lemon MTL v1.398

- **Markdown documents keep backticks while app text uses bold**
Entity names stay backticked in `README.md`, release notes and `AGENTS.md`, where they render as inline code. Only plain app text uses bold markers, and the update window's release notes render backticks in their Markdown style again.

## Lemon MTL v1.397

- **Names use bold text instead of backticks in app text**
Named features, screens, actions, files and project or profile names in visible app text now use paired double-asterisk markers and render in bold with the markers hidden.

## Lemon MTL v1.396

- **Backticked names use a JustViewMD-style inline code look**
Backticked names now render as monospace at 85 % size on a neutral translucent background, keeping the surrounding text colour, instead of the selection-like primary tint. Update-window release notes use the same style.

## Lemon MTL v1.395

- **Names in backticks are highlighted, not shown as literal backticks**
Backticked names in visible app text now render as highlighted content with the backtick characters hidden. Release notes in the update window use the same highlight. Plain button, tab and dialog-title labels are unchanged.

## Lemon MTL v1.394

- **Clearer wording across the app**
Labels, banners, errors, settings descriptions, model notes and dialog text now name the subject and the next step instead of vague wording. Named features, screens, actions and project or profile names appear in backticks inside sentences so they read as entities, not ordinary words. `README.md` and `AGENTS.md` use the same terms.

## Lemon MTL v1.393

- **Project rows keep their height with the visible lines centred**
When a date or run-status line is hidden, its space is still reserved so rows do not change height, but the two visible lines now sit centred relative to the row number and buttons instead of at the top with an invisible line below them. `Archived` rows do the same when their date is hidden.

## Lemon MTL v1.392

- **Cancel and Close sit on the right in every modal window**
Two-button dialogs now put the action on the left and `Cancel` or `Close` on the right, so the recycle bin and its confirmations match: `[Empty bin] [Close]` and `[Empty bin] [Cancel]`. The same order applies to delete confirmations, rename and move prompts, apply and run dialogs, and the prompt whose dismissive button is `Not now`.

## Lemon MTL v1.391

- **CSV translation sheets no longer change instruction profiles**
Importing a returned `.csv` now ignores the quoted guidance rows above the header and applies only the translation table; old guidance from a sheet will not overwrite the active profile. Copy any guidance you still want into a profile by hand.

- **An unreadable profile is never overwritten as blank**
When a profile file cannot be read, the app keeps its cached or last shown text instead of replacing it with empty text; automatic saves and the close-time flush skip that profile until it loads again or you edit it explicitly.

- **A deleted profile stays deleted after a pending save**
Deleting a profile now waits for any pending guidance save to land first, and a queued save can no longer recreate the file; the latest draft moves to the Recycle bin with the profile.

- **The profile trash button always targets the ticked profiles**
With one or more profiles ticked, pressing the trash on any row now asks to delete the ticked set instead of the row pressed; with nothing ticked it still deletes that row.

## Lemon MTL v1.390

- **Broom mode deletes text boxes directly on the canvas**
With no text box selected, the run bar’s trash is now a broom. Tap it to enter Broom mode (lit red); a quick tap on a text box deletes that box alone, while a 200 ms hold also deletes its cleanup area and mask. Tap the broom again or press Back to leave Broom mode.

- **The trash hold is now 400 ms**
With a selection, a quick tap on the red trash still deletes the selected boxes and a hold clears their cleanup areas and mask after 400 ms instead of 500 ms.

## Lemon MTL v1.389

- **Deleting every profile no longer risks leaving none**
The blank `untitled N` replacement is now written before the old profiles move to the Recycle bin, so a failed write leaves the old set untouched instead of leaving an empty profile folder.

- **Fonts fall back to upstream if the mirror fails**
Font files, previews and the catalog script try `finnuen/lemon-mtl-fonts` first, then `mayocream/fonts` if the mirror request fails; a short read is discarded so a partial download is never kept.

- **Bigger tick and Restore hit areas, and numbers that fit**
Shared list checkboxes grew to 28 dp and compact `Restore` actions to 28 dp tall; the row-number column widens for 3- and 4-digit numbers instead of overlapping the name.

- **Archived sort labels say “created”**
`Newest first` and `Oldest first` in `Archived` are now `Newest created` and `Oldest created`, since they use project creation dates while `Last archived` uses the archive date.

- **Rows keep their height when dates hide or a run starts**
Hidden `Last open` and `archived` date lines still hold their line height, and a project row keeps its status line reserved, so switching sort or run state no longer makes rows jump.

- **A failed batch restore keeps its failed entries ticked**
Archived’s batch `Restore` clears the ticks only for the projects that were actually restored, leaving failed entries selected in the window.

## Lemon MTL v1.388

- **Profile lists and selection dialogs are more reliable**
Long-press slide selection in the instructions-profiles window now auto-scrolls at the visible edges; ticks are filtered against existing profiles after a rename or external delete; the delete-all replacement counter updates on the main thread. The shared `Select…` dialog reports only newly added rows, clears the range field after `Add`, and a disabled type field closes its picker instead of reopening later.

- **Undo history clearing reports failures**
Clearing undo history now reports an error when a folder cannot be read or deleted instead of claiming success, and background/close writes wait for an in-flight clear.

- **New tests for list sorting and selection**
Added JVM tests for the Archived, instruction-profile and custom-font sorts, range selection and tick filtering, and the profile replacement name.

## Lemon MTL v1.387

- **A ticked last project row washes to the card edge**
The extra 2 dp bottom air now sits inside the last row's own padding instead of a spacer below the list, so selecting the bottom project no longer leaves a thin unwashed strip above the card border.

## Lemon MTL v1.386

- **Project card spacing is back to the 1.382 layout**
The bottom-padding experiments from 1.383–1.385 are reverted; the project list rows and card padding are the same as 1.382 again.

## Lemon MTL v1.382

- **Five list rows ease down from the 1.365 size toward normal**
Project rows use 8 dp vertical padding with a 2 dp bottom spacer so the card's bottom air stays 10 dp; `Archived` and both recycle bins use a compact `Restore` action instead of Material's 48 dp `TextButton`, so rows fit their text; text-layer rows use 4 dp inner padding. Pages, custom fonts, profiles, static layer rows and pickers stay at their 1.365 sizes.

## Lemon MTL v1.381

- **Every list row returns to the 1.365 size**
Row padding and control sizes now match the 1.365 build across the project, page, `Archived`, recycle bin, profile, custom-font, text-layer and picker lists: 10 dp project rows, 4 dp `Archived` and recycle-bin rows with `TextButton` `Restore`, 2 dp font rows with 28 dp icons, 32 dp profile actions, 1/7 dp layer rows, 8 dp static layer rows and header, 2/6 dp page rows, and the original picker spacing.

## Lemon MTL v1.380

- **Project rows use the 1.365 height and padding again**
The project list row has 10 dp vertical padding, matching the 1.365 build, with no extra spacer under the last row, so the bottom of the card has the same room as before.

## Lemon MTL v1.379

- **Dates appear only under the sort that explains them**
A project row shows `Last open: …` only while the list is sorted by `Last open`, and an archived row shows its `archived …` date only under `Last archived`. A run state still shows on its own line when a project is running, paused or queued.

- **List rows get a little more breathing room**
The tightened rows from 1.378 are eased back slightly on the project list (plus extra space under its last row before the card border), `Archived`, both recycle bins, profiles, custom fonts, the static layer rows and picker lists. The page list and text layer rows are left as they were.

- **Text layers no longer print their role**
`Dialogue`, `Free text` and `Sound effect` subtitles are gone from the text-layer rows; only the text itself remains. The role still drives balloon framing and `.khr` export.

## Lemon MTL v1.378

- **List rows sit compactly again**
The vertical gaps between rows are reduced throughout: less padding on the project list, `Archived`, both recycle bins, the profile list, custom fonts, text layers, static layer rows, pages and picker lists, smaller row icon buttons, and a compact `Restore` action so the archive and recycle bins are no longer stretched to Material's 48 dp button height.

## Lemon MTL v1.376

- **The profile list distinguishes loading from empty**
The instructions profiles window now shows `Reading profiles…` only while the folder is still being read. Once the read finishes with no profiles it says `No profiles yet.` instead of keeping the loading sentence.

## Lemon MTL v1.375

- **Fonts download from the app's own Hugging Face mirror**
The font library and its previews now come from `finnuen/lemon-mtl-fonts` on Hugging Face, an exact mirror of `mayocream/fonts`, instead of the upstream collection. Font ids, files and checksums are unchanged, so already-downloaded faces keep working.

## Lemon MTL v1.374

- **The type block stays in place with nothing selected**
In Properties, clearing the selection now leaves the font, colour, size and other type controls in place, dimmed and blank, instead of replacing them with a hint line. Selecting a text box changes what they show without pushing the Layers list up and down.

- **Sort and Select stay visible when a list is empty**
On the project list, the pages drawer, the Layers header, Archived, Instructions and Custom fonts, the `Sort` and `Select…` controls are now dimmed rather than hidden while the list has no rows.

- **Custom fonts keep Sort and Select on one row**
In Settings → Fonts, the `Sort` menu and `Select…` now share a single row under `Add local font`.

- **Close buttons on dialogs match**
The instruction profiles window and the page menu now use the same primary-coloured `Close` as the other dialogs.

## Lemon MTL v1.373

- **Custom fonts can be sorted**
The Custom fonts card gains a `Sort` menu — `Favourites first` (the default), `A → Z` and `Z → A` — and remembers the choice.

- **Every list shows how many rows are ticked**
The Layers header and the Custom fonts card now print `N selected` beside `Select…`, like the project, page, `Archived` and profile lists.

- **Every checkbox looks the same**
The project and page checkboxes now use the shared 24 dp box and 20 dp glyph of the other lists, so every tickable row matches.

- **Text layers lose the move arrows**
The up and down buttons are gone from the layer rows; stacking order changes nothing on the page.

## Lemon MTL v1.372

- **Deleting every instruction profile leaves `untitled N`**
The profile trash is no longer dimmed when every row is ticked. Deleting all of them — or the only one — moves them to the Recycle bin, creates a blank `untitled N` profile and makes it active, so there is always one to use.

## Lemon MTL v1.371

- **The Archived list auto-scrolls while sliding**
Dragging a selection to the top or bottom edge now scrolls the archived list, so a long archive can be selected in one gesture.

- **The layer list stays still while sliding**
Sliding over the text-layer rows no longer scrolls the Properties sheet at the edges; the rows under the finger stay put.

## Lemon MTL v1.370

- **The tick rows sit tight and even**
The checkbox, the number and the name share one compact layout on the text-layer, archived, instruction-profile and custom-font lists (20 dp glyph in a 24 dp box, a 10 dp number column and a 4.5 dp gap), so the number sits right beside the checkbox with equal space after it.

- **Every checkbox list slides and has `Select…`**
Long-press and drag selects a run of rows in the Archived and instruction-profile windows as well as the project, page, layer and font lists; the profile and custom-font lists gain the shared `Select…` dialog with the `Select all`/`Deselect all` toggle, `Invert selection` and a range.

- **Instruction profiles can be sorted**
The profiles window has a `Sort` menu: `A → Z`, `Z → A`, `Most words`, `Least words`.

## Lemon MTL v1.369

- **The row numbers sit closer to the checkbox**
The number column in the text-layer and archived rows shrinks from 22 dp to 12 dp, pulling the checkbox and the name about two spaces closer to the number while keeping the gaps equal; a 3-digit number overflows visibly instead of wrapping.

## Lemon MTL v1.368

- **The `Archived` window has `Sort` and a selection**
The window gains a `Sort` menu — `Newest first`, `Oldest first`, `Last archived`, `A → Z`, `Z → A`, `Most pages`, `Fewest pages` and `Translated first` — plus a `Select…` dialog and a checkbox with the row number on every entry. A row's `Restore` restores its own project, or every ticked project when there are ticks.

- **The layer and archive rows have even gaps**
The checkbox, the number and the text in each text-layer row and archived-project row now share one layout, so the space either side of the number is the same.

- **Undo history files can be cleared**
`Settings` → `Pipeline` gains `Clear all undo history files` under `Keep undo history`. It removes every project's `history` folder — the `s-*.json.gz` files and index, including archived and trashed projects — and clears the open project's undo stack; a confirmation names what goes.

## Lemon MTL v1.367

- **The `Select…` dialog stays open**
`Select all`, `Deselect all`, `Invert selection` and `Add` no longer close the window; each updates the count and the left button in place and shows a short toast — `Selected 5 pages`, `Selection cleared`, `Selection inverted`, `Added 3 pages`. Only `Close`, Back or a tap outside dismisses it.

- **Text layers are numbered**
Each row in the Properties layer list now shows its position before its text, 1-based like the page and project rows, so the `Select…` range field can be aimed without counting rows by eye.

## Lemon MTL v1.366

- **The text layer list gets the Select… dialog**
Properties now opens the same Select… window as the page and project lists instead of a Select all / Deselect all link. Its left button selects every layer, or clears them when all are ticked; the new *Invert selection* button on the right flips the ticks; a typed range still adds to them.

- **The page and project Select… dialogs have Invert selection**
Their separate Select all and Deselect all buttons are now one left button — select all, or clear when every row is ticked — and *Invert selection* on the right flips the ticks.

## Lemon MTL v1.365

- **Keep undo history warns about file explorer clutter**
The toggle's description now says the kept snapshots can also appear in a file explorer's categorizer, which `.nomedia` does not hide.

## Lemon MTL v1.364

- **The inpaint brush is silent**
Filling a region by hand no longer plays the completion chime or posts a notification, so patching a page over and over stays quiet. The in-app activity row still shows it running.

- **The glass covers the activity bar**
A loupe near the top now draws over the in-progress activity bar instead of under it, so the disc stays visible; the bar keeps its place.

## Lemon MTL v1.363

- **The inpaint brush fills from the page as it looks**
A manual fill now reads the artwork with the cleanup layer applied, not the original lettering under it, so patching a missed spot beside an earlier fill blends into the cleaned page instead of reconstructing what was already removed.

## Lemon MTL v1.362

- **The resize glass was removed**
Dragging a text box's corner no longer shows a loupe; it did not feel right in use. The drafting, eyedropper and brush glasses are unchanged.

## Lemon MTL v1.361

- **The brush and eraser glass is live again**
The stroke being made now shows in the magnified glass as the finger moves; an offset put the preview outside the disc, so the glass looked like it was not updating.

- **The inpaint trail is a smooth red mark**
The remove brush's preview is one 50 % red trail now, on the canvas and in the glass, instead of a ring around every dab.

- **A glass follows a resize grip**
Dragging a text box's corner shows the same 1x glass with the live box drawn in it, so the corner under the finger is visible.

## Lemon MTL v1.360

- **The loupe also covers the title bar**
The drafting, eyedropper and brush glasses now rise over the title bar as well, stopping under the notification bar, so placing a box at the top of the page no longer pushes the glass down over the artwork.

## Lemon MTL v1.359

- **The loupe covers the run bar**
A glass near the top now paints over the run settings, trash and Run buttons and stops under the title bar, instead of jumping below the finger. It hits the top edge and slides along it, the way it already behaves at the sides, and the brush and eyedropper loupes do the same.

## Lemon MTL v1.358

- **The text loupe is 1:1 with the canvas**
The drafting glass shows the page at the canvas's own scale, with smooth sampling instead of the brush loupe's nearest-neighbour pixels, so the box and the artwork stay legible. The eyedropper keeps its 5×.

## Lemon MTL v1.357

- **The text loupe zooms out to 75 %**
The drafting glass now shows a wider area than the canvas, so more of the box and its surroundings fit while the finger is down; the eyedropper keeps its 5×.

## Lemon MTL v1.356

- **The text loupe is 1.5×, the eyedropper 5×**
The Text tool's drafting glass shows a wider area so the box and its corner fit in the disc; the eyedropper magnifies further, to pick an exact pixel.

- **Process leaves the run settings alone**
The box menu's *Process* no longer switches the scope pill or the selection to the selected-text mode. It runs stages 2-5 on the held box directly, so the run settings stay as you had them.

## Lemon MTL v1.355

- **The drafting loupe shows the text box**
The magnified disc now draws the box being dragged, dashed and filled, so its shape is visible while the finger covers the corner.

## Lemon MTL v1.354

- **The Text tool shows a loupe while you draw a box**
The finger no longer hides the corner being placed: a magnified disc with a crosshair follows it while a new text box is drawn, the same loupe the eyedropper uses.

- **Long-press a box to Process it**
The box menu gains *Process*, which runs masking, inpainting, OCR and translation on that box — stages 2-5, no detection — so a spot the detector missed can be re-read and re-translated in one tap. An open text editor is committed first.

## Lemon MTL v1.353

- **The eye card shows the stored mask level on opening**
Reopening the card used to show 100% in the Mask box but draw nothing until the box was dragged. The card now previews the mask as soon as it opens, at the saved level, and still puts it back when the card closes.

## Lemon MTL v1.352

- **The eye's Mask box no longer leaves the mask on**
Using the Mask box in the page bar's opacity card now previews the wash only while the card is open; closing the card returns the mask to whatever its Properties eye says. The eraser strip's Mask box still turns the eye on, because the tool works on it.

## Lemon MTL v1.351

- **The mask sits under the text**
The red mask wash used to be drawn over the translation, so it dimmed the words. It is now drawn between the cleanup layer and the text, so the fill area is still visible and the translation stays readable on top.

## Lemon MTL v1.350

- **The eye's cleanup slider no longer paints it red**
The red tint was a stand-in for the mask before the mask had its own box. The cleanup is now drawn as itself at the chosen opacity, so the fill can be judged without a colour laid over it.

- **The opacity boxes follow the finger 1:1**
Dragging across a *Cleanup* or *Mask* box sets the value to the finger's place in it — the left edge is 0 %, the right edge is 100 % — so one pass across the box covers the range on a phone.

## Lemon MTL v1.349

- **The eye card has both Cleanup and Mask**
The page bar's opacity card now shows the same *Opacity* row as the eraser strip: *Cleanup* and *Mask* boxes, each sliding and filled to its level. The card keeps its own pair of values, so inspecting the page does not move the eraser's or the remove brush's levels; the Mask box brings the mask eye on.

## Lemon MTL v1.348

- **The eye uses the same sliding cleanup box**
The page bar's cleanup card now shows *Cleanup: 80%* as the same drag box as the eraser strip, not a slider; drag it sideways to change the page's cleanup level.

- **The opacity boxes fill to their level**
Each *Cleanup* and *Mask* box fills from the left to its percentage, so the level reads at a glance as well as from the number.

## Lemon MTL v1.347

- **Cleanup and mask opacity are separate sliding boxes**
The eraser and the remove brush now show *Opacity* with two compact boxes, *Cleanup* and *Mask*. Drag either sideways to change it — 2 dp of travel is one percent, and the layer follows the drag. The levels are independent, each tool keeps its own pair, and the page bar's eye still has its own cleanup level for inspecting the page.

## Lemon MTL v1.346

- **The eraser's opacity slider now fades the cleanup layer too**
The eraser and the remove brush draw the cleanup layer and the red mask at one level, set by the strip's *Opacity* slider (it was labelled *Mask*), so dragging it shows the artwork through both. Each tool keeps its own level, and the page bar's eye still has its separate cleanup opacity for inspecting the page.

## Lemon MTL v1.345

- **Toggle descriptions keep clear of the switch**
The description under a Settings toggle ran right up to the switch, so a long line looked clipped. Every toggle now leaves a gap before the switch, the same width throughout Settings.

## Lemon MTL v1.344

- **The page-image switch no longer disappears**
*Send the page image* was hidden for every provider except Gemini, so the setting looked missing when you were on another one. It now stays in Settings → Translation, dimmed and off while the selected provider's client does not send the image, with a line saying only Gemini receives it; switching back to Gemini shows the choice you had.

## Lemon MTL v1.343

- **Brush, eraser and remove keep their own size**
The three paint tools shared one size, so a 48 px brush also made the eraser and the remove brush 48 px. Each now has its own: the brush keeps the size it had, and the eraser and remove start from that same value the first time this build runs, then stay where they are put. Changing one no longer moves the other two.

## Lemon MTL v1.342

- **A held trash takes the mask with the cleanup**
Holding the RunBar trash for 500 ms already removed the boxes and the cleanup overlay under them; it now clears the stored mask there too, so the next Inpainting has no hole where the deleted text was. The mask is written under a fresh name, and the boxes, the cleanup rectangles and the mask change undo together. A plain tap still deletes only the boxes.

## Lemon MTL v1.341

- **A one-page chapter dims its sort action**
*Sort by name* stays in the drawer's header but is dimmed while the chapter has a single page, where there is no order to change; it lights up with the second page, and the header does not shift.

## Lemon MTL v1.340

- **A profile created during a run keeps the page the run just merged**
The open chapter now takes only the new profile into its state, instead of replacing the whole scene with the copy it read from disk. A page the run merged a moment later stays on screen, and the next save cannot write the chapter without it.

## Lemon MTL v1.339

- **A read-only project explains a refused profile action**
While a run is writing a chapter, switching either guidance profile, editing either field or creating a profile used to do nothing. Each now raises the *Read-only project* dialog, like every other edit, and a field closed without a change still asks nothing.

- **Creating a profile no longer risks the page a run just wrote**
A profile made from the sheet used to save the chapter from a snapshot taken before its file was written, so a page the run finished in that moment could be overwritten. The run choices are now applied to the scene as it stands on disk, under the same lock the run's page saves use.

## Lemon MTL v1.338

- **The profile delete confirmation names the Recycle bin**
A single profile's delete said its guidance file was removed and could not be undone. It moves to the Recycle bin, where it can be restored, and a project that used it loses only that slot.

- **A one-page chapter offers no sort**
*Sort by name* is hidden while the chapter has a single page, where there is no order to change and the confirmation would have promised to reorder “all 1 page”.

## Lemon MTL v1.337

- **The pages drawer can sort a chapter by name**
*Sort by name* sits beside *Select…* in the drawer's header and asks first, because the page order is the chapter. Names are read the way a person reads them, so page 2 comes before page 10 whatever the picker did; the page you are on stays open, Undo brings the old order back, and a chapter already in order is left alone.

- **An image import lands in name order**
Picking a chapter as a batch of images used to keep the picker's order, which is the file system's, so `10` could arrive before `2`. The import now sorts the picked files by name, the same way an archive's entries always were, and the existing *Sort by name* fixes a chapter that arrived before this build.

## Lemon MTL v1.336

- **Deleting a profile leaves the other one in place**
Removing the primary guidance profile used to clear the secondary slot with it, so one deletion cost a chapter both choices. Now only the slot that names the deleted profile is cleared: the chapter's primary falls back to Settings while its second profile stays, and deleting the second leaves the primary and its text alone. The delete confirmation says the same.

## Lemon MTL v1.335

- **A new profile is named first, and lands in the slot you opened**
The profiles window's *+ New profile* now asks for a name instead of creating one silently — prefilled with the open project's name, or `untitled n` in Settings — and the profile is equipped in the slot whose button opened the window: a secondary-slot profile no longer replaces the primary, and a primary-slot profile leaves the secondary in place. The `untitled n` number only moves forward, like a project's, so deleting a profile never hands its number to the next one.

## Lemon MTL v1.333

- **A chapter can run two guidance profiles together**
The instructions card in a chapter's run sheet now has a primary and a secondary profile, each with its own field, and the profiles window is titled for the slot it fills. A general profile for the whole book — keep the honorifics — and a per-title one for names can finally travel side by side: the translation request, a `.csv` export and a project zip receive the two texts joined with a `---` rule, while each field still saves into its own file, so editing one never touches the other. Naming the primary again in the secondary slot clears it, and a line under that slot says so. Settings keeps its single profile.

- **`Copy profile and rename` is gone**
It filed a chapter's guidance as a new profile so a general rule and a per-title one could be paired by hand; the two profile slots do that directly now, so the button and its name dialog are removed. A chapter still holding its own text warns before a switch drops it, instead of offering to copy it.

- **A run over the project list asks first**
The list's run walks every ticked project and cannot be undone, so pressing *Run selected stages on ticked projects* now opens a confirmation naming how many projects it will process. *Cancel* leaves the sheet exactly as it was; only *Run* starts it.

## Lemon MTL v1.327

- **A font-size step keeps a one-line box on one line**
Stepping the size scaled the box proportionally, and glyphs do not grow by exactly that ratio, so the line could come up a few pixels short of room and the wrap rule split a single row into two — `some thing` became `some` / `thing`. The box now widens just enough to hold the line it keeps whenever the size changes, and a vertical box holding Latin - which is turned on its side - grows along the way its line runs; a box with several lines keeps its wrap as before.

- **The eraser and the remove brush keep their own mask opacity**
The red mask that shows what a fill will take had one strength for both tools, so judging an erase and judging an inpaint moved each other. Each tool now has its own level, remembered separately, and an existing install starts both from the value it had.

## Lemon MTL v1.323

- **Double tap a word to select it**
Tapping twice in a text field only moved the caret, so replacing one word meant holding, dragging and hoping. A double tap now selects the word under the finger — letters and digits, with an apostrophe kept inside "don't" — in the inline editor and in every other field, so cut, copy and replace act on it straight away. A double tap on a space or punctuation still just places the caret.

- **A blank row keeps its height**
Pressing Enter twice between two paragraphs drew the text as if the newline was never there, so a gap between two beats could not be made. A blank row is now part of the layout: the canvas, an export and the crop all leave its height, and only a newline at the very end is ignored, because that is a stray keypress rather than spacing. A line break inside ordinary text never invents one, so a wrapped paragraph keeps its even spacing.

- **A held box opens its menu at 400 ms, and moving keeps the move**
The hold that shows Select / Hide / Delete waited half a second; it now opens at 400 ms, the same time Android uses for a long press. Moving on after the menu appears takes the gesture back: the menu goes, and the box stays where you release it, instead of following your finger and snapping home.

- **The pages drawer opens from the edge, not from a swipe on the page**
Dragging a box in the middle of the page could slide the page list in: the drawer listened to a swipe across the whole canvas. It now opens only from the 16 dp strip at the left edge, or from the Pages button in the title bar, so a swipe anywhere else drags what is under the finger. While it is open the swipe still closes it, and the scrim tap works as before.

- **A dragged text box keeps up with the finger**
Every frame of a drag laid the text out again, which on a long narration box was the whole cost of moving it, so the box could trail the finger. The layout is now measured once for the shape and drawn at the new place; resizing still re-fits as you pull, because its size is the thing that changes.
## Lemon MTL v1.313

- **A swipe while typing no longer opens the pages drawer**
With the text card or a size field holding the keyboard, a sideways swipe near the edge dragged the pages drawer in over the page you were typing on, and the 16 dp strip at the edge did the same. Both now step aside while an input has focus: the drawer's own swipe is off and the edge strips are not drawn, so the drag pans the page instead. The title bar's icons still open the pages drawer and Properties, and the swipes come back as soon as the field lets go.

- **A box opens the editor at a third of the canvas**
Double tapping a box zoomed it to half the canvas, leaving a quarter free on each side — not much page around it while you read the source line and type. It now fills a third, so a third is left either side, and the same zoom is used when a size field takes the keyboard.

## Lemon MTL v1.311

- **Hidden text boxes are untouchable**
The page bar's eye hid the boxes but left them live: a tap selected an invisible frame and a drag moved it. Crossing the eye now drops the selection with them, so a tap pans, a drag moves the page, and the arrows cannot nudge a box nobody can see. Crossing it back brings the boxes, and you select one again by tapping it.

- **Resizing a box picks where a long word breaks**
A long word was cut wherever the room ran out, which produced "responsibi-lity", and a word too small to hyphenate was shredded letter by letter, which produced "Mistre-ss" and "stoppi-ng". The cut now starts the next piece on a consonant, keeps three letters on each side, and takes the longest break the line holds, so the box width walks the hyphen. A word no rule can cut is left whole instead of taking a hyphen in the wrong place, and a resized box keeps the hyphen it just drew.

- **The eraser takes the mask with it**
Erasing put the artwork back but left the page's mask alone, so the page looked restored while the next Inpainting still found a hole under that stroke. The eraser now clears the mask inside the same stroke. Undo puts the mask back with the stroke.

- **A translated word fills its box instead of shrinking**
When the translation did not fit at the size the box could hold, auto-fit shrank the words and the minimum-size step then grew the frame — often past the balloon it sat in. A hyphen now counts as a way to fill the frame: if breaking a long word lets the text be drawn bigger, the bigger layout is taken, so the translated text keeps the detected box and carries a hyphen where a line ends. The box grows only when even a break cannot reach the minimum size, and where neither layout fits the height, the one whose lines fit the width wins — a mark beats a word running out of the frame.

- **A box is always trimmed to its text**
The trim refused a box whose text overflowed it, and refused to grow a frame, so a box that no longer matched its text could sit there through every deselect. Deselecting, or closing the editor, now forces the frame to the text — shrinking or growing it to what is drawn. A blank box, Latin set vertically and a turned box that is not a centred block are still left alone, because a trim there would move the text.

- **A held step runs**
The `<` and `>` beside border width and font size now repeat while the finger stays down: one step at once, then every 100 ms, with no hold delay, and the run stops the moment the finger lifts. Every one of them steps a point — on the tap and on each repeat alike — so the button behaves the same whether you tap it or hold it. The same pair of controls in Properties and in Settings → Fonts behaves the same.

- **A long word stops running out of its box**
A box narrowed after its lines were cut kept the old wrap, and a pinned size that left room for only three glyphs had no syllable break to take, so a word like “Insecticide?” was drawn straight across the frame with no hyphen. A wrap that no longer fits is cut again, a break that shortens an overflowing line is taken even if the piece left over still spills, and a box on auto-fit gives up its pinned size so the word is hyphenated at a size that does fit. The box you are dragging now shows that break while your finger is still down, instead of hyphenating only once you let go. A size you set yourself is kept, and the box grows instead.

## Lemon MTL v1.288

- **A run in progress names its page, shows how far it has got, and asks before it is stopped**
While a run writes a project, opening it says the project is read-only. That notice was one small line with a text-link *Stop run* smaller than the sentence around it, and it sat still: a run left in the background has no row of its own to read. It is now two lines — *Run in progress (page 23 of 30)* over *This project is read-only until it finishes.* — with a percentage and the same hairline progress rule the activity rows use, read from the run itself as it works. *Stop run* is a filled red button and it asks first, like every other Stop — the project list's card for that run asks too — so pages finished are kept, and a stopped run cannot be resumed.

- **Removing a font asks first**
Removing an imported font deleted the file outright, and it was the only delete in the app that did not ask. It now names the face, says text boxes using it fall back to the default face, and that the file cannot be brought back from the app.

- **Custom fonts are a tickable list**
Each face in Settings → Fonts has a tick on its left and its row number, and a long press drags a run of ticks like the project list. The star and the trash then act on the ticked faces: one row still favourites or removes just itself, the star puts the ticked ones in or out together, and the trash asks once for all of them.

## Lemon MTL v1.275

- **The project list keeps its runs in the footer**
A run, export or download no longer adds a strip above the project rows, where it pushed every row down and stacked one bar per job. The rows and *Close Lemon MTL* now share one card at the bottom, like the project card above: about three rows at a time with the rest scrolling inside, the button fixed below them, and the list scrolling clear of the card instead of being cut off behind it. The canvas keeps its own strip, now as tall as the page bar above it.

- **Results are reported in the activity bar**
Importing, creating, deleting, restoring, archiving, marking translated and exporting no longer raise a banner over the list: the result appears as a row where the jobs sit, and clears itself after six seconds. A row can carry a second line for what the title cannot say — where an export went, or why an import failed, such as *1 file skipped: not a project, readable page or translation sheet* — and the canvas strip draws the same two lines as the list. An import that reads nothing, in the list or inside a project, fails by name instead of saying nothing new, and a translation sheet whose project is not there reads *1 sheet skipped: no project with that name*. A finished run no longer adds *Processing finished*, since its own row already reads Done. Settings keeps its messages, and other errors keep the red banner.

- **A two-line row has room to breathe**
A result and its reason sat two pixels apart with the same tight margin above and below, so the pair read as one cramped block. The row now pads its lines apart and from its edges, while a single-line row keeps the height that matches the page bar.

- **A project name reads as a name**
Every row that names one project quotes it — *Created “note”*, *“note” moved to the recycle bin*, *Archived “note”*, *Processing “tensei shoujo 51.2”* — so a title that holds a verb cannot read as the result itself, and every operation words it the same way.

- **A deleted instructions profile says how much it held**
Its row in the instructions recycle bin now reads `deleted 2026-12-12 04:00 · 7 words`, counted from the file itself when the bin opens, the same count the profiles list shows under each name.

- **A page delete is refused cleanly in a read-only project**
Deleting pages from a project a run is writing used to clear the ticks, move the canvas and report the pages deleted while they stayed. The edit is now refused before anything changes, and the read-only notice is the only feedback.

- **A paused run stays paused**
With two runs paused, resuming one made the other start again on its own as soon as that one finished or was stopped. A run the user paused was being counted as "paused by the queue", so the next one to end brought it back. Pressing Pause now also ends that queue: everything else keeps its Paused row and its Resume button until it is asked.

## Lemon MTL v1.257

- **About writes down the things you cannot see**
The Gestures card names the hidden holds — a move or rotate step keeps repeating while held, the red trash also clears the fill under a deleted box, and a hold-and-slide ticks a run of rows — and says what a double tap needs. Processing says a swipe does not cancel a run, and Project storage names `Trash/Projects`, `Archived/` and the other folders beside `Projects/`.

- **The Gemini fallback is a model that still exists**
The built-in fallback still named `gemini-2.0-flash`, which Google shut down in June 2026, so a build whose model setting was left blank would have failed on every page. It now names `gemini-3.5-flash-lite`, the model the app already sends; a normal install sees no difference.

## Lemon MTL v1.255

- **A failed stage on a page can be dismissed**
The red *Inpainting stage failed* line now has a *Dismiss error* entry in the page's three-dot menu, dimmed when that page has no failure. With pages ticked it reads *Dismiss error on N selected pages* and clears those, and Undo brings the line back.

- **The page row reads its resolution first**
Each row now reads `1284 × 1826 · 6 text layers`, then `Translated · Cleanup layer` on the next line when there is anything to say, and the red failure line last, instead of the size sitting under the summary.

## Lemon MTL v1.254

- **A word that already has a dash breaks at that dash**
`Rudolf-sama,` was cut as `Rudolf-sam` / `a,`. Now the part after the dash moves whole, so it reads `Rudolf-` / `sama,`, with no second hyphen drawn. A compound whose first part does not fit the line moves whole instead of being cut inside it.

- **Trailing punctuation does not count as a letter**
A `,` or `.` at the end of a word no longer lets a hyphen leave one letter behind, and a short word like `hurt?!` is no longer long enough to split. The punctuation stays on the last piece.

- **A box you resize keeps the layout the drag showed**
A long word the drag hyphenated used to shrink back to one word when the finger lifted. The release now lands on exactly the wrap and size that was on screen, and a text edit drops that pin so the box re-fits as before.

## Lemon MTL v1.252

- **A local HTTPS endpoint with an untrusted certificate can be used**
An `https://` local endpoint has a *Skip certificate verification* toggle, off by default; with it off the handshake fails as before, with it on the page text and any key can be read or changed between the phone and the server. Only that endpoint is affected, and the description tells anyone who does not know what it is to leave it off.

- **The provider list puts your endpoints above the presets**
The window now reads Favourites, Custom endpoints, Local endpoints, Presets, so the small list someone made sits above the built-in services instead of below them.

## Lemon MTL v1.250

- **A resize release is the drag you saw**
Releasing a grip used to re-fit the wrap the box had before the drag, so the text could change size and line count under the finger; the release now fits from the same cleared state the preview draws and keeps exactly that.

- **The default style steps like Properties**
Settings → Fonts' Border width and Minimum font size rows carry the same `<` `>` pairs as the Properties sheet, one point and four points a tap, with both number fields 84 dp wide so the two pairs line up.

- **A paused run names why a page failed**
The pause banner puts the first skipped page's reason under the count, so a 503 or a 404 from the provider is visible instead of only *1 page failed*.

## Lemon MTL v1.247

- **A scrolling window keeps its buttons and description still**
The profiles window, Archived, both recycle bins and the provider picker used to scroll as one block, so the buttons and the explanation slid away with the entries. They stay put now and only the list scrolls under them, with the bar beside the list.

- **Each profile shows its word count**
Under the profile's name in the window: *32 words*, *0 words* for the blank one a new profile starts as, read from the guidance file itself.

## Lemon MTL v1.246

- **The project list grows with the page**
A list longer than six projects used to get a scroll area of its own inside the project screen, so two scrolls fought for the finger. The rows are part of the page now: the whole screen scrolls as one, a long list keeps going, a new project is still brought into view, and dragging a selection still scrolls at the edges.

- **The instructions hint sits above the profile button**
*One file per profile in Lemon MTL/Instructions/ - edit any of them in a text editor.* now follows the *Instructions* headline, before the profile button and the field, instead of after them.

- **The Close Lemon MTL outline reads against the canvas**
The pill's outline now uses the field colour - the same one the new-project name box uses - instead of the card border, which nearly vanished on the project screen's canvas.

- **An off switch has a visible knob**
The off thumb was drawn in the card-border grey, a shade off the pale track, so the circle barely read. It now uses the secondary-text grey; the checked switch looks the same as before.

## Lemon MTL v1.243

- **A scrolling window shows where it is**
The bottom sheets and the dialogs that scroll draw a thin bar on their left, sized and moved by the content: Processing, Properties, Export, the project export sheet, Recycle bin, Archived, both instruction windows, the provider picker, the update window, *delete selected*, and the font, model and stage-model pickers. It is drawn only, so it takes no tap or drag and the list underneath keeps the whole gesture.

- **Archived is dimmed while it is empty, and restores only**
*Archived…* beside *New project* is dimmed and does nothing while nothing is archived. The window no longer carries a delete: an archived project that should go for good is restored first and deleted from the project list, so there is one confirmed delete rather than two.

- **A chapter's guidance gets a profile when you ask**
The profiles window, opened from a chapter, has `Copy profile and rename` under *+ New profile*. It opens a name dialog with the project's name already in the field and `Create` instead of Rename, and files the guidance the chapter currently runs with - the profile it follows, its own text, or Settings' - as a new profile, which the chapter then uses. Settings' active profile is left alone. Nothing files a chapter's guidance on its own; an imported chapter still keeps its guidance as a profile, exactly as before.

- **Switching away from a chapter's own guidance asks first**
Picking another profile while the chapter holds guidance no profile carries opens that same copy dialog: *Create* keeps the text as a profile and then switches, *Switch without copying* drops it and switches, *Cancel* stays where it was.

- **A profile that cannot be saved says so**
Copying a chapter's guidance, starting a new profile, switching or renaming one now checks that the file actually landed. If the folder refuses the write, nothing changes and *Could not save the profile.* appears. Before, the new profile looked created and vanished at the next launch, with the chapter quietly falling back to Settings.

## Lemon MTL v1.240

Everything below changed after 1.163, the last published release. This is 1.240: seventy-seven versions later, in one download.

### Highlights

- **Arrow buttons move and turn the selection**
With a text box selected, the page bar becomes four arrows and two rotate buttons: the arrows move the box by the step set in Settings → Fonts, the rotate buttons turn it 5° a press. Hold either and it repeats every tenth of a second, and the whole press is one undo.

- **Hold the trash to take a box's fill with it**
A tap on the trash beside Run deletes the selected box. Hold it for half a second and the fill under the box is cleared too, so the original artwork comes back under it; one undo restores both.

- **A chapter keeps its own source language**
The run sheet's *Source language* row is saved with the chapter, so one project can be Japanese, another Korean or Chinese, while Settings stays on its own default. The pair the run used is what the `.csv`, `.khr` and `export.txt` name. A Korean page uses Hayai OCR v2.7 Supernova, which reads Hangul (about a second a box, 191 MB); CharSpot and the PaddleOCR tiers do not.

- **A project zip carries the languages and guidance it exported with**
The *Lemon MTL project* zip writes the exact source/target pair and the guidance into the scene, so an imported chapter keeps both instead of following the new phone's Settings. It carries nothing else of the run: the stage ticks and scope stay on the phone that has the chapter, the stage models and provider are Settings. None of them is in the zip. The guidance is also written beside the scene, with `export.txt` naming the pair and where it came from.

### The run

- **The project keeps its stage ticks, scope, ticked pages, languages and guidance**
A chapter owns the stages it ticked, its scope, the pages ticked in its drawer, its source and target language and its guidance, all saved with the project on this phone. A chapter that never ticked its own starts with all five, and a new chapter starts on *Current page* with nothing ticked. An export leaves the ticks, scope and page ticks out, so a *Lemon MTL project* zip carries only the pair and the guidance. The four stage models and the provider are one choice for the app: changing the OCR model in a chapter's sheet changes it in Settings too.

- **The source language belongs to the chapter**
The run sheet has a *Source language* row beside the target. Left alone it follows Settings; once picked, a chapter can translate from Japanese, Korean, Chinese or another source while Settings stays where it is. The `.csv` prompt, the `.khr` tag and `export.txt` name the same pair the run used. A Korean page uses *Hayai OCR v2.7 Supernova*, which reads Hangul at about a second a box; CharSpot and the PaddleOCR tiers do not.

- **Old chapters keep following your language settings**
Projects made before the run sheet could choose a language carry the old Japanese/English defaults. A chapter now follows *Settings → Translation* until you pick a language in its sheet; a pick, a new project and an imported chapter keep their own pair, and an export records it.

- **The stages run in the order the list shows, one page at a time**
Detection, Masking, Inpainting, OCR, Translation, and then the next page. A chapter finishes page by page, so a stop leaves the pages before it whole - translation included - instead of every page half-done. The progress bar is weighted by how long each stage takes on that page and only moves forward.

- **The notification names the page, not the file**
The progress line reads `Detecting page 4` for a one-page run, and `Detecting page 1 of 3` when the run covers more pages, counting the pages it will process. Masking, inpainting, reading and translating read the same way. The file name stays in the log, where it is useful.

- **The bubble detector is chosen with detection**
Detection's model drop-up has a dimmed *Detector* label above its models, then a divider and a dimmed *Bubble detector* label above *From the detector* and the downloaded bubble models, with their sizes and a tick. It is the same choice as Settings → Pipeline.

- **The provider and the models are one choice for the whole app**
The service and its model are picked once, in the run sheet or in Settings → Provider, and every chapter uses them. The four stage models are shared the same way: changing one in a chapter's sheet changes it in Settings too. The stage ticks are the chapter's own on this phone; its languages and guidance are its own everywhere.

- **The run sheet calls the service Provider**
The row that picks the translation service is labelled *Provider*, like *Settings → Provider*, instead of *Translator*.

- **Resume is as strong as Stop**
The wide run bar used to draw *Resume* at 70% opacity, which read as a disabled control. It now uses the same text colour as *Stop*.

- **A Korean page has a reader**
*Hayai OCR v2.7 Supernova* reads Hangul (and English) from the app's text boxes at about a second a box. It is the 191 MB reader, and the other readers do not read Hangul; a Korean chapter picks it.

- **A model name is not cut off**
The stage model drop-up measures its longest name plus its size and widens to fit (at least 240 dp, capped to the window), so *Manga OCR CharSpot small*, *PaddleOCR medium (PP-OCRv6)* and *Hayai OCR v2.7 Supernova* all read in full; the menu stays right-aligned to its arrow.

- **A provider with no model skips translation instead of failing**
A custom or local endpoint with no model chosen used to fail on every page. The run now drops translation and says why, the way a missing API key does, and names the fix when translation was the only stage.

- **The batch run uses its sheet's stages and the app's models**
The project list's sheet keeps its own stage ticks for the batch and uses the models picked in Settings; each ticked project still runs with its own languages and guidance.

- **Settings' Download fetches the models it lists**
The Pipeline tab now counts and downloads the models its own pickers name, even with a chapter open behind it.

- **Undo leaves the Processing sheet alone**
Undo and redo no longer revert the chapter's language or guidance. Undoing an edit used to flip them back to how they were when it was made.

- **The app no longer warns that a run is slow**
The project list's note no longer says on-device stages "can take a while", and the About card no longer tells you to raise Threading "if processing is slow". Both now describe what they do - a run keeps going in the background, and more threads buy more speed - because a page takes seconds. The "overnight" wording in the keep-screen-on row and the log note is gone too.

- **A failed run says so while you are away**
A run, or a page fill, that fails now plays the completion chime, the same one a finished run uses, and if the app was in the background it also posts a notification with the reason. Before, the progress notification simply disappeared and the failure was only visible after reopening the app. A failed run still waits as *Paused*, so Resume picks up where it stopped.

- **A failed page no longer stops the run**
*Skip failed pages* is on by default. A stage that fails on one page is recorded there, the later stages for that page are skipped, and the run moves on to the next page. The pages drawer prints `<stage names> stage failed` in red under the resolution. If any page was skipped, the run finishes *Paused*, not Done, so Resume retries those pages. A network error, a 400 or a short translation answer skips that page; a provider-wide 401, 403 or 404 still stops the run. *Settings → Pipeline* has the switch.

### Translation guidance

- **An imported chapter keeps the guidance it was exported with**
The archive writes the guidance the chapter ran with into the scene; on import it is saved as `Instructions/<project name>.txt`, and the chapter uses that file. Your own profiles are not touched, and editing the profile changes the chapter.

- **The profile button in a chapter's sheet is that chapter's**
Choosing a profile in the run sheet changes the open project only. *Settings → Translation* still sets the app default.

- **The sheet no longer pins the chapter's guidance**
Switching a profile, or just opening and closing the Processing sheet, used to copy the text into the open project - so it stopped following the profile, and a later switch could overwrite guidance it had. Neither happens now: a chapter follows the active profile until guidance is written into its own sheet.

- **Settings no longer overwrites the open chapter's guidance**
Editing the field in *Settings → Translation* used to copy that text into the chapter you had open, replacing guidance it had of its own. The field now changes the default only: a chapter that follows Settings picks the new text up at its next run, and a chapter with its own guidance keeps it.

- **Profiles can be cleaned in one go**
Every profile row has a tick. Tick a few and the trash deletes all of them after asking; a single profile still deletes on its own. The last profile cannot be deleted. A name too long for its row is cut in the middle, so the end stays readable. A chapter that used a deleted profile falls back to the one that takes its place, text and all.

- **A deleted profile waits in its own recycle bin**
*Recycle bin…* in the profiles window opens over it and lists the guidance files deleted from it, each with *Restore* and *Delete forever*. Its *Empty bin* removes guidance files only; the project bin in `Trash/Projects` is untouched. A folder an older build left directly in `Trash` is moved into `Trash/Projects` once. The button is dimmed while the bin is empty, like the project list's.

- **A renamed or deleted profile stays renamed or deleted**
Profiles made before phone storage was granted are copied out once now, not on every load. Before, renaming *Default* left the old name behind as an empty second profile, and a deleted profile came back from the stale private copy.

- **A guidance file that could not be copied is reported**
The first-grant copy writes each file under a `.part` name and renames it, retries twice, and leaves the migration unfinished if a file still fails. The profiles window lists the missing files with *Retry*, and the next launch tries once more; the file is not silently dropped. The old single guidance file is moved into the private folder before the grant too, and the pass is serialized.

- **The pending guidance line is where the guidance is edited**
Settings → Translation and the run sheet's Output show the same "could not copy" line with *Retry*, so the notice is reachable without opening the profiles window; dismissing the window's line no longer hides the only way to retry.

- **A storage grant reads the guidance from the files**
The restore reloads the instructions folder after the mirrored settings, so the editor, the profile list and the pending copy come from the files rather than the older stored text; an external edit is not replaced by saving the preference.

- **Switching provider keeps the profile state**
The profile list, its recycle bin and the pending copy line survive a provider switch; before, rebuilding the settings state reset them until the profiles window was opened.

- **The guidance field reads the file when it appears**
Opening *Settings → Translation* or the run sheet's Output re-reads the profiles folder, so a guidance file edited in a text editor is what the field shows. A run also reads the folder before it starts, so it sends the guidance the file holds rather than the copy loaded at launch; a draft typed a moment earlier is written first, and a reload never discards keystrokes in the field.

- **A rename to a taken name gets a number**
Renaming a profile to a name another profile already holds appends ` (2)`, ` (3)` …, like renaming a project, instead of refusing the rename. A full-length (60-character) name keeps its number instead of being truncated onto the existing file.

- **Renaming a profile starts in the name field**
The rename window opens with the keyboard up and the caret in the name, so renaming is tap, type, done.

- **A chapter's guidance says where it comes from**
The button above the field names the profile the text belongs to, and the two always match: deleting a profile, or creating one, no longer leaves one profile's name over another's text. Text typed with no profile of its own reads *This project*.

- **A new profile in a chapter's sheet belongs to that chapter**
Creating one there gives the open project a blank profile and leaves the default in *Settings → Translation* alone. Saved guidance of the chapter's own is filed as a profile first, so nothing is lost.

### On the page

- **A deleted text box takes its cleanup with it**
Hold the trash beside Run for half a second: the box is deleted and the area it was filled in is cleared, so the original artwork comes back under it. A tap still deletes the box alone and leaves the fill. The areas are the ones the fill covered before translation trimmed the box; the whole hold is one undo.

- **The arrows move, turn and repeat**
With a box selected, the page bar becomes four arrows that move the selection by the step set in Settings → Fonts, with a rotate button on each side that turns it 5°. Press one: the first step lands at once, then again every tenth of a second until you let go, and one undo puts a whole press back.

- **A held arrow no longer opens the pages drawer**
Holding a move or rotate key and letting the thumb drift sideways used to open the pages drawer partway through the hold. The drawer's swipe is off while one of those keys is pressed, so the hold only steps the selection; a normal edge swipe still opens the drawer.

- **A size step, a crop and a resize keep the text on its lines**
A word no longer moves to the next line when you step the font size, let go of a corner resize or close the text editor. The app records the lines the text is drawn on and reuses them while the words are unchanged; editing the translation, or changing its face or writing direction, wraps it naturally again.

- **The eraser and the inpaint brush show the cleanup under the mask**
With the mask eye on, the canvas now draws the page in three layers: the artwork, then the cleanup layer, then the red mask. The cleanup is shown as itself rather than tinted red, so the previous fills stay readable under the mask; both tools draw it even when the cleanup eye is off. The open opacity row still tints it red.

- **The mask belongs to the eraser and the inpaint brush**
Choosing either tool brings the Properties mask eye up, so the red hole is already there, and leaving them takes it down again. The strip's slider is now *Mask* and sets how strongly the red wash is drawn; the cleanup stays underneath, and moving the slider turns the eye back on if it was shut.

- **Font size has a stepper in Properties**
The Font size row now wraps its number in `<` and `>`, four points a tap - the same step as the bar above the page. The preset list keeps the left half of the row and the steppers the right, so the number is as wide as Border width's and the two pairs line up.

- **The text tool also moves, resizes and rotates a box**
Pressing a box with the text tool selects it. From there a drag moves it, a corner grip resizes it, the grip above turns it, and a long press opens its menu. A tap on empty canvas still draws a new box, and a double tap types into one.

- **Long words hyphenate instead of shrinking the text**
When text does not fit at all, long words are split with a hyphen and the box keeps its size. A box whose text fits looks exactly as before.

- **A box the balloon fit touched now trims like any other**
A short line in a tall balloon is cut to its text when you deselect it, like any other box.

- **A cropped box no longer leaves its source lettering behind**
A fill after a crop still erases the lettering the mask was made for, even outside the new frame. Deleting the box still drops its area, and a project written before this version falls back to the box itself.

- **One opacity slider at a time, each with its own level**
The eye's row has a level of its own and draws the page while it is open, even with the layers hidden. The eraser and the inpaint brush carry a second slider beside the brush size; it is the *Mask* now, and only one slider is on screen at a time. Each keeps its value across tool switches, and both apply live while you drag.

- **The magnifier shows where the page ends**
Brushing near an edge no longer slides the artwork under the ring.

- **The text steps aside while you paint**
With the brush, the eraser or the remove brush in hand, the canvas shows the page without its text layers, so the artwork under a translated line is what you paint on. Switching back to Select, Text or the colour picker brings the words back.

- **The eye is one icon, with a gap around its slash**
Every show and hide button uses the same eye. When crossed, the slash cuts a transparent gap through it.

- **Back leaves the editor last**
Back closes one thing per press: the text editor, a menu or a sheet, the cleanup opacity row, a non-Select tool, a selected text box. Page ticks stay ticked, and the project closes last.

- **Undo and redo step aside while a text box is edited**
With the inline editor open, the title bar's undo and redo arrows are dimmed, so a stray tap cannot revert the scene under the keyboard. Done, Back or a page change brings them back.

- **Tap the source text to copy it**
With the inline editor open, the header reads *Source text:* and tapping the source line copies it. The translation field below stays editable, and there is no extra button. Android's own “Copied” is the confirmation.

- **The title bar says which page you are on**
It names the page, the imported file and the size: `page 9 · 00149 · 1350×1920`.

### Projects and pages

- **The project row's menu holds every action**
A row keeps its tick and a three-dot menu: *Delete*, *Archive*, *Set as translated*, *Rename*. With projects ticked, the first three act on all of them, and archiving asks first.

- **Every project says when it was last opened**
It sits on a second line under the details, and the *Last open* sort orders by it. A background run counts as use, so a chapter left processing moves up too.

- **A project's run state sits with its date**
*Running*, *Paused* or *Queued* now follows the last-open time on that second line instead of sitting on the page count.

- **A project reopens on the page it was left on**
Closing the app no longer sends a chapter back to page 1.

- **Ticked pages stay with the chapter**
Pages ticked in the drawer are saved with the project. Leave and reopen and they are still ticked; a deleted page is dropped. A new chapter starts with nothing ticked.

- **The page moves act on the ticked pages**
With pages ticked, the page menu reads *Move 2 selected pages up*, *Move 2 selected pages down* and *Move…*, and moves all of them. They move together, a page already at the edge stays put while the rest move, and *Move…* puts the ticked pages at the position you type, in their order.

- **A new project shows up at once**
Creating or importing a project scrolls the list to the new row. Before, it landed out of view and the button looked like it had done nothing.

- **A new chapter starts in the language set in Settings**
New projects now take the target language from Settings. Before, they always started at English.

- **Leaving a project puts the toolbar back on Select**
A brush picked for one page is no longer in hand in the next project.

- **The recycle bin is always on screen**
The entry is dimmed while the bin is empty instead of hidden.

### Exports

- **The export quality reads `< 100% >`**
The quality is one field with the number and `%` inside it, a 5 % step on either side, and a narrower format dropdown beside it. Typing a value still works.

- **The lowest export quality is 5 %**
The stepper stops at 5 %, where the page was unreadable anyway. Typing a lower number gives 5.

- **Small numbers can be typed again**
Typing 15 in a field with a minimum of 5 now gives 15. The floor used to rewrite the text as you typed, so it came out as 55. A number above the maximum still snaps down to it.

- **A project archive carries its languages and guidance, and nothing else of the run**
Exporting writes the scene with the exact source/target pair and the guidance it used, both marked as chosen, and writes the guidance beside it as `<profile>.txt` (or `project.txt`), plus `export.txt` naming the project, the pair and where the guidance came from. An imported chapter keeps both. The stage ticks, scope, stage models and provider are not in the zip: the ticks and scope stay on the phone, and the models and provider are Settings.

## Lemon MTL v1.163

- **The pages drawer numbers its rows**
Every page row starts with its place in the project, before the thumbnail, so the number matches the page bar's n/total, the go-to field and the *Select…* range without counting rows by eye.

- **Lists select by sliding**
Long-press a row in the project list, the pages drawer or the layer list and drag up or down: every row the finger passes takes the state of the row it started on, a fast flick cannot skip one, and sliding back puts the rows it left the way they were. Holding near the top or bottom scrolls the list. The project row's long-press menu moved to a three-dot button to make room for the gesture.

## Lemon MTL v1.161

- **The update window lists every release you missed**
When the app is a few versions behind, the window now shows the notes of each release between the installed one and the latest — newest first, each under its version number — instead of only the newest one. Up to ten are listed; the release page has the rest.

## Lemon MTL v1.160

- **A downloaded update stays downloaded**
The update APK is kept in `Lemon MTL/Updates/` instead of the cache, and the transfer resumes from the byte it stopped at if the app is closed or the connection drops. Cancelling the installer, dismissing the update window or leaving the app no longer costs a second 106 MB download, and the window reads *Update downloaded, install now* once the file is complete.

## Lemon MTL v1.159

- **An export replaces its file cleanly**
Exporting over an existing archive now overwrites that same file and moves its modified date, instead of deleting it first and creating a new one; a chosen folder no longer leaves a `(1)` copy beside it. Two exports can no longer run at once and silently overwrite each other.

## Lemon MTL v1.157

- **Updates install from inside the app**
A newer release opens a window with each change and its explanation, plus four full-width actions: *Ignore this update* stays quiet until the next release, *Remind me later* closes it for this launch, *Download on GitHub* opens the page, and *Download and install now* fetches the APK and opens Android's installer.

- **A single text box can be re-masked and refilled on its own**
Select the broken box, tick *Masking* and *Inpainting*, and run. The chosen masker reads just that box and the fill uses the result, so every other box keeps the mask it had. With *From the detector* a hand-drawn box is masked from its own lettering.

- **The mask is a layer you can see**
*Properties* has a *Mask* row with an eye: it draws the mask as a red wash over the page, so even a masking-only run shows what it changed. An export never includes it.

- **Mask dilation can be armed for one run**
The masking drop-up in the run sheet now carries *Mask dilation* with a *one run* checkbox. Checked, the value applies to the next successful run, then the box unchecks and the slider returns to the global setting; unchecked, it writes that setting, which Settings → Pipeline still shows.

- **Archived and the recycle bin say which projects are translated**
A project marked *Translated* keeps the mark in *Archived…* and in *Recycle bin*: its page count and the mark share one line, and the date sits on the next, so a finished chapter still says so while it waits there or after a wrong delete.

- **The Text tool only draws on empty canvas**
A press or tap on an existing text box no longer puts a new box on top of it, and a drag from there pans the page. Double tap a box with the Text tool to open its editor; the tap that follows a box you just made still opens that one too.

- **A light brush has no outline while you draw**
The stroke trail is the brush colour alone. The dark hairline that used to surround a white or pale brush is gone, so a white brush on white paper becomes visible when you lift the finger.

- **Hayai OCR is selectable again**
*Hayai OCR v2.7 Supernova* is back as a reader at 191 MB: it batches boxes whose crops are alike, reads about a second a text box, and follows vertical and turned text. CharSpot stays the default.

- **Every model downloads from one repository**
All 22 files now resolve through `finnuen/lemon-mtl-models`, including the Hayai prefill and decode graphs, so no weight depends on another author's repository.

- **Detection settings sit with detection**
The layout model's three thresholds and *Reset to default* appear only when that detector is picked, and *Remove combined text boxes* moved above *Bubble detection*.

## Lemon MTL v1.145

- **Exported pages can be numbered in their own order**
Settings → Pipeline → *Remove original name* drops the original page name and names each file `001`, `002` … instead of `001_<original name>`. *Page number digits* beside it sets the width from 0 to 4: three by default, and 0 removes the number so the exported file uses the page's original name. Two pages with the same name get `_2`, `_3` … instead of overwriting each other.

- **A Comic archive can be written as ZIP**
Settings → Pipeline → *Export archive as ZIP* writes `<project>.zip` instead of `<project>.cbz`. The export sheet renames the option *Comic archive (ZIP)* and says so.

- **An untranslated page can show its OCR text**
Settings → Translation → *Show source if translation is empty* draws the source lettering in a box that has no translation yet, on the canvas and in an export. The stored translation stays empty.

- **About names every pipeline stage**
The *This install* card now reads *Detection*, *Bubble*, *Masking*, *OCR* and *Inpainting* before each chosen model, so bubble detection and the detector's own mask are no longer unlabelled.

## Lemon MTL v1.139

- **The app stays usable while a run finishes**
A run left executing in the background no longer blocks the project list with a dialog. Its projects read *Running* and open read-only (pan, zoom and selection work; an edit shows a warning), a banner offers *Stop run*, and every other project opens and edits normally.

- **Finished projects move to Archived**
Long-press a project and choose *Archive*; its folder moves to `Lemon MTL/Archived`. *Archived…* beside *New project* restores it or deletes it for good.

- **A page switch fits the page**
The page you move to is fitted to the screen, so a different page size no longer lands cropped or tiny.

- **A resize previews the snapped size**
The drag draws the whole-point size the release stores, so the text no longer shifts when you lift your finger.

- **The Text tool edits without switching**
After creating a box, a second tap on it opens the editor; a drag still draws a new box.

- **The instructions field starts at the top**
Focusing the guidance textarea leaves the caret at the beginning instead of scrolling the whole text to the bottom.

- **A list run warns first**
The run sheet started from the project list says in two lines that the run cannot be undone; create a backup if you aren't sure.

- **The log opens from About**
*Open current log* hands this launch's log to a text viewer, and *Open log folder* opens `Lemon MTL/logs` in the Files app.

- **The .khr note warns about flattening**
The export sheet says `PAGE LAYER AND CLEANUP LAYER WILL BE MERGED WHEN EXPORTED AS .KHR, DON'T USE IT AS BACKUP.`

## Lemon MTL v1.134

- **The translated sheet is named plainly** - the CSV prompt now asks for `<project> translated.csv`, with a space instead of the underscore, and a returned sheet with either name still finds its project.
- **The stage model list shows sizes** - the `[▼ | Run]` drop-up is narrower and right-aligned to its arrow, lists each downloaded model's size beside its name with a tick on the current one, and uses a darker panel.
- **Deleting one PaddleOCR tier keeps the shared dictionary** - the small and medium readers share `paddle_v6_dict_18708.json`; deleting either leaves it for the other, and the last installed tier removes it.

## Lemon MTL v1.131

The end result, not the road that got there: anything that was added and later removed is simply not here. The commit history has the detail.

### Highlights

- **Auto-fit to bubble** - a balloon model of its own runs after detection, and the translated text is fitted once to 50-150 % of the balloon. At the default 90 % with the comic text bubble detector, a chapter needs far less box-by-box resizing after the run. The minimum font size still wins, and a fitted box keeps the percentage instead of being cropped back to its glyphs. A curved outline, a long word or a merged pair can still leave some space, but most balloons are handled.
- **About 5-10 seconds a page** - the default stages (AnimeText YOLO12N, the comic bubble detector, the detector's own mask, CharSpot nano, Hayai Inpaint Nano) finish a page in five to ten seconds on a phone, where the earlier pipeline could spend two minutes on one page and leave you watching it.
- **A dozen chapters in one run** - tick any number of projects and run the same stages on all of them, in order and in the background: start it, lock the phone, go to sleep.
- **A failed run resumes instead of starting over** - a process kill or a translation that dies leaves the project as a paused run with the stage and page it reached. Resume sends only the pages whose stage is still missing, so the chapter does not pay twice for the work it already finished.
- **On-device translation in About** - About → Translation service now points to Helldez/BigMoeOnEdge (serve on network → Local endpoint) and fumetodev/Hy-MT2-1.8B-JP-Manga-Finetune-v2-GGUF.

### Pipeline

- **Detection is a choice** - AnimeText YOLO12 in five sizes, N by default, or the koharu layout model that also finds balloons, panels and sound effects.
- **Thresholds are set where they belong** - each AnimeText size uses the score its model card recommends; the layout model gets three sliders under Detection, live when it is picked and dimmed when it is not.
- **Masking is its own stage** - detection always builds the detector's own mask; the run sheet's stage 2 rebuilds it with the comic text mask, which marks just the letters at about a second a box, or keeps the detector's when that is the choice. It runs on boxes already found, so a mask can be changed without detecting again; the pipeline still translates after OCR and fills last.
- **Every model stage picks its model where it runs** - the run sheet's `[▼ | Run]` split lists the models already downloaded for that stage (the current one too), so switching between them no longer means a trip to Settings.
- **Model lists open upward** - a stage's arrow lists its downloaded models above the row; Masking used to be the one that opened downward.
- **Download all models** - one button under Settings → Pipeline → Downloads fetches every size of every stage, with the remaining size on the label.
- **The download button says what is there** - when the selected models are installed the button stays, dimmed, reading *Selected model is downloaded* instead of disappearing; *All models are downloaded* does the same for the full catalogue.
- **The mask follows the lettering** - a caption's dotted frame, a drawn arrow and the paper inside a balloon stay, and a page without a mask is rebuilt from its boxes instead of painted over.
- **A fresh install starts small and cool** - the defaults are AnimeText YOLO12N, the comic text bubble detector, the detector's own mask, CharSpot nano and Threading at one core: a 37 MB download and the quietest first run. The About tab's *Processing* card says which way to turn each knob when a page comes out wrong or a run is slow, and that Android slows a background app: a floating window or split screen can keep the run at full speed because the app stays visible.
- **About reads in the order it is needed** - updates and the processing tips first, then the translation service and the workflow, project storage, privacy, and the logs last.
- **OCR is a choice** - Manga OCR CharSpot spots characters with a learned reading order (42 MB, or 7 MB for the nano that a fresh install runs; Japanese only), or PaddleOCR PP-OCRv6 finds and reads lines in two sizes, small and medium: Chinese, Japanese, English and 46 Latin-script languages. Its 6 MB tier is not offered: it has no kana at all.
- **The run sheet picks the translator** - a provider dropdown between the target language and the model, listing only services that have a key (a custom endpoint with a base URL counts), so what it offers is what can run.
- **Any number of custom endpoints** - created from the provider window's *+ Custom endpoint*, each with its own base URL, key, model and favourites, and each renameable and deletable; the list is favourites first, then the services, then yours. A model can be typed in the model window when the endpoint does not list one.
- **Local endpoints, streamed** - *+ Local endpoint* is a custom endpoint for a model on the phone or the LAN: no key needed, the answer streams in as it is written and the run strip counts the characters received, there is no total timeout (ten minutes between bytes is the only limit), a timeout is not retried, and Stop cancels the request.
- **Eleven translation providers** - Gemini, OpenAI, DeepSeek, OpenRouter, Groq, Mistral, xAI, Together, OpenCode Go and DeepL, each with its own key, model and favourites.
- **Translation is one page per request** - each page's segments go out together and its answer is written back before the next page starts, so a slow or dropped call costs that page and no more; the .csv export is the way to hand a whole project over in one go.
- **A model's echoed segment number is dropped** - some models answer `5: Everyone was worried.` instead of the text alone; the number and its colon are removed, while a real time or score (`5:30`, `2:1`) is kept.
- **Inpainting is the model's job** - every masked pixel goes to LaMa Manga or Hayai Inpaint Nano; nothing in between touches the page.
- **Stages run alone or together** - a run with both translation and inpainting reads and saves every page first, then translates, then fills; detection, masking, OCR and translation each have their own Run too.

### Editor

- **Auto-fit typesetting** - the translation is wrapped and sized to the balloon, with font, colour, outline, alignment and writing direction per layer.
- **Rotation and diagonal text** - a box turns freely and snaps within 6° of 0/90/180/270; two turned detection passes find slanted captions. Turning a box changes only the angle: the font size and the line breaks are exactly what they were at 0°, and the box keeps its footprint.
- **Vertical CJK, rotated Latin** - upright columns for Japanese, a transposed frame for Latin in a vertical box.
- **Brush, eraser and remove** - a loupe above the finger shows the brush at magnification; only the release paints. The loupe sits below the finger when there is no room above it.
- **The brush loupe keeps one size** - the glass no longer grows with the brush: it stays a standard disc, the brush is always a quarter of it, and the magnification follows the brush instead (a 160 px brush is shown below 100 %, a 16 px one enlarged). The brush ring sits where the brush really is even at a page edge, instead of staying fixed in the middle while the artwork shifts.
- **The brush paints from the first pixel** - every move adds a dab; the old radius-sized step left a short drag doing nothing until the finger had gone far enough. The gesture detector no longer restarts when the tool changes, so the first touch after picking a brush is not lost either.
- **Edge swipes leave painting tools alone** - the left and right edge strips open the drawer and Properties only with Select or Text, so a brush stroke near the margin cannot open a sidebar.
- **Font size, and the box follows it** - the size control stores an actual whole-point size; changing it scales the box to fit the lettering without re-wrapping the text, so a larger value no longer overflows the frame and a smaller one no longer needs a grip drag. With several boxes selected, +4 steps each from its own size (20 -> 24, 24 -> 28); a typed decimal is rounded up. Dragging a box grip still resizes the font and snaps the fitted size to a whole point, so the number field stops showing decimals after a resize. Focusing the size field also brings the selected box above the keyboard. 0 returns to auto-fit; a legacy decimal size is kept until the box is resized.
- **Font-size steps keep the line breaks** - `<` and `>` scale the box purely in the text's own inner space. The renderer gives a pinned size a 2 % per-side layout margin instead of putting it in the box, so a tight stage-placed box no longer wraps or hyphenates at the next size, and the margin cannot pile up on repeated steps: 28 -> 68 -> 28 returns to the same tall box instead of a wide one with the text in the middle. Tested on the 21 pt "Do you…" box and the "I'm talking to you." box from 28 to 68 pt.
- **Text fields start at the end** - a rename dialog, the inline editor or a settings field that takes focus puts the caret after the last character instead of before the first, so typing continues the name rather than reversing it. A tap still places the caret, and an edit in the middle keeps its place.
- **A box is cut to its text when it is left** - deselecting it, closing the editor after typing a translation, or the end of a translation run trims the frame to the lettering the renderer drew, at the size on screen: the text does not move, change size or wrap again. The alignment edge and the block centre stay put, so only the empty space goes; a balloon's roomy frame becomes the text's own box, which then follows the text. In a run that also inpaints, the crop waits for the fill, because the fill reads the roomy frame to build its mask. An imported koharu block fixed with `fit = none` keeps its size and only loses the frame; a turned box that is not a centred horizontal block and a blank box are left alone, and one undo brings the old frame back. A tall narrow box crops too: the frame gets exactly the room auto-fit needs to keep the drawn size, so a two-line translation in a thin vertical balloon no longer keeps its empty space above and below the text.
- **The dashed borders are easy to see** - the dashed-square toggle at the right of the page bar draws a 2 dp outline with longer dashes, measured in dp, so the box edges stay readable over screentone and in dark mode.
- **The font follows the box while it is dragged** - resizing with a corner grip re-fits the text on every frame, not only when the finger lifts.
- **A box the translation pushed past the page stays there** - the page edge no longer clamps a box: growing for a longer translation or the minimum font size can leave it over the margin, and resizing it afterwards does not snap it back inside the artwork.
- **A rotated box keeps its footprint, and its type** - turning a box no longer grows it or re-wraps its text: the text is laid out in the box's own unrotated frame at the size it already had, then turned with the frame.
- **A second tap on a paint tool returns to Select** - tap the eraser to paint, tap it again to put Select back; Select itself stays Select.
- **Long press says Unselect for a selected box** - and takes it out of the selection; an unselected box still offers Select and joins the selection. The menu opens just clear of the finger, so lifting after the hold no longer fires its first action.
- **Finished messages sit above the page controls** - the completion banner is lifted over the page bar and tool row instead of covering them.
- **About names the install** - version and build, Android version and device, the four pipeline models, the translator and model, and the storage folder with the free space beside them.
- **Double tap to edit** - tap selects, double tap opens the editor, and a tap on another box hands the editor over.
- **Undo that covers selections and fills** - replaced overlays are kept by name, so a single undo restores the page.
- **Instructions in the run sheet** - the same editor as Settings (the profile button and the field), so the guidance can be switched and edited where a run is set up; both places share one component, and the sheet's field is finally multi-line like the other.
- **The instructions save themselves** - no Save button: the text lands a second after typing stops and immediately when you leave the screen, and *+ New profile* moved into the profile window where it belongs.
- **The profile list is read when the window opens** - a cold start could show it empty until a profile was created; the window now re-reads the folder and says *Reading profiles…* while it does.
- **Cleanup opacity from the eye** - hold the page bar's eye and a slider floats over the bottom of the canvas, showing the same 80 % the brush strip edits and previewing it on the page without moving it; a tap closes the row, and with it closed a tap still hides and shows the page.
- **The eraser paints the cleanup red** - while the eraser is in hand the cleanup overlay is tinted bright red, so the area it will remove is obvious; exports keep the real colours.
- **A translation that dies no longer costs the chapter** - a page whose request fails on the network is retried twice, and the pages that landed are saved; a run that still fails says which page stopped it and how many are done, so Resume finishes the rest instead of redoing all of it.
- **Tapping another box while editing moves the editor to it** - the tap is judged where the finger lifts, so a near-miss on the neighbouring box no longer closes the editor and zooms out, and the keyboard stays up across the switch.
- **A canvas gesture leaves the editor open** - panning, pinching and double-tapping zoom the page under the card instead of finishing the edit; Done, Back, a page change or leaving the project close it. Tapping artwork used to commit the draft and snap the view back, which made it impossible to inspect the box while typing.
- **A trash beside Run deletes the selected box** - the Run button's shorter red neighbour, dimmed with nothing selected; tap it and undo brings the box back. The long-press menu's Delete is the other route.
- **The eraser is only an eraser** - double-tapping a text box no longer deletes it; use the long-press menu or the RunBar trash.
- **The scope pill fits its content** - its right inset now matches its left instead of stretching to the bar and leaving a gap; the trash button takes the freed room on its left, so the row stays even.
- **A white brush leaves a visible trail** - the live stroke gets a hairline dark edge, so covering lettering on white paper shows where the brush is, and the brush loupe draws the stroke as it is made instead of the page as it was.
- **The brush loupe is farther and wider** - it magnifies less and sits well clear of the finger, so a line can be aimed without the glass crowding it.
- **Copy and paste inside both text fields** - source and translation each carry paste and copy at the field's right edge, so text moves in and out without selecting it first.
- **The global minimum font size is applied once** - after OCR and after translation, a box whose text would draw below it gets a larger **frame** so its auto-fit reaches the minimum; the frame may extend past the page/image rather than keep the text overflowing the box. No font size is pinned, so the box can be reduced afterwards. A size you choose or a box you resize is marked, and a later run leaves it alone; Settings → Fonts → *Apply minimum font size* does the same for the whole project once. A crop's pinned size is not a choice: when it is below the minimum it is raised too, so running Translation only enforces the minimum on boxes that were already cropped. The setting is not a permanent floor.
- **Outline width and font size from the canvas** - the bar shown with a text box selected carries both: outline steps a point a tap, font size four points a tap, and the Properties Border width field has the same `<` `>` pair. The *Fit to balloon* and *Sound effect* chips are gone; a box keeps the frame it was drawn on.
- **The editor fits the box to 50 % of the canvas** - no 250 % ceiling, and the box is shown at a readable share even when it is tiny, with room around it.
- **Gestures are written down** - the About tab lists them: double tap to edit, hold for the layer menu, hold the eye for cleanup opacity, double tap empty canvas to zoom, and the page arrows' hold-to-jump.
- **A half-drawn page can no longer flash** - renders run one at a time and a cancelled redraw cannot publish over the page on screen, which is what left a white block until the page was reopened.
- **A page moves by number** - the row menu's *Move…* takes a destination position, so an imported page at the end of a chapter no longer has to be walked into place one Move up at a time. The Rename and Move dialogs focus their field when they open, so the keyboard is ready without another tap.
- **Undo history survives leaving a project** - going back to the project list and reopening a project keeps its undo and redo steps for the rest of the session. Only closing the app clears them, unless *Keep undo history* in Settings → Pipeline is on: then up to 20 steps per project are written into the project folder and read back after a restart, keeping the cleanup overlays those steps need instead of sweeping them. *Lemon MTL project* exports can carry the same history (*Include undo history*), so an imported zip comes with its arrows, and a page-scope zip carries only those pages' steps.
- **The API key is a small vault, shaped exactly like the Base URL field** - one box with paste and X inside its right edge. Tap it while it is empty (or press the paste button, or long-press a stored key) to unlock it; while focused the whole key is visible and editable, Copy and Cut are removed from its selection menu (including the newer Compose menu, which the old toolbar alone did not reach), and the same paste button puts a clipboard key in (sanitised of line breaks). Once it loses focus it locks again: dimmed, untappable, showing only the first and last few characters (`AIza…GHIJ`). X clears the stored key. The field asks for no password keyboard, and the window keeps `FLAG_SECURE` off, so screen mirroring keeps working while the key is entered. It saves when the field loses focus (a tap on empty space or the keyboard's Done), when the tab or provider changes and when Settings is left, so there is no Save button. A half-typed translation is written before the project closes, so closing from the drawer keeps the last line.
- **The minimum font size starts at 20 px** - a fresh install (or one that never touched the setting) applies at least 20 px instead of Auto; an explicit Auto or another size is kept.
- **Ticks everywhere** - pages, projects and text boxes are ticked, *Select…* takes all, none or a range, and the delete button deletes what is ticked after asking. Project rows carry their 1-based number at the left, so a range is read off the list instead of counted by eye.
- **The range hint shows the real list** - *Select…*'s field reads the real last position, `1-15` for a 15-page project or `1-28` for a 28-project list, instead of a fixed `10-20`, so the last position never has to be guessed.
- **The page rail says what is in a page** - `n text layers`, then `Translated` when every layer has translation text or `Partially translated` when only some do, and `Cleanup layer` when the page has one. It used to say `n layers`, which counted the cleanup and mask as layers too.

### Files

- **Five exports** - images (PNG, JPEG or WebP with a quality), CBZ, koharu `.khr`, a project ZIP and a translation CSV, to the app's own tree or a folder you pick.
- **A koharu round trip keeps the font and the size** - a library face exports as its own family (`BadaBoom BB` no longer becomes CC Wild Words), and the block carries the size the app actually draws, not the 24-point base. Its frame is the balloon the app fitted, and the import picks the exact face again; older `.khr` files that already lost the family cannot be repaired.
- **A deleted project stays deleted** - a run cancelled just before a delete no longer recreates the folder in Projects, and a project closed just before the app exits writes its undo history again on the way out.
- **An import reports in the strip** - the project list's Import shows its progress there, like an import inside a project, instead of appearing to do nothing on a batch.
- **A truncated image is skipped** - an import checks the image's end marker, so a stream that stopped early cannot become a half-black page.
- **Projects are folders** - plain files in phone storage you can copy or back up, kept out of the gallery.
- **The project list sorts** - newest first (the default), oldest first, last used, A to Z or Z to A, most or fewest pages. Last used is stored on the project, so it survives a restart; an older scene falls back to its creation time. Numbers in a name sort by value ("Chapter 2" before "Chapter 10"), the choice is remembered, and the list re-orders at once.
- **A project can be marked translated** - long-press its row and choose *Set as translated*; the row then reads `… · English · Translated`, and the same hold clears it.
- **Long project names keep their ending** - the title is shortened in the middle, so `Backwater Dungeon: My Trusted Companions Tried to Kill Me chapter 10` reads `Backwater Du…Me chapter 10`.
- **Deleted projects wait in the recycle bin** - the project trash moves the folder to `Lemon MTL/Trash` instead of removing it, and a Recycle bin entry above the list restores it or empties the bin. Each entry shows its page count beside the deletion time, and the same middle ellipsis keeps a long name clear of Restore. Android's recycle bin handles media only, so a project folder needs its own.
- **A translation CSV round trip** - the export carries the instructions, and a returned sheet is matched by key, page and index, or a unique source; a blank translation never overwrites.
- **Projects survive a reinstall** - with all-files access, and so do fonts, models, instructions and settings.

### Runs

- **Runs are sessions** - pause, resume and queue; one runs at a time and the others wait.
- **Closing the app pauses** - only Stop ends a run, and Stop asks first.
- **A killed run resumes per stage** - the log remembers which stage finished on which page.
- **A failed run resumes where it stopped** - a translation that dies partway leaves the run paused instead of throwing it away, and Resume sends only the pages whose translation is still missing, not the ones already saved.
- **Resume keeps its activity row** - the old failure line's 6-second removal is cancelled when the run is resumed, so the strip shows the run it came back to instead of disappearing.
- **Run saves the instructions first** - a guidance draft typed in the run sheet is written before the first request, so the page cannot go out with the previous text.
- **A stage writes only what it owns** - an edit typed while a run works survives.
- **Background processing and a log** - a foreground service and a wake lock keep a run alive through Home and screen-off, and every launch writes a log file, ten kept.
- **A swipe from Recents no longer cancels the run** - the run and its log writer live outside the activity, so the service stays up and the chapter finishes while the app is gone. Reopening it while the run works shows a *Still processing* dialog (Stop run, or Close Lemon MTL); the notification is the progress. Close still pauses and closes: the log stays and the next launch offers Resume.
- **A background run is throttled less** - the pipeline's CPU pool runs at display priority, a high-performance Wi-Fi lock keeps the radio awake with the screen off, and Settings → About → Processing offers the battery-optimisation allow-list so Doze and OEM freezers leave the run alone.
- **The progress notification shows at once** - the foreground service asks the system to show it immediately instead of after its usual delay.
- **The screen can stay on during a long run** - Settings → Pipeline → *Keep screen on while processing* holds the display awake only while a run or export is working, and lets it sleep once the work ends. Off by default; turn it on for a bulk project, a long chapter, or a run left overnight.

### Look

- **Five palettes, ocean by default** - and the light canvas is a tint of the palette, not white.

### Documentation

- **The README describes the current app** - rewritten around the five-stage pipeline, the model catalogue, storage and the build, with a new overview screenshot, and the third-party licence list covers the current models.

you may need this app too, in case your chatbot doesnt provide download button for the .csv file.

## Lemon MTL v1.0

- **First release.** A native Android port of koharu: detection, OCR and inpainting run on the phone, and translation uses the service you choose (Gemini, OpenAI-compatible, or DeepL).
- **Editor.** Text layers with their own font, size, colour, outline, alignment, rotation and vertical CJK; brush, eraser, eyedropper and a remove brush that inpaints what you paint.
- **Projects in phone storage** under `Lemon MTL/Projects/`, plain files that survive an uninstall.
- **Import** images, ZIP/CBZ chapters, koharu `.khr` projects, Lemon MTL `.zip` archives and a translated `.csv`.
- **Export** PNG, JPEG or WebP at the quality you pick, a CBZ, a koharu `.khr`, a Lemon MTL `.zip` or the OCR `.csv`, into `Lemon MTL/Exports/<format>/`.
- **Fonts** are koharu's own Hugging Face set — 1,019 faces, each drawn in its own face in the list, fetched when you pick one, with a search and a star.
- **Models.** LaMa inpainting ships in the APK; the detection and OCR models (708 MB) download from Hugging Face the first time a run needs them, verified by SHA-256. Until they arrive the app is a working editor.
