Direct download latest

Android        :  https://github.com/finnuen/LemonMTL/releases/latest/download/LemonMTL.apk

# Lemon MTL for Android

Lemon MTL is a native Android app based on [Koharu](https://koharu.rs), the desktop manga translation editor. The editor, font library and renderer all run on the phone, and translation goes to the provider you choose. No account, companion server or desktop app is needed.

## Runs on modest phones

The smallest models download first, so a fresh install is the lightest and fastest setup.

- **System requirement:** any 64-bit phone on Android 8.0 or newer.
- **Speed:** about **5 s per page** at its fastest with the smallest models. Translation time is extra and depends on the provider you choose.
- **Storage:** about **200 MB** installed — the app (about 107 MB) and the smallest model set (about 37 MB) — plus room for fonts and projects.

<p align="center">
  <img src="docs/lemon-quick.gif" alt="Lemon MTL: a quick look at the editor">
</p>

## What it does

A page goes through five stages - detection, masking, inpainting, OCR and translation - and a run works through one page at a time across all five, so a chapter finishes page by page.

**Detection** finds text boxes. `AnimeText YOLO12` comes in five sizes (X, L, M, S and N; N is the default), or `Koharu Layout RF-DETR` finds text, balloons, panels and sound effects together. `Remove combined text boxes` is on by default, with a `Coverage needed` slider from 50 % to 95 % (75 % by default); lower values remove more borderline combined boxes.

**Masking** decides what the inpainter may erase: the detector's own mask (the default), or the `Comic text mask`, which marks just the lettering.

**Inpainting** paints out the source lettering with `Hayai Inpaint Nano` (the default, 9 MB) or `LaMa Manga` (slower, better on tone and fine lines). The fill is the model's answer over the mask; there is no flat-fill fallback.

**OCR** reads each text box. `Manga OCR CharSpot` is Japanese-only and comes in `small` and `nano` (`nano` by default); `PaddleOCR PP-OCRv6` reads Chinese, Japanese, English and 46 Latin-script languages, in `small` and `medium` tiers; `Hayai OCR v2.7 Supernova` reads Japanese and Korean (191 MB). If some boxes fail to read while others succeed, the failed boxes keep their previous text and the page shows `OCR stage partially failed` in the pages drawer until a later successful OCR, Detection or `Dismiss error` clears it.

**Translation** sends one page per request, so a slow answer or a dropped connection costs only that page. Choose DeepSeek, Gemini, OpenAI, OpenRouter, Groq, Mistral, xAI, Together, OpenCode Go, OpenKodo, Vercel AI Gateway, DeepL, any OpenAI-compatible endpoint, or a local endpoint such as [TranslateServer](https://github.com/finnuen/TranslateServer) on your own network.

`Settings → Provider` picks one main provider; the `Provider fallback` window holds a numbered chain of provider-plus-model steps tried when it fails, so the same provider can appear again with another model (for example Gemini 3.5 main and Gemini 3.1 as second). The chain has fallback on or off and an `Add provider` flow that configures each step's API key and model; its model list searches, keeps favourites on top and hides models already used by that provider. Picking a provider in the main window keeps the fallback sequence and its on/off state as they are, and the current provider can be tapped again; a run sheet's `Provider` drop-down also picks one provider. List-bearing `AlertDialog`s share the same maximum content height. DeepSeek (`deepseek-flash`) is selected by default, and deleting the last selected custom endpoint falls back to DeepSeek. Source and target language lists are sorted A → Z.

The translation is then typeset back onto the page with auto-fit text and per-box font, colour, outline, alignment and writing direction. `Auto-fit to bubble` is on by default at 90 %: right after the bubble detector finishes during Detection, each lone dialogue box inside a balloon is sized to that share of the balloon's inner frame and that 100 % bubble frame is saved hidden. Translated text auto-fits inside the box; when the box leaves focus it trims to its text, and pressing `Apply to this project` (after its confirmation) re-fits existing boxes from the saved hidden bubble frame and trims each back to its text without re-running Detection. The tight detector box stays hidden for masking, inpainting and OCR. While `Auto-fit to bubble` is off, the slider and `Apply to this project` are disabled. The minimum font size still wins when it is larger. You can pick 50 %–150 % in `Settings → Fonts`. It fixes most balloons, but a curved outline, a long word or a merged pair of balloons can still leave space. A project can also be marked `Translated` by hand from its row.

## The editor

**Project list** — create, import, export and run projects. Tap a row to open it. Each row keeps a tick and a three-dot menu: `Delete`, `Archive`, `Set as translated` / `Set as not translated`, `Find & replace`, `Duplicate` and `Rename`; rename dialogs open with the whole name selected. A row's menu acts on the ticked projects only when that row itself is ticked; otherwise it acts on that row alone, and `Delete` and `Archive` ask first. `Find & replace` searches across the target projects with a case-sensitive switch, a `Replace word only` toggle (on by default, matching only whole words surrounded by spaces or symbols; the description shows `M → N` not changing `Member → Nenber`), and a `Source | Translation | Both` scope pill (default `Translation`). `Replace` is dimmed while the find and replace text are identical; a confirmation names the scope before replacing, warns in red not to close `Lemon MTL` while `Find & replace` is running, every changed box auto-trims when its translation changed, and long bulk replacements show in the activity bar. Missing library fonts needed for trimming are downloaded first and fallback stack faces are checked when the layer font lacks glyphs; if a font cannot be used, a prompt offers `Continue with fallback font` or `Cancel` (Cancel leaves every project unchanged; Continue skips trimming only the boxes whose font is unavailable). Each changed project keeps its own `Undo` step for the replacement. `Duplicate` copies the project as `-2`, `-3`, and so on immediately.

The project list can also hold **groups**: groups appear first at the root, followed by ungrouped projects, and the current sort applies inside each block (page-count sorts count all pages in a group). A group row shows `N projects · <language>`, is numbered and tickable, and has its own `Translated` mark; tap it to open the group and press the back arrow (or system Back) to return. A project's menu has `Move to a group` (or `Move N projects to a group` when several are ticked) below `Archive`, which opens the move picker directly with the active groups sorted A to Z, then a divider and the archived groups sorted A to Z and marked `Archived`; `Create new group` is pinned below the scrolling list, with `Ungroup` beside it inside a group, and both `Ungroup` and `Disband` are undo-able. Picking an archived group moves an active project straight into that archived group. A group's own menu mirrors a project's with `Disband` in place of `Move to a group`; `Disband` asks first and returns its projects to `Projects/` without deleting them. `Delete` and `Archive` on a group move the whole group and contents to the Recycle bin or Archived as one entry; restoring a group brings it all back, while a project deleted or archived inside a group restores to the root. Creating or importing while a group is open places the new project in that group. Ticked groups and ticked projects stay in separate selection sets, but a ticked row's menu acts on every ticked entry together and says `entries` when both kinds are selected (`Delete 3 entries`); `Select…` covers every visible row (groups and projects), and `Export`/`Run...` on ticked groups expand to all projects inside them.

The search icon inside the project name field filters by name, case-insensitively: at the root it finds every project, including ones inside a group (the row shows `in <group>`), and inside a group it filters that group. It also includes `Archived` and `Recycle bin` projects and groups; tapping one there opens it read-only, or opens the group's window for a group. The query and search mode stay when you open a project (or a group) and come back; only the X clears them. `Create` is disabled while searching, and selections hidden by the query are dropped.

Archived and Recycle bin results have a tick, show the chapter's language or a group's language summary when present, and use a three-dot menu; a ticked result's menu acts on all ticked entries in its category, with `Restore` for Archived and `Restore` / `Delete forever` for Recycle bin. The Archived label reads blue and the Recycle bin label reads red. The Archived window and both Recycle bins have sortable, numbered, tickable rows whose three-dot menu offers `Restore` (plus `Delete forever` in the bins for ticked rows too) and the bins' footer has `Empty bin`; the Archived and project Recycle bin windows show each project's language or a group's project count and language summary. Tap a group row in Archived or the Recycle bin to open the group and restore, or in the Recycle bin delete forever, its projects one at a time; the back link returns to the full list. Tapping any project in `Archived…` or `Recycle bin…` opens it read-only, with page navigation, zoom and text inspection working and edits blocked by a read-only warning; restore the project to edit it. Closing a read-only preview returns to where it was opened from: the same `Archived…` or `Recycle bin…` window with the entered group, scroll position and ticks intact, or the project list with its search still active. Archived or trashed projects found in project search also open the read-only preview. A project moved into an archived group later keeps its own archive date, and a group that cannot be read shows an error instead of an empty list.

The Instructions profiles window has a profile-name/search field with split `+ New profile` and `Search` buttons; tapping `+ New profile` creates a blank profile named by the field text (or `untitled N` when blank) immediately, and `Search` filters the list. Modal dialogs use a compact action row. Sort by newest, oldest, last open, name, page count, translated first or translated last; ties sort A → Z. Long names keep their ending (`Backwater Du…Me chapter 10`). The `Recycle bin` shows each project's page count, language and deletion time, with the same middle ellipsis. The `Instructions profiles` window has its own `Recycle bin…`, and its `Empty bin` removes only guidance profiles.

**Canvas** — pinch to zoom, drag empty space to pan, and tap drawn text to select it. A selected box gets a size bar for outline width and font size (1-point steps, or a typed exact size; enter 0 to return to Auto). Drag a box to move it, drag a corner grip to resize it, or drag the round grip to rotate it. The arrow and rotate buttons above the toolbar use their own step values from `Settings → Fonts`. Tap the zoom percentage to fit the page, or hold it for 400 ms to lock the screen-to-image zoom ratio across page turns; hold it again to unlock.

Double-tap a selected box to edit it in place; while the inline editor is open, tap the `Source text:` line to copy it. A size step, a corner resize or closing the editor keeps the text on its current lines; editing the translation, face or writing direction wraps it again. Long-press a box for `Select` / `Deselect`, `Process`, `Copy`, `Hide` or `Delete` (200 ms normally, 500 ms while the inline editor is open); `Copy` pastes a duplicate of the held or selected boxes a little up and left, with their source text, translation and style. Double-tap empty canvas to zoom around the finger.

**Tools** — `Select`, `Text`, `Brush`, `Eraser`, `Colour picker` and `Remove`. The brush, eraser and remove tools add a size strip; the brush and colour picker share the colour row. The eraser and `Remove` brush show the red mask temporarily while in hand, and the page-bar eye's opacity card previews it while open, without changing the persistent mask eye; only the Mask layer eye in `Properties` keeps the mask shown. The `Mask` sliders set its opacity. The colour picker's loupe samples on release. Tap an active paint tool again to return to `Select`.

With no text box selected, the run bar's trash becomes a broom: tap it to enter `Broom mode`, then tap a text box to delete that box alone, or hold it for 200 ms to delete the box together with its cleanup area and mask. Tap the broom again or press `Back` to leave `Broom mode`. With text boxes selected, the red trash deletes them on a tap; hold it for 400 ms to also clear their cleanup areas and mask.

**Properties** — one scrolling sheet with the type controls, source text and translation, then the layer list with tick boxes, row numbers and the `Select…` dialog. It opens at the Type section when a text box is selected, and scrolls to the Layers section when none is selected. It is capped at 72 % of the window height. The font picker searches koharu's 1,019-face library and lists imported fonts; `Settings → Fonts` manages the imported ones.

**Processing** — tap the scope button in the run bar to open the sheet with `Scope`, `Stages` (each with a `Run` action), `Translation output` and `Run selected stages`. The scope can be the current page, the selected text boxes, ticked pages or the whole project. Stage ticks are saved with the chapter on this phone; a chapter that has never chosen its own starts with all five stages. The stage models, provider and language settings are shared by every chapter. Scope and the pages ticked in the drawer also belong to the chapter, so a new chapter starts on `Current page` with nothing ticked. `Pause` keeps your place; `Stop` does not.

A run keeps going in the background, and swiping the task away leaves it running in the foreground service; reopening the app while it works opens that project read-only, with a banner naming the page in progress, a percentage and `Stop run`. A project whose run is still writing it opens read-only in the same session too, and each project in a batch unlocks as soon as its own plan finishes without a failed page. The notification offers `Pause`/`Resume` and `Stop` actions. On the project list, a thin line above the process rows shows the estimated time left while a run is progressing and `Finished in ...` while the finished row is still up. Progress names pages by their place: `page 4` for a one-page run, `page 1 of 3` for a multi-page run. `Skip failed pages` is on by default: a failed page gets a red mark in the pages drawer and the run continues; three consecutive failed pages for one stage give that stage up for the rest of the run, remaining pages that stop at it get the same red mark, and a provider-wide translation failure skips translation immediately. If any page was skipped or a stage given up, the run ends `Paused` so `Resume` retries the unfinished stages; the paused banner's failed-page count includes those pages. The switch is in `Settings → Pipeline`.

The pages drawer's three-dot menu can mark a page `Reviewed`; a reviewed page shows a `Reviewed` line on its row. It also has `Clear translation`, which clears every translation on that page or on the ticked pages after confirmation; Undo restores the translations and stored line wraps. Hold the next or previous page button for 400 ms to mark the current page `Reviewed` and turn the page; a reviewed current page shows a short theme-coloured bar above the page counter.

The project list's `Run...` button opens the batch run sheet, which also carries the shared `Provider` and `Provider model` rows and the same `[▾ | Run]` controls on every stage row; each project in a project-list run gets its own `Undo` step holding its pre-run scene before its first written page, so `Undo` reverts one project at a time. `Settings → About` ends with a `Run timing summary` card that keeps collapsible entries for finished runs (projects, text box count and per-stage times), with a `Clear` button that asks for confirmation before removing them.

**Export** — current page, ticked pages or all pages, as PNG, JPEG or WebP images; a comic archive (`.cbz`, or `.zip` when `Settings → Pipeline` asks for it); a koharu `.khr`; a Lemon MTL project `.zip`; or OCR text as UTF-8 `.csv`. Everything lands in `Lemon MTL/Exports/<format>/`, or in a folder you choose once; exporting a project that is inside a group carries the group folder (`<format>/<group>/<project>`). The sheet remembers the last format, image format and quality.

**Import** - images, ZIP/CBZ page archives, a Lemon MTL `.zip`, a koharu `.khr`, or a translated `.csv`. The project list can import a whole batch; plain images in one batch become one project, and a returned `.csv` is matched to its project by file name and auto-trims the boxes it fills. When a target project already has translations, importing a `.csv` asks whether to `Only fill empty translation` or `Overwrite existing translation`; a project with no translations at all fills immediately.

Project and group names are unique per list level: root groups and root projects share one list, and projects inside one group share that group's list; a group and its child project, projects in different groups, and a root project vs a project in a group may share a name without a numbered suffix. Guidance profile names are checked only when importing a project archive that carries chosen, non-blank guidance, so the imported chapter and its filed guidance profile share one name; otherwise project, group and profile names do not cross-check, and profiles only avoid other profiles. A root-list `.csv` matches only ungrouped projects (a project inside a group is reported with a hint), while a `.csv` imported inside a group matches only that group's projects - except a sheet opened with `Open with Lemon MTL`, which has no level to be scoped to and finds a grouped project by its prefixed name. CSV exports from a group are named `<group> -- <project>.csv` (root projects stay `<project>.csv`), and importing inside that group accepts both the prefixed name and the older bare project name; another group's prefix is rejected. The OCR texts export description warns not to alter the group, project or CSV file name, and that the chatbot's `translated` suffix before `.csv` is correct. Guidance rows above the `.csv` header are ignored, so an old sheet cannot overwrite an `Instructions profile`.

**Chatbot workflow** - `Settings → About` puts `Recommended workflow` above `Translation service`: run stages 1-4 in the background, then choose free chatbot via CSV (best quality), a provider API key, or local `Translate Server` (private), with a proofreading reminder and a `Download Translate Server` button.

## Models

No model weights ship in the APK; only the Hayai reader's 2 MB tokenizer and position table are bundled. Every other model file downloads the first time a stage needs it, is checked against its SHA-256, and is stored in `Lemon MTL/Models`. The default set is about **37 MB**; bigger models mean bigger downloads. `Settings → Pipeline` shows `Total downloaded model: ...` below the download buttons.

| Stage | Default | Other choices | Default size |
|---|---|---|---|
| Detection | `AnimeText YOLO12N` | `YOLO12 X/L/M/S`, `Koharu Layout RF-DETR 2XL` | 10 MB |
| Bubble | `Comic text bubble detector` | `Speech bubble YOLO11n`, `From the detector` | 11 MB |
| Masking | `From the detector` | `Comic text mask` | none |
| OCR | `CharSpot nano` | `CharSpot small`, `PaddleOCR small/medium`, `Hayai OCR v2.7 Supernova` | 7 MB |
| Inpainting | `Hayai Inpaint Nano` | `LaMa Manga` | 9 MB |

Bubble detection runs after detection only while `Auto-fit to bubble` is on. Pick a bubble model in `Settings → Pipeline` or from the detection row's drop-up in the run sheet. The two dedicated bubble models are for text-only detectors such as `AnimeText`; the layout model already returns its own balloons.

Fonts are not bundled either: the 1,019 faces come from koharu's `mayocream/fonts` collection, mirrored at `finnuen/lemon-mtl-fonts`, and download on first use. `CC Wild Words` and `CC Wild Words Lower` are fetched at first launch. If the mirror request or its validation fails, font downloads fall back to `mayocream/fonts`. The model index is `assets/models_remote.json`; the weights are mirrored in `finnuen/lemon-mtl-models` on Hugging Face, with release copies on GitHub and GitLab. When the mirror fails, a model file falls back to a byte-identical upstream source, and every source is held to the same size and SHA-256 checks.

Model licences differ from the app's Apache-2.0 licence: `AnimeText` is GPL-3.0, `CharSpot` is CC BY-NC-SA 4.0, the layout model is AGPL-3.0, and the other models are Apache-2.0 or MIT. They are downloaded on request and never bundled. See [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).

## Storage

```
Lemon MTL/
  Projects/<name>/            project.json, pages/, cleanup/, masks/, history/ (optional)
  Projects/<group>/<name>/    projects inside a group
  Projects/<group>/.group.json group metadata: translated, createdAt, lastUsedAt
  Trash/Projects/<entry>/     deleted projects or whole groups, until restored or emptied
  Trash/Instructions/         deleted guidance profiles, until restored or emptied
  Archived/<entry>/           archived projects or whole groups
  Exports/<format>/           Images/, Comic Archive/, Koharu desktop/, ...
  Fonts/                      downloaded library faces and imported fonts
  Instructions/<name>.txt     translation guidance, one file per profile
  Models/                     downloaded model weights
  Updates/                    downloaded update APK, until installed
  settings.json               preferences, never API keys
  logs/                       one log per launch, the ten newest kept
```

A project is a folder of ordinary files: copy it to back it up, or open it with a file manager. A group is also a folder, so its name is its folder name and its `.group.json` holds only `translated`, `createdAt` and `lastUsedAt`; moving a project folder into or out of a group is plain file storage. Once projects live in shared storage, uninstalling the app does not remove them. Android 11+ needs `All files access` for the shared tree; until it is granted, projects live in the app's private storage and are copied out on first grant. A `.nomedia` marker keeps pages and overlays out of the gallery. Exports use the same tree, or the folder chosen in the export sheet; a batch export gives projects that share a name a numbered ` (2)` destination so one cannot overwrite another.

## Requirements

- Android 8.0 (API 26) or newer, on `arm64` or `x86_64`.
- About 200 MB free: the APK is about 107 MB, the smallest model set adds about 37 MB, and fonts, logs and projects need room of their own.
- On Android 13+, allow notifications: the foreground-service notification keeps a long run alive and shows its progress.
- An API key for the translation service you choose, entered once in `Settings → Provider`. A local endpoint, such as TranslateServer, can work without one.

## Build

Install the Android SDK and JDK 21. The project builds with Gradle 8.14.8, AGP 8.13.2, Kotlin 2.2.21 and `compileSdk`/`targetSdk` 36. Point `local.properties` at the SDK:

```
sdk.dir=C:/Users/<you>/AppData/Local/Android/Sdk
```

Then run:

```powershell
$env:JAVA_HOME="$env:LOCALAPPDATA\Programs\jdk21"
$env:PATH="$env:JAVA_HOME\bin;$env:PATH"

.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat -PnoGeminiKey :app:assembleDebug
```

`-PnoGeminiKey` builds without a credential in the APK. The debug APK is `app/build/outputs/apk/debug/LemonMTL_v<version>.apk`; the release build is `app/build/outputs/apk/release/LemonMTL_v<version>.apk`. Unit tests cover the pure geometry, edit and import rules and need no device. The inpainting model lab is `tools/inpaint_lab.ps1` with `InpaintModelsTest`.

Release builds use `assembleRelease` and sign with `keys.properties`, which is gitignored. A private build can bake in a Gemini key with `gemini.api.key`; never do that for a public APK.

## Privacy and keys

Pages and projects stay on the phone. Translation sends the extracted text to the provider you choose; the page image is sent only when the provider supports it and `Send the page image` is on. Model, font and update requests go to Hugging Face and GitHub and carry no account identifier. API keys live in the app's private preferences and are excluded from `settings.json`. While unfocused, a key field shows only a masked indicator — a known provider prefix plus a few characters from each end, or the first and last four — not the full key; clearing or pasting focuses it so the key can be edited, with `Copy` and `Cut` removed from its menu.

## Licence and credits

Lemon MTL is Apache-2.0; see [LICENSE](LICENSE) and [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md). It is based on [Koharu](https://koharu.rs) (`mayocream/koharu`), and upstream model names such as `Koharu Layout RF-DETR Seg 2XL` are kept as they are.

## More

- [CHANGELOG.md](CHANGELOG.md) — what each release added.
- [AGENTS.md](AGENTS.md) — the module map, what must keep working and recipes for changing the app.
- [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md) — model and library terms.
