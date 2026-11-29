Direct download latest

Android        :  https://github.com/finnuen/LemonMTL/releases/latest/download/LemonMTL.apk

# Lemon MTL for Android

Lemon MTL is a native Android fork of [Koharu](https://koharu.rs), the desktop
manga translation editor. The desktop app is a Tauri shell around a Rust
pipeline; this port reimplements the same workflow in Kotlin and Jetpack Compose
so it runs on a phone with the same three local models and the AI service of
your choice for translation.

Everything is in the APK except the detection and OCR models. The editor,
inpainting, imports and every export work the moment you install it; detection
and OCR (about 350 MB) download once from Hugging Face, the first time a run
needs them. There is no model manager, no companion server, no account: install
the APK and open a page.

![Lemon MTL: project list, canvas, processing sheet, properties, pages, export sheet, providers and translation settings](docs/lemon-mtl-overview.png)

## What it does

For each page, in koharu's stage order:

1. **Detection** — Koharu Layout RF-DETR Seg 2XL finds text, speech bubbles and
   panels, and writes the page text mask.
2. **OCR** — Hayai OCR v2.7 Supernova reads each detected text region.
3. **Translation** - Gemini, OpenAI, DeepSeek, OpenRouter, Groq, Mistral, xAI,
   Together, OpenCode Go, DeepL or any OpenAI-compatible endpoint translates
   every selected
   page in **one request**, in reading order - a ten-page chapter costs one
   call, not ten.
4. **Inpainting** — smart fill clears ordinary balloons and text on a plain or
   smoothly shaded background with no model at all — one colour, a flat paper,
   or a fitted plane that Telea rebuilds — then LaMa Manga redraws only the tone
   or artwork that is left. Flat pages finish in under a second; the switch is in
   Settings → Thresholds → Inpainting.

Then the translation is typeset back into the balloon with auto-fit text,
per-layer font, colour, outline, alignment and writing direction.

## The editor

- **Pages rail** (left drawer): thumbnails, a check box per page for the
  *Selected pages* scope, and a page menu with rename, reorder and delete.
  **Select all** in the header ticks every page — and turns into **Deselect all**
  once they all are. The
  top row is Close project, Import, Export, Settings. Close project asks first
  ("Closing the project stops all processing") and then returns to the list.
- **Canvas**: pinch to zoom, drag empty space to pan, tap the drawn text to select
  its box — the tap lands on the words, not the frame, so overlapping boxes
  resolve to the text under the finger (a box with no text is selected by its
  frame). A selected box is washed in the theme colour; double-tap an
  already-selected box to edit its translation on the page, while a double tap
  on an unselected box only zooms around the finger and leaves it unselected.
  Selecting a box also swaps the bottom tool row for a size bar — outline
  width and font size, each with `<` / number / `>` (outline steps by 0.5) —
  with the zoom control kept at the right. The
  canvas zooms the box above the chat-style input that sits on the keyboard;
  Done is at the right of the field, Enter starts a new row, and the view
  returns to what you had when you finish. While the card is open the box can
  still be dragged, resized, turned or long-pressed for its menu; a tap
  anywhere else commits and closes. Drag the box to move, drag any of its
  four corner grips to resize, and drag the round grip above the box to turn it.
  Rotation is free, with soft snap points at 0, 90, 180 and 270 degrees.
  Double-tap empty canvas to zoom in around the finger; long-press a box for
  Select / Hide / Delete (Select adds the box to the current selection, so two
  long-presses can select several, and any drag cancels the hold); a swipe in
  from the left edge opens the pages drawer,
  and one from the right edge opens Properties. The toolbar is at the
  bottom, next to the zoom control; the paint tools add a size strip above it,
  and the brush and the eyedropper add the colour row — the eraser and the
  remove brush take no colour. Holding the eyedropper on the page shows a
  magnifying loupe with a crosshair, and the colour under it is picked on
  release and joins the shared colour row. A page smaller than the view is
  centred; a larger one can be dragged until an edge reaches the middle of the
  view, so a corner can be brought in to work on. Brush and eraser strokes
  appear while the finger is down, not on release.
- **Processing bar**: the current scope and the four stage numbers (1 Detection,
  2 OCR, 3 Inpainting, 4 Translation), then Run — or **Stop | Pause** while it
  goes and **Stop | Resume** when paused. Tapping the bar opens one scroll:
  Scope, Stages — each with its own **Run** — **Run selected stages**, then
  Output (target language, translator model with a refresh, instructions).
  Scope is the current page, selected text box, selected pages or the entire
  project. *Selected text box* re-reads, re-fills or re-translates just the
  boxes ticked in Properties — including free text you placed yourself — and
  greys Detection out, because the box already exists. Without an API key for
  the chosen service the run still goes ahead for every other stage and says
  that translation was skipped.
- **Progress strip**: while a run, download or export is going, a strip overlays
  the top of the canvas with the current step, its percentage, a progress rule
  and Pause / Stop (a run waiting for another reads **Queued**); a finished line
  says **Done** and removes itself. It does not move the page when it appears.
- **Project list**: **Create**, **Import**, **Export** and **Run** sit in two rows
  of two, because four in one row cropped the labels. A Lemon MTL project `.zip`
  or a koharu desktop `.khr` opens as a project; an image ZIP, a CBZ or a plain
  image starts a new project instead.
  Each row carries a pencil that renames the project — the folder in phone
  storage is renamed with it — and a trash that deletes it. *Close Lemon MTL* is
  pinned above the navigation bar and ends the app after a confirmation; a run in
  progress is **paused**, not stopped, and resumes from the project next time. A
  run keeps going while the app is merely in the background.
- **Properties** (bottom sheet): one scroll — type controls above and the layer
  list below — capped at 72 % of the window so a long layer list never reaches
  the top edge. The title and its X travel with the content (keeping them fixed
  made an up-swipe on the title drag the sheet and bounce). The Processing sheet
  uses the same scroll and cap. The text boxes sit under a **Text Layer** folder with a chevron and
  an eye for all of them; the Cleanup row has its own eye and a trash button. A
  layer row selects that layer; the tick on its left adds it, exactly like a page
  tick, and **Select all** / **Deselect all** handles the whole list in one tap.
  A live preview of the selected box — with the text box frame drawn around it —
  sits above *Source text*. The type block is
  dense: font, colour, size (Auto, preset or typed), alignment beside direction,
  rotation with Reset beside the border width, then the border colour, source and
  translation. Both colour rows show the same recent colours as the brush, so a
  colour picked anywhere is available everywhere; the colour box adds an opacity
  slider, and 0 % is a fill or an outline you want hidden. The font
  dropdown searches the 1,019-face Hugging Face library and lists your imported
  `.ttf`/`.otf` files with it; the star marks a favourite, and favourites sort
  to the top A-Z. **Settings → Fonts → Custom fonts** (at the bottom of the tab)
  adds and removes imported faces. A box you drew gets two chips under its
  translation: **Fit to balloon** hands it back to the balloon it sits in, and
  **Sound effect** marks it as redrawn lettering so a koharu export writes it as
  `sfx` rather than narration text. The Text Layer folder also has a trash button
  that deletes every box in one undoable step.
- **Settings → Pipeline**: detection thresholds with a reset, and a
  **Threading** choice — High / Medium / Low / Off, each labelled with the core
  count it uses on this phone (High is capped at six). It applies to the next
  run; fewer threads run cooler and leave the phone free. On High with six or
  more cores, detection may briefly open four runners (eight threads) to run the
  page's passes in parallel; OCR and inpainting keep the chosen count.
- **Settings → Fonts**: default colour, border and width for new text - including
  layers detection creates - and a minimum font size for auto-fit (Auto, or
  10-96 px). The defaults are a starting point; any layer can change them in
  Properties. The **Custom fonts** card at the bottom manages your imported
  `.ttf`/`.otf` faces and their stars; the full Hugging Face library is browsed
  from the font dropdown.
- **Page bar** above the toolbar: `«  ‹  current/total  ›  »`, with a single eye
  at its left that hides every text box and the cleanup overlay for a look at the
  original artwork, and a dashed-square toggle at its right that draws a border
  in the theme colour around every text box. The wide inner
  arrows step one page; the small, muted outer arrows jump to the first or last
  page, sized that way so a thumb aiming for "next" cannot hit "last". The
  counter opens **Go to page**.
- **Export** (drawer): current page, selected pages or all pages; PNG, JPEG or
  WebP images at a quality you set, a CBZ of the same, a koharu desktop `.khr`
  project, a Lemon MTL project archive `.zip`, or **OCR texts** as UTF-8 `.csv`;
  and a save location. Everything lands in `Lemon MTL/Exports/<format>/`, named
  after the project - `Exports/Images/<project>/0001_01.png`,
  `Exports/Comic Archive/<project>.cbz`, and so on - so the address is the same
  for every project. The sheet reopens on the format, pixels and quality you last
  exported with; PNG (lossless) shows "lossless" where JPEG and WebP show the
  quality box, because a PNG has no quality to set. The `.csv` carries the
  translation instructions above the header and asks the chatbot for
  `<project>_translated.csv`, so one file is ready to hand to a chatbot and the
  returned name says which project it belongs to. A folder picked with the
  system picker is kept across restarts and receives the same tree; the reset
  arrow beside the location returns to the default. **The project list exports
  too**: tick projects (the same tick as the pages rail, with Select all) and
  press Export beside Create and Import; the sheet offers the same formats and
  writes every ticked project in full.
- **Import** (drawer) takes images, ZIP/CBZ page archives, Lemon MTL project
  `.zip` archives (page order and layers come from the scene file, masks are not
  pages), a koharu desktop `.khr` project, and a translated `.csv` from a
  chatbot, which fills the matching bubbles' translations. **The project list
  takes a batch**: pick several files and every one is imported, staying on the
  list; a `.csv` there is applied to the project its file name names
  (`<project>_translated.csv` or `<project>.csv`), so a chapter's sheets land
  without opening each project. A returned sheet's `#` instruction rows are also
  read back into the active instructions profile.
- **Activity** strip: what is running, its progress, Pause and Stop, and a
  finished line that removes itself.
- **Background processing**: a run or export continues with the app in the
  background or the screen off - it runs in a foreground service, shown as a
  progress notification, holding a wake lock so Android does not suspend it.
  Stop ends a run and takes the notification with it; closing the app pauses one
  and keeps it in the log.

## Project storage

Each project is a folder in phone storage, and what it exports into is beside
them, one folder per format:

```
Lemon MTL/Projects/<project name>/
  project.json     the scene
  pages/           imported artwork
  cleanup/         inpainting overlays
  masks/           detection masks
Lemon MTL/Exports/Images/<project name>/0001_01.png
Lemon MTL/Exports/Comic Archive/<project name>.cbz
Lemon MTL/Exports/Koharu desktop/<project name>.khr
Lemon MTL/Exports/Lemon MTL project/<project name>.zip
Lemon MTL/Exports/OCR texts/<project name>.csv
Lemon MTL/Fonts/      the faces downloaded from the library and the ones you import
Lemon MTL/settings.json  every preference except API keys
Lemon MTL/Instructions/<profile>.txt   the translation guidance, one file per profile
```

So the export address is always the same, whatever the project is called: pick
a format in the sheet and the file appears in that format's folder, named after
the project. Choosing a folder in the sheet puts the same tree inside it.

The folder is plain files: copy it to back a project up, or read it with any
file manager. **Uninstalling the app does not remove it.** Android 11+ needs
"All files access" for this; the project list offers the one-time grant, and
until then projects live in the app's private storage and are copied out the
first time access is granted. A `.nomedia` marker in `Lemon MTL/` keeps the page,
cleanup, mask and exported images out of the gallery - the tree is browsed with
a file manager, and a page meant to be seen is shared from there. The export
`.csv` is the same in any spreadsheet:
`key,page,index,source,translation`, one row per bubble; the instruction lines
above the header are quoted `#` rows, and the importer skips them.

`Lemon MTL/Instructions/` holds the **translation instructions** — the optional
guidance under Settings → Translation — one `<profile>.txt` file per profile.
The `[Instructions profiles]` button lists them; **New profile** (beside Save
instructions, above the field) saves what is typed and starts a blank one.
Edit any of the files in a text editor; the app reads the active one when it
returns to the foreground, and saving in Settings writes the same file. An
earlier single `Lemon MTL/Instructions.txt` is moved to `Instructions/Default.txt`
on the first launch.

`Lemon MTL/settings.json` holds the app's own settings — theme, languages,
provider and model choices, favourites, colour history, fonts, thresholds,
notification sound and the rest — so they come back after a reinstall. **API
keys are not in it**: a credential stays in the app's private preferences.
The file is a mirror written shortly after a change; on launch, values the
install does not have yet are filled in from it, never overwriting a choice
already made.

Projects autosave to the app's private storage, including when the app goes to
the background; undo keeps the last 100 edits of the session.

## Requirements

- Android 8.0 (API 26) or newer, arm64 or x86_64.
- ~600 MB free: a 169 MB APK, and about 350 MB of models fetched on the first
  run (131 MB detection + 228 MB Hayai OCR graphs).
- On Android 13+, allow notifications: the processing notification is how a
  long run is kept alive in the background and how its progress is shown.
- An API key for the translation service, entered once in Settings → Provider.
  Gemini, OpenAI, DeepSeek, OpenRouter, Groq, Mistral, xAI, Together,
  OpenCode Go, DeepL and
  a custom OpenAI-compatible endpoint are built in. The
  APK carries no credential unless one is supplied at build time (see below).
  Detection, OCR and inpainting need no key; the first run downloads the
  detection and OCR models once, then every stage runs offline.

## Models

| Stage | Model | Size | Where |
|---|---|---|---|
| Detection | Koharu Layout RF-DETR Seg 2XL (528 px TFLite export) | 131 MB | downloaded |
| OCR | Hayai OCR v2.7 Supernova, INT4 prefill + INT8 decode ONNX | 228 MB | downloaded |
| Inpainting | LaMa Manga (512 px int8 ONNX export) | 59 MB | in the APK |

The detection graph lives in `finnuen/lemon-mtl-models`; the two OCR ONNX graphs
(prefill and decode) live in
`JustANormalTinkerer/hayai-ocr-v2.7-supernova-onnx`. They land in
`Lemon MTL/Models`, verified against the SHA-256 the APK carries, so an uninstall
does not fetch them again. The tokenizer and position table (2 MB) are bundled
in the APK: the Hayai repo's `tokenizer.json` stopped resolving
(`EntryNotFound`), and these two files never change. LaMa is also in the APK.
The ONNX vision prefill runs once per bubble and the token decoder repeats per
token; at INT4 + INT8 the measured cost is about one second per text box on the
emulator. This is the fast OCR path: the old TFLite encoder/decoder pair
(577 MB) is no longer used.

## Build

The Android SDK and a JDK 17+ are needed. The current build is Gradle 8.14.8,
AGP 8.13.2 and Kotlin 2.2.21, compiling against API 36. `local.properties`
points at the SDK:

```
sdk.dir=C:/Users/<you>/AppData/Local/Android/Sdk
```

`keys.properties` (gitignored) optionally carries a build-time Gemini
credential:

```
gemini.api.key=
gemini.model=gemini-3.5-flash-lite
```

Leaving `gemini.api.key` empty — or passing `-PnoGeminiKey` — ships an APK with
no credential in it; the first Run with Translation on asks for a key, and the
key then lives only in the device's private preferences. Note that a key supplied
this way is compiled into the dex and can be extracted from the APK by anyone who
has the file, so only bake one into a build you keep yourself.

Then:

```powershell
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug
```

The tests cover the geometry and edit rules in `domain/` (box resize, balloon
frames, hit testing, undo history) and need no device. The build writes
`app/build/outputs/apk/debug/LemonMTL_v<version>.apk`.

`AGENTS.md` is the page for whoever changes the app next: module map, what must
keep working, and the recipes for a new setting, tool or page action.

## Performance

Measured on an Android 15 x86_64 emulator (API 35, a 6-core / 4 GB profile) and
confirmed on a phone. Every stage runs locally except translation.

| Page | Time | What it costs |
|---|---|---|
| Mercedes 27.1 `04.jpg` (1125×1600) | ~30 s | detection ~17 s for the seven tiled passes plus ~5 s for the two turned passes, OCR ~4 s, inpainting ~7 s |
| Arte 109 `152.jpg` | ~20 s | every balloon is flat, so the fills need no LaMa pass |

Detection is the expensive stage: the page is run once whole and once per tile
(six tiles on this page), and the runner pool is what brings that from ~45 s to
~17 s. OCR reads a page's crops as one batch, about one second per text box at
INT4 + INT8.

### The 1.0 build, for reference

The numbers at the first release, before tiling and the ONNX OCR path:

| Stage | Time | Result |
|---|---|---|
| Detection | ~2 s | 4 panels, 5 bubbles, 9 text regions |
| OCR | ~2 s encoder + ~0.4 s/token | all 9 regions read correctly |
| Inpainting | under 1 s (flat page) | text removed, balloons clean; LaMa only for tone |
| Translation | a few seconds | page translated in one request |
| Export | ~5 s | `0001_page.png` and `.cbz` in `Lemon MTL/Exports/` |

### 1.33 — the tuning round

- **The union box is gone for good.** The rule that drops a box which is just
  two smaller ones together now accepts a piece sitting a few pixels outside it
  (90 % instead of 95 %). On `18.jpg` detection went from 16 boxes to the 15
  real ones; the box that spanned two separate text blocks is no longer there.
- **Diagonal text is read.** Two extra whole-page detection passes (the page
  turned ±30°) catch turned *text* a straight pass misses: their boxes are
  mapped back with the angle they were found at, the turning is undone before
  OCR, and the fill follows the same angle. A turned pass must be confident
  (0.4), because a second look at every page also sees a little art. Sound-effect
  banners (like `戻る力`) are labelled *onomatopoeia* by the model and are still
  not text layers; translating SFX is a separate feature.
- **The brush loupe is one disc centred on the finger**, as drawn: the artwork
  around the brush at 2.5×, a ring for the loupe, and the brush's true size over
  it, with a small cross at the pixel being painted. It no longer sits above the
  finger where it was hard to use.
- **First/last page show a faint ring all the time**, so the hold gesture is
  visible on both ends; the ring fills while held.
- **Go to page fits the page to the screen**, since picking a page by number is
  a jump; the next/previous arrows still keep the zoom you set.
- **The font-size field shows a decimal** and steps 2 px without rounding:
  24.5 goes to 26.5, and the number you see is the number stored.
- **A run can no longer overwrite your edits.** It used to save its whole copy
  of the project after every page, so a translation typed in another page while
  it ran was lost; now only the page the stage produced is written, over the
  scene as it stands on disk. Importing is refused while a run, page job or
  export is active for the same reason.
- **Settings no longer closes the editor.** It draws over the screen instead of
  replacing it, so an open text card, its draft and the canvas zoom survive the
  trip.
- **A translation is applied only whole.** If a provider returns a different
  number of segments than were sent, the batch fails with the counts instead of
  putting the source text into the translation.
- **Failed file work says so.** Creating, deleting, renaming or listing projects
  and saving a scene report an error instead of crashing the app; a failed
  foreground-service start is logged rather than thrown.
- **Typing is cheaper.** A settings change writes only the keys that changed,
  and the instructions profile file is written once the typing pauses (and
  flushed when the app closes).
- **One rule for a run's scope.** The corner Run button, the processing sheet
  and the run itself all ask `domain/RunScope` what the scope covers and which
  stages apply, so they cannot disagree again.

### 1.32 — the editing round

- **Cleanup opacity only while cleaning.** The overlay is drawn at the chosen
  transparency with the **eraser** or the **remove** brush in hand; every other
  tool shows the page at full strength, the way an export does.
- **A loupe for the brushes.** Brush, eraser and remove now show the same
  magnified disc the eyedropper has, sitting just above the size ring while the
  finger is down; the ring itself is drawn black-under-white, so it reads on
  paper and on black tone alike.
- **A rotated box resizes from the corner opposite the grip.** Its corner used
  to slide away under the finger; the resize now keeps that corner still.
- **Smart fill is rotation-aware and stays inside its balloon.** A whole-box
  fill is clipped to the balloon outline, a box outside a balloon gets only its
  lettering repainted (no plain rectangle over artwork), and a tilted custom box
  is masked and filled along its own angle instead of an axis-aligned block.
- **Double detection.** A box that is just the union of two close sentences —
  the third box that covered both — is dropped by the merger.
- **A tapped text box is 2:1**, not a square, so it no longer starts too large.
- **First/last page need a 2-second hold**, with a ring filling meanwhile, so a
  thumb aiming for *next* cannot throw the chapter to its end.
- **Go to page keeps the zoom.** The viewport is per project, not per page; a
  page change no longer re-fits at 49 %.
- **Font size steps by 2 px** in the selection bar.
- **The selected box wins a press** over an unselected frame stacked on top of
  it, so it can always be dragged; tapping another box while its neighbour's
  editor is open moves the editor there instead of closing it.

### 1.31 — stop really stops, and the way out stays put

- **Close Lemon MTL is pinned** above the navigation bar instead of scrolling at
  the end of the project list, so a long list cannot carry it off the screen.
- **Stop now stops the work it can.** Detection skips the passes that have not
  begun instead of finishing all seven, OCR and inpainting do not start after a
  stop, and a stopped run reports nothing more; the pass already inside a model
  call still finishes, because a native call cannot be cut.
- **A finished run's notification can no longer come back.** A late progress
  callback used to start the service again and repost "Detecting … (7/7)", which
  then stayed in the shade forever; once stopped, updates are refused and the
  notification is gone.
- **The wide bar's paused half reads Resume**, not Paused — a button says what it
  does.
- **A run queued behind another** reads **Queued** in the strip, the same word
  the project row uses, and a Pause pressed while queued is now kept instead of
  being cleared when the run starts.
- **A page job or an export refuses** while another project's run holds the
  models, not only while the open project's does.
- **Wording.** Stages are *selected* (and all of them can be cleared), pages and
  projects are *ticked*, and the canvas objects are *text boxes*; counts read
  "2 pages", not "2 page(s)". **Send the page image** is only offered for Gemini,
  the one provider that reads it, and every delete confirmation is red.

### 1.30 — the cleanup slider fills the row, and the strip tells the truth

- **Cleanup opacity** now takes the whole right side of the brush strip, behind a
  `|` divider after the size, with its percentage at the end. Same setting, same
  80 % default, saved the same way.
- **Every stage can be unticked.** The last one was being held ticked; with none
  ticked the Run controls dim and say "Select at least one stage first."
- **A run only processes the pages it was started for.** A *Current page* run was
  working through the whole project while the strip's total counted one page, so
  the bar reached 100 % on the first page and stayed there — it looked like a
  finished run whose strip never disappeared.
- **The strip's Stop works everywhere it appears.** A page job, an export and the
  model download stop at once; a run asks first. Importing and font downloads
  have nothing to cancel, so their row no longer offers a Stop.
- **A run interrupted by an app kill** now shows up as **Paused** in the strip on
  the next launch, ready for Resume.

### 1.29 — stop asks first, cleanup opacity, a smaller edit zoom

- **Stop asks first.** Stopping loses the run's place, so both Stop buttons raise
  a "Stop processing?" dialog (Cancel / Stop); Pause needs none. The prompt is
  `UiState.stopPrompt`, shown by `LemonApp`.
- **The Run button dims when no stage is ticked** — on the canvas and on the
  project list — because there would be nothing to run.
- **Cleanup opacity.** With the eraser or the remove brush selected, the strip
  shows a **Cleanup** slider right of the size: how strongly the cleanup layer
  is drawn over the artwork. Default **80 %**, saved with the other settings and
  applied on screen only (exports use the overlay at full strength).
- **The inline editor zooms at most to 250 %** (`CanvasViewport.focusOn`'s
  `maxScale = 2.5f`); a small box no longer fills the screen when it opens.

### 1.28 — only Stop stops

- **Close project** no longer warns: leaving a project keeps its run, so the
  drawer and the system Back button return to the list immediately. Only Stop
  ends a run.
- **Close Lemon MTL** still confirms, and closing the app **pauses** rather than
  stops: the run log stays and the project comes back as Paused.
- **Runs queue.** Opening another project does not disturb a run. Starting a run
  there pauses the running one, and finishing it resumes that one automatically.
- **The project page's buttons** are two rows of two (Create/Import, then
  Export/Run); four in a row cropped the labels.
- **Resuming a paused run** marks it Running immediately, instead of showing
  Paused until the next page boundary.
- **The strip's Stop** is a square Stop glyph, spaced from Pause/Resume, so it is
  not a mis-tap on the button beside it.

### 1.27 — pause, resume, and running from the project list

- **Pause.** The run bar's right side is twice as wide as before and reads
  **Run**, then **Stop | Pause** while a run goes, and **Stop | Paused** when it
  is paused. A pause lands at the next page boundary, so no native inference is
  cut in half. The strip's Pause/Play and Stop do the same per run.
- **Runs live on.** Leaving a project does not end its run; the project list
  shows it in the strip and the row says Running / Paused. Any number of runs may
  stay paused; one runs at a time.
- **The run log.** Every finished page is written to `Lemon MTL/runs.json`. If
  Android kills the app, the next launch shows the project as **Paused** and
  Resume continues from the first unfinished page (the page in flight is
  redone).
- **Run from the project list.** A **Run** button opens the processing sheet
  without Scope; the selected stages run on every ticked project, one after
  another, and the sheet's button reads **Run selected stages on ticked
  projects**. Rows show Running / Paused / Queued while it goes.
- **The Border switch moved** to the page bar, opposite the hide eye, as a
  dashed-square toggle; the run bar is now the scope, the stages and the wide
  run control.
- Scope still selects what the editor's Run processes; a selected-text box run
  is short and is not written to the log.

### 1.26 — the model download survives the project

- A model download started from the project page's banner keeps running when a
  project opens: its entry moves into the editor's strip with the usual Stop,
  and closing the project leaves it running, so the banner returns with live
  progress. Before, `closeProject` cancelled it and opening a project cleared
  the strip entry, which made it look stopped.
- A run started while that download is active waits for it instead of starting
  a second transfer of the same file.
- **Disabled buttons show their icon.** A disabled `PrimaryButton` (Create and
  Export before anything is typed or ticked) kept the primary foreground for its
  icon, which is white in light palettes and near-black in dark ones — invisible
  on the muted fill. The icon now uses the muted foreground, like the label.

### 1.25 — the edited box stays editable

- While a text box's inline editor is open, touching **that box** no longer ends
  the edit: drag it to move, use a corner grip to resize, the rotate grip to
  turn, tap it to reselect, or hold it for the Select/Hide/Delete menu. Only a
  tap elsewhere (empty canvas or another box), Done or Back commits and closes.
- A second tap on the box no longer restarts the editor and takes a fresh
  viewport snapshot.

### 1.24 — audit before release

- The page image is decoded only for **Gemini**. The chat clients ignore it, so
  translating on OpenCode Go, OpenAI and the rest no longer allocates a
  full-page bitmap for nothing.
- An import that only applies a translation sheet reports **Applied N
  translation(s)** instead of “Imported”, which was the wrong verb for it.
- Housekeeping: one JSON parser for provider answers instead of one per call,
  and the credential test uses a fake key instead of a prefix of a real one.

### 1.23 — a pasted key with a line break no longer breaks the request

- A key copied from a console can carry a `\r` or newline where the page
  wrapped; the single-line field kept it and the HTTP client refused to send
  the request with `Unexpected char 0x0d in header value`. Keys are now cleaned
  when they are saved, when they are read back, and when a request is built:
  control characters are dropped and the ends trimmed. The base URL gets the
  same treatment.
- That is a separate thing from the `401 Invalid credential` that followed: the
  pasted key itself was short (the field showed it ending early), so no amount
  of cleaning could make it valid. The cleaning only joins a key a line break
  split; check the end of the field if a key is rejected.

### 1.22 — OpenCode Go

- New provider: **OpenCode Go** (`https://opencode.ai/zen/go/v1`, key hint
  `oc_sk_…`). Its gateway rejects a request without `x-opencode-session` with
  `missing_session_id`, so every request now carries a stable per-install
  session id and a `LemonMTL/<version>` user agent when the base URL is on
  `opencode.ai`.
- The default model is the free **Hy4 flash Free** (`hy4-flash-free`); the
  models refresh button lists the rest, including the paid Go models. A test
  request to the endpoint with that model now returns translations instead of
  the routing error.
- The chat read timeout is **90 s** instead of 20 s. A reasoning model answers
  only after it has finished thinking — Hy4 flash Free took 26 s for an
  eleven-line page — and the old limit cut that answer off mid-flight.

### 1.21 — translation says what it is doing

- The translation stage names its three phases in the strip: **Sending to
  <provider>**, **Translating N pages** (the request is in flight; the smoothed
  bar covers the wait), and **Applying translations** when the answers are
  written back. A translation-only run uses the whole bar for those phases; a
  full run keeps them in the last 12 %.
- Importing a translation sheet says **Applying translations** instead of
  “Importing…”, because that is all it does — no model, no request. A batch with
  pages or archives keeps “Importing…”, and the bar moves once per file.

### 1.20 — Ocean by default, and a progress bar that only moves forward

- **Ocean is the default palette** for a new install. An install that already
  saved a palette keeps it; Settings → Theme switches.
- **The bar is weighted across stages and pages.** Each selected stage gets an
  equal share of its page, and the batched translation request keeps the last
  12 %. A run that does detection, OCR and inpainting on one page now moves
  0 → 33 → 66 → 100 % instead of reaching 100 % at the end of detection and
  dropping to 0 % for OCR. Detection's loading phase and pass count sit inside
  its share.
- **OCR progress cannot slip back** if a batch fails after reporting part of its
  chunk and the crops are then read one at a time.
- A sound-effect layer reads **Sound effect** in the Properties layer list,
  not "Free text".
- The README's model sizes were stale: three files (~350 MB), one TFLite layout
  graph and two ONNX OCR graphs, not 708 MB of LiteRT graphs.

### 1.19 — inpainting reports, and the bar never sits still

- **Inpainting** reports its phases: the mask build, the flat-balloon and
  flat-box fills, each tier component, the speck pass, then each LaMa tile. A
  page the tiers fill completely no longer jumps 0 % → 100 %.
- **The strip smooths between real updates.** A single native call (a 528 px
  detection pass, an OCR encoder, a LaMa tile) can block for seconds, and a bar
  that stops reads as a hung app. While the real value is unchanged the strip
  creeps forward by a random 0.15–0.5 % every 110–260 ms, never more than 8
  points past the last real value and never past 97 %, and it snaps to the real
  value the moment one arrives. A stage that restarts (detection → OCR) snaps
  back down instead of lying.
- The notification keeps the real numbers; only the in-app strip is smoothed.

### 1.18 — a loading phase for detection

- The first detection in a process opens its TFLite interpreters before any
  pass, which can take a few seconds. That time now reports as
  **Loading model (n/total)** and fills the first tenth of the Detection bar;
  the seven passes then take it from 10 % to 100 % in steps. Later pages reuse
  the interpreters, so they start at the first pass.

### 1.17 — detection and OCR report while they run

- **Detection** reports each pass as it finishes: the page is seven passes (the
  whole page plus six tiles), so the activity bar moves in steps instead of
  sitting at 0 % and jumping to 100 % after ~20 s.
- **OCR** reports as crops are read, and inside a batch it follows the token
  loop (the encoder is the first fifth, the decode the rest), so a page of
  bubbles no longer looks stuck until the last box.
- The stage strip and the notification use the same numbers; nothing else about
  a run changed.

### 1.16 — the sheet scroll no longer stretches

- The Properties, Processing and Export sheets scroll **without the stretch
  overscroll**. On Android 12+ the stretch is what the swipe felt like: with a
  text box selected the type block makes the content scrollable, so a swipe that
  ran past the end stretched and sprang back while the sheet stayed put. With
  nothing selected the content fits and there is nothing to stretch, which is
  why it only happened then. `NoOverscroll` sets `LocalOverscrollFactory` to
  null inside the sheet, so a scroll that ends simply stops.

### 1.15 — sheets settle again, and a tinted surround

- The Properties and Processing titles went back inside the scroll. A fixed
  title row above the body made an up-swipe that started on the title reach the
  modal sheet instead of the scroll. The cost is that the X scrolls out of view
  in a long layer list, which is the cheaper trade.
- In light mode the canvas is a 15 % wash of the palette's primary over white
  rather than white, so a white page has a visible edge and the surround is
  still theme-coloured instead of a plain grey. Dark mode keeps a black
  surround.

### 1.14 — the audit pass

- **Detection tiles are tiles.** The 2×3 grid's top-left crop used to count as
  the whole-page pass because both start at `(0, 0)`, so its clipped panels and
  balloons could survive beside the real ones and its finer text masks were
  discarded. A pass now carries an explicit `full` flag.
- **A failed run keeps the page.** Detection and OCR write their result only
  after they have it; a read that throws leaves the previous boxes, text,
  overlay and mask in place instead of clearing them on disk first. A successful
  detection still drops the old cleanup overlay, because it no longer matches.
- **LaMa tiles stay inside a panel.** Crops merge per panel now, so a fill on
  one side of a gutter never reads the next panel in as context.
- **Sound effects round-trip.** A drawn box has a **Sound effect** chip and
  leaves as koharu's `sfx`; an ordinary free box leaves as `text` instead of
  every custom box being called a sound effect.
- **Fit to balloon** is offered for a custom box from before 1.11 too, whose
  `autoFrame` is still true while its role pins the drawn box.
- Both sheets have a fixed title row, so the X does not scroll away, and the
  whole sheet stays at 72 %.
- Smaller: the ring fit no longer allocates an array per pixel, `Telea`'s unused
  overload and `OcrEngine.recognize` are gone, and the OCR token rule lives in
  `OcrText` with a JVM test.

### 1.13 — Properties uses the Processing sheet's backend

- The Properties cap is **72 %** of the window, exactly the Processing sheet's
  cap, instead of 80 %. At 80 % the layer list often fits without scrolling, so
  an up-swipe fell through to the sheet itself and bounced; at 72 % the content
  scrolls, the scroll consumes the gesture, and the modal sheet keeps its drag.
- Both sheets are now the same `Column` + `verticalScroll` + 72 % cap: swipe up
  scrolls, swipe down at the top closes, and the title's X, the scrim and Back
  close Properties too.

### 1.12 — Properties swipes down to close again

- The `Column` scroll is what removed the full-height bounce, so the modal
  sheet's own drag is back on: **swipe down** closes the Properties sheet. The
  title's X, the scrim and Back still close it too. Swiping up leaves the sheet
  in place; a list long enough to scroll moves the content.

### 1.11 — the first OCR token, custom boxes and the Properties sheet

- **OCR no longer loses the first one or two characters of a line.** The Hayai
  prefill's logits are the first text token; the first decode step returns the
  second. Both the per-crop and the batched paths used to append only the decode
  output, so the first token quietly vanished. `ようやく…`, `メルセデス…`,
  `ピーコ…`, `何やる気…`, `棄権…` and the rest now start correctly, on detected
  boxes and on a box the user drew.
- **A custom text box keeps its own frame.** `addTextLayer` marks it
  `autoFrame = false`, and `Frames.resolve` returns the drawn box for a
  free-text layer even inside a balloon; selecting a red box no longer jumps to
  the blue balloon. *Fit to balloon* is the explicit way back: it sets
  `autoFrame = true` and changes the role to dialogue.
- **The Properties sheet is a scroll, not a draggable sheet.** It uses a
  `Column` with `verticalScroll` instead of a `LazyColumn`, and 1.11 turned the
  modal sheet's drag off to stop the bounce at full height. 1.12 brings the drag
  back now that the `Column` fixed it, so swipe down closes the sheet again.

### 1.10.2 — detection in parallel

- **The seven detection passes now run at once on independent model
  instances.** Each pass has its own `Interpreter`, input buffer and output
  arrays; the passes share nothing, so two to four can overlap. On a High
  threading setting with six or more cores, four instances run two threads each;
  Medium, Low and Off keep the configured count instead of the burst. The model
  instances are opened in parallel too.
- **The free-memory cap is real.** Four 131 MB instances on the 2 GB emulator
  got the process killed; `ActivityManager` free memory now caps the pool at two,
  three or four instances. A 4-core/2 GB device stays with two runners and about
  30 s; a 6-core/4 GB device ran **17.5 s** where the sequential path took 45 s,
  with **the same text, bubble, panel and onomatopoeia counts and the same
  boxes**, because every pass is still run on the same graph.
- The passes are not batched through `resizeInput`: XNNPACK's delegate refuses
  a batch above one on this graph (verified on the host: B=2 fails to allocate).
- A quantized 528 export is the next lever if a 4-core phone still needs to go
  below 20 s; the model is float32 today. A 1152 single pass is not a CPU win —
  its attention is quadratic and it was the 1.5 experiment that OOM-killed the
  emulator.

### 1.9 — koharu 0.102's OCR and inpainting

- **OCR reads a page in batches.** Hayai's prefill and token loop are dynamic
  over batch, so all the crops whose patch grids are alike run as one call (up
  to eight, padded to the longest grid), with a fallback to one crop at a time
  when sizes differ. On the 11-box `Mercedes 27.1` page the batch read them in
  about 14 s on the emulator, where the per-crop path measured about 20 s on a
  page of the same size, with the same text. The 512-patch budget for long
  strips is restored from upstream's `_select_best_max_patches`.
- **Inpainting takes 0.102's fill tiers.** Around each remaining component, a
  ring 4 px out — read inside its balloon or panel — must be one colour (all
  channels within 16 of the median), a flat paper (mean under 10, no pixel over
  64), or fit a plane within those bounds, which **Telea** rebuilds. A ring that
  meets a line, art or screentone is retried per connected piece; only what is
  still art reaches LaMa.
- **`ai/Telea.kt`** is a faithful port of OpenCV's fast marching, with its
  licence. A device test fills a linear gradient behind lettering within 12
  levels; the JVM test adds a flat hole and a hole at the border.
- **LaMa tiles merge.** The leftover components are grouped into one 512 crop
  when their union fits, so three tone balloons cost one pass rather than three;
  the crop is centred so every component is at one page pixel per model pixel.
- The fills are written into a working copy as well as the overlay, so a later
  ring or Telea reads the paper an earlier tier rebuilt, not the lettering it
  replaced.
- Flat pages behave as in 1.8: the two flat passes fill them whole and LaMa is
  never opened.

### 1.8 — smart flat-fill

- Inpainting no longer sends every text box through LaMa. A balloon whose
  interior is one colour is filled from that colour, whole box plus a small pad;
  a box on a plain background is filled from the ring around it. Flatness is a
  robust test — median plus MAD and a 90th-percentile check — so a stroke the
  mask missed does not disqualify a white balloon, while screentone dots do send
  the box to LaMa.
- On two pages of `Isekai Baby 10 raw` (1284×1826, 9–10 text boxes each) this
  took the LaMa work from 12 regions / 98 s to **zero regions / under 1 s** on
  the emulator. Balloon outlines, screentone and artwork behind the lettering
  stay intact; the leftover mask rim around a filled box is cleared, and a
  fragment of 400 px or less is filled from its own ring instead of a whole
  512×512 pass.
- A page that needs no LaMa now returns the flat-filled overlay instead of a
  blank one, so the fills actually reach the canvas.
- The switch is *Settings → Thresholds → Inpainting → Smart flat-fill* (on by
  default). Turning it off sends every region through LaMa, the old behaviour.

### 1.7 — the tokenizer ships in the APK

- The Hayai repo's `tokenizer.json` answers `EntryNotFound` even with
  `?download=true`, which blocked the 1.6 model download. The tokenizer and
  position table (2 MB) are bundled again; only the two ONNX graphs download,
  and `OcrEngine` still prefers a downloaded file when one exists.

### 1.6 — the fast ONNX OCR

- The TFLite OCR pair (`ocr_encoder.tflite` + `ocr_textdecoder.tflite`, 577 MB)
  is gone. OCR is Hayai v2.7 **INT4 prefill + INT8 decode** ONNX (228 MB), the
  same models the 1.5 experiment used: on the API 35 emulator all 11 bubbles of
  the 1125×1600 page were read in about **1 s each** (`やる気出してるの〜!?`,
  `コちゃんに勝てるわけないでしょ!!`, …).
- Detection and inpainting are the 1.4 paths again: 528 TFLite detection (46 s
  for 11 text regions on the emulator) and the bundled LaMa INT8 inpainter.
- The model selection, hardware-acceleration switch and 1152 ONNX detectors from
  1.5 were removed on request; 1.5 is kept only as a checkpoint.

A full page on the 6-core/4 GB emulator is now about 34 s: detection **17.5 s**
with four runners, OCR ~14 s on a page of similarly sized bubbles (or ~20 s when
one long strip forces per-crop reads), and inpainting under 1 s on flat artwork
plus one pass per remaining tile. A phone with a faster CPU will be quicker. The
detection model is fp32 because TFLite's CPU kernels reject fp16 convolutions.

## Verified on 1.0

- **Toolchain.** Gradle 8.14.8, Android Gradle plugin 8.13.2, Kotlin 2.2.21,
  `compileSdk`/`targetSdk` 36, Compose 2025.09.01, ONNX Runtime 1.32 (the first
  line with 16 KB page alignment) and LiteRT 1.4.2. The APK ships
  `arm64-v8a` and `x86_64` only. LiteRT stays on 1.4.2 because the 2.4 line is
  compiled with Kotlin 2.4 metadata; moving it is a toolchain-wide upgrade,
  not a version bump.
- **The fork has its own identity.** The app is **Lemon MTL** (package
  `lemon.mtl`), projects and exports live in phone storage under `Lemon MTL/`,
  the settings mirror and fonts moved with them, and the
  About screen reads **Lemon MTL for Android**. The version line restarted at
  1.0; the sections below record the Koharu Mobile builds this fork grew from.
- **Five colour palettes** — Rose, Lemon, Ocean, Slate and Forest — each with a
  light and a dark surface, picked in Settings → Theme. **Ocean is the default**
  for a new install; an existing install keeps the palette it saved. The mode
  row (Light, Dark, System) still decides brightness, so a palette works in
  either. In light
  mode the area around the page is a 15 % wash of the palette's primary instead
  of white, so a white page has a visible edge and the surround still belongs to
  the theme; dark mode keeps a black surround.
- **An update check.** Every launch asks GitHub for the newest
  `finnuen/LemonMTL` release; a newer tag opens a dialog naming both versions
  with a button to the release page, and **Settings → About → Check for update**
  runs the same check on demand ("Up to date." or "Could not check."). A failed
  launch check stays silent. With no release published yet, the check reports
  current.
- **Pre-release audit fixes.** Project-archive imports no longer trust the
  scene's file names (a `../` page could write outside the project), require
  every page image, and cap entry sizes; swiping the app away during a run no
  longer leaves a foreground notification behind; a run, an export and a page
  inpaint are mutually exclusive and close-project cancels all of them; reasoning
  models no longer get an unsupported temperature; a Custom LAN endpoint can use
  plain HTTP; and the settings mirror also runs on Android 8 and 9.
- **Second audit pass.** A run that finishes while the app is elsewhere now
  posts a silent “finished” notification (the chime still plays); the Lemon
  palette is contrast-safe and the launch window follows light/dark instead of
  flashing black; ZIP/CBZ imports spool to cache and decode one page at a time;
  a Custom base URL loses any `user:pass@` before the settings mirror writes it;
  and an update redirect to a login page counts as a failure, not “up to date”.
- **Reasoning is a dropdown under Send the page image** — Off, Low, Medium,
  High, Max, default Off. Off adds nothing to the request; the levels map to
  Gemini's thinking budget (2.5) or thinking level (3), OpenAI-compatible
  `reasoning_effort`, and OpenRouter's `reasoning.effort`. DeepL has no such
  option, so the row is hidden for it. Providers do not publish their allowed
  levels, so these are presets.
- **Destructive labels follow the palette.** Delete page, Remove font, Close
  project, Close Lemon MTL and Delete project now use the palette's
  `accentForeground` instead of a fixed rose red; the Border outline uses
  `primary`. Only error states stay red.
- **A new launcher icon**: the lemon from the fork's artwork, on a rounded white
  tile (circular for `roundIcon`), with an adaptive layer so the launcher masks
  it like the old icon.
- **Upstream names stay**: the layout model is still *Koharu Layout RF-DETR Seg
  2XL* (`koharu-layout-rfdetr-seg-2xl`), and the README and About still credit
  koharu.rs. Only the app's own name changed.
- **Export picks its pixels and its quality.** A dropdown beside the save
  location offers PNG, JPEG or WebP with a 1-100 quality box, defaulting to PNG
  90; PNG stays lossless, JPEG and WebP follow the number (WebP through the
  lossy codec on Android 11+, the older one on 8-10, which still writes real
  WebP). The reset control moved into the folder card as a small arrow, where
  the separate *Reset to default* button used to sit.
- **koharu projects round-trip.** **Export → Koharu desktop** writes a `.khr`
  (a SQLite project at format 1.3.0, `application_id` "KHRU") whose background
  is the cleaned page and whose blocks carry each text box's source, translation,
  frame, style and font family; **Import** opens one and rebuilds the page,
  regions, text layers, clean-up overlay and mask. Verified both ways on the
  emulator: a 1125×1600 page with 17 regions and 11 blocks exported, then
  imported back as the same page, sizes, fonts (`CCWildWords` 20/24), and
  translation.
- **The text sits where this app drew it.** The first `.khr` files anchored every
  frame at `start`, which in koharu means the top edge of the block axis, so a
  line or four sat against the top of a tall balloon frame while this app
  centres them. Horizontal frames now carry `anchor: center` (the block axis
  follows the writing direction, so a vertical frame takes its anchor from the
  horizontal alignment instead). The export labels also say what they are:
  **Koharu desktop** with the 0.84.0-or-newer note and a warning that text box
  placement may differ slightly, and **Lemon MTL project** for this app's own
  `.zip`.
- **The font library is koharu's own.** Nothing is bundled: the faces come from
  the same Hugging Face set koharu desktop downloads (`mayocream/fonts`), and the
  font dropdown searches all 1,019 again with a star that keeps a face in the
  glyph-coverage fallback. A face downloads the first time it is picked — CC
  Wild Words and CC Wild Words Lower fetch themselves at first launch so the app
  typesets immediately — into `Lemon MTL/Fonts/`, beside the fonts you import.
  The APK carries the names, sizes and SHA-256 of each face, not the 2.8 GB of
  files, and every download is checked against its hash before it is kept. A
  download shows in the activity strip as `Downloaded Komika Slick` with a
  percentage while it runs. Settings → Fonts keeps only the imported faces, at
  the bottom of the tab.
  Verified on the emulator: the two defaults downloaded at launch, a search for
  "komika" narrowed the list, starring put Komika Hand first in Properties,
  and choosing it downloaded `hf-Komika Hand.ttf` and redrew the layer in it.
- **Detection and OCR download instead of shipping.** The APK carries LaMa, the
  tokenizer and the position table (~61 MB); the layout graph (131 MB, TFLite)
  and the two Hayai OCR graphs (228 MB, ONNX) come from
  `finnuen/lemon-mtl-models` and
  `JustANormalTinkerer/hayai-ocr-v2.7-supernova-onnx` into `Lemon MTL/Models` on
  first use, each verified against the SHA-256 in `models_remote.json` and named
  by content (`layout-97745889.tflite`). The project page shows a dismissible
  banner — "3 files are not downloaded … Pages, text boxes, fonts and exports
  work now" — with **Download now · ~350 MB** and a progress bar; a run
  downloads what it needs the same way, asking first on a metered connection.
  Verified on the emulator end to end: banner → the files over the emulator's
  host link → exact sizes (hash-checked) → banner gone → the detection stage
  ran on the page with `model layout.tflite threads=4` from the download folder.
  The APK is ~168 MB.
- **Projects rename from the list.** A pencil beside the trash opens a name
  dialog; the project *folder* is renamed with it (verified: "04 (2)" became
  `Neko chapter1` on disk), and a clash still gets " (2)".
- **Projects moved into `Lemon MTL/Projects/`.** The app's folder now reads
  `Exports`, `Fonts`, `Instructions`, `Projects`, `settings.json`; folders an
  earlier build left loose are moved in on first launch, and only a folder with a
  `project.json` is treated as a project. Verified on the emulator: all four
  existing projects appeared under `Projects/` with nothing else touched.
- **The default text style includes a face.** The "Apply to new text" block now
  starts with a font picker, so a new box (and every box detection creates)
  starts in the chosen face, colour and border, and the default face still
  downloads itself when picked.
- **Apply the default font to all text.** A card under *Default text style* takes
  the open project and switches every text box to the default face — after a
  confirmation that names the project, the face and how many text boxes it will
  touch. Sizes, colours and positions stay; one undo restores the old faces.
- **The export sheet keeps its state.** The format, pixel format and quality are
  remembered across openings (and mirrored to `settings.json` with the rest), so
  a chapter exported as JPEG reopens on JPEG. PNG now says "lossless" instead of
  showing a quality box that could not change anything — that was the report.
- **A downloaded face now applies at once.** Changing a selection to a face that
  was not on disk drew it in the system face and kept it there until the app was
  restarted: the per-text typeface choice was cached before the download. The
  cache is dropped when `FontLibrary`'s revision moves, so the page redraws in
  the new face as soon as the file lands — verified by selecting all 11 layers,
  switching to Komika Slick while the activity strip showed the download, and
  watching the page re-wrap without a restart.

## Verified on 1.23

- **Back asks before leaving a project.** The system back button and the back
  gesture used to close the project silently, skipping the warning the drawer's
  close button shows. The confirmation now lives at the app root
  (`CloseProjectDialog`), so both routes raise the same dialog; with the pages
  drawer open, back closes the drawer first. Verified all three: back on the
  canvas → dialog (Cancel stays), back with the drawer open → drawer closes and
  the canvas stays, drawer button → dialog, and its *Close project* returns to
  the list.

## Verified on 1.22

- **Settings live in phone storage too.** `Lemon MTL/settings.json` now mirrors
  every preference — theme, languages, provider and model choices, favourites,
  colour history, font stack, imported fonts, thresholds, notification sound —
  and a reinstall fills them back in. API keys are the exception and stay in
  the app's private preferences; the SAF export folder is skipped because its
  permission does not survive an uninstall. Verified with a data wipe: theme,
  recent colours and the imported font all came back from the file.
- **The eraser matches the other tools**: a filled rounded block with the
  sleeve as a band of negative space and a solid baseline, instead of the
  outline that stood out beside the Material glyphs.

## Verified on 1.21

- **The page image is no longer sent by default.** A new install translates
  the extracted text only; Settings → Translation turns the attached artwork
  on for Gemini when a page needs the balloons for context.
- **The colour row is the desktop one**: two fixed swatches (black and white)
  and after them the colours you have actually used — fill and border keep
  separate recent lists, six each, newest first, kept across restarts. A layer
  coloured before the history existed still shows its swatch, and a typed hex
  joins the list when editing finishes rather than on every digit.
- **A new eraser glyph**: the tilted block with its sleeve line and the surface
  under it, replacing the two disconnected slabs that read as a shape rather
  than an eraser.

## Verified on 1.20

- **Translation is no longer Gemini-only.** Settings → Provider has a service
  dropdown — Gemini, OpenAI, DeepSeek, OpenRouter, Groq, Mistral, xAI, Together,
  DeepL and a custom OpenAI-compatible endpoint — and each keeps its own key,
  model, base URL and favourites. The Test button translates one greeting
  through the selected service.
- **The model list is searchable and starrable.** The picker filters as you
  type and sorts favourites to the top, which is what makes an OpenRouter-sized
  list usable.
- **Imported fonts survive an uninstall.** They are copied to
  `Lemon MTL/Fonts/` in phone storage instead of the app's private folder, and a
  `fonts.txt` beside them keeps the list, so a reinstall restores the fonts
  (the files were never removed). Fonts imported before the grant are migrated
  on resume.
- **The colour box from desktop koharu is in Properties**, for both fill and
  border: saturation/value square, hue bar, hex field, presets and a
  transparent option.
- **The live text preview has a grey background** instead of black, so a dark
  text colour stays readable while editing.
- **A completion chime.** Pick one of the system notification, alarm and
  ringtone sounds in Settings → Theme, set the volume, and Preview it. Runs,
  inpainting and exports play it; imports stay silent because they finish
  immediately. The progress notification itself is silent, so the chosen sound
  is the signal.
- **A processing-time note on the project list** says that detection, OCR and
  inpainting run on the phone, can take a while, and continue in the background.

## Verified on 1.19

- **Projects are no longer lost when file access is granted.** The migration
  used to treat "the id is in the in-memory map" as "already copied", but a
  project created before the grant is mapped to its *private* folder — so it was
  never copied and the public list could not see it. Now "already migrated" means
  "inside the public root". Verified: with access revoked, `migrate-test` was
  created; granting access logged `storage: copied migrate-test into phone
  storage`, the folder appeared under `/sdcard/Lemon MTL`, and the project showed in
  the list.
- **Importing a page selects it.** On an empty project the canvas used to stay
  blank until the rail was tapped; the import now sets the active page, so the
  artwork is on the canvas immediately.
- **Font import is multi-select**: the picker accepts several files at once
  (`OpenMultipleDocuments`), and all of them are copied and listed in one pass.
- **No more lettering residue on white backgrounds.** A text box whose
  surrounding ring is a flat colour is now filled with that colour outright
  (log: `flat box 79x214 filled with #FFFFFF`), so the narration columns on the
  benchmark page came out perfectly clean instead of leaving black specks. The
  ink mask was also widened (threshold 26, smaller components kept, 6 px
  dilation) and non-bubble text now keeps its instance block as well as its ink.

## Verified on 1.18

- **Font list**: names are drawn at 17 sp (15 sp in the closed field), so the
  preview is readable at arm's length.
- **Alignment / Direction** are equal-width columns and the Start/Center/End
  chips fill theirs, so the two controls line up instead of leaving a lopsided
  gap.
- **Local fonts**: Settings → Fonts → **Custom fonts → Add local font** imports a
  `.ttf`/`.otf` from the phone. Importing `MyComicFont.ttf` listed it in Settings
  and in the picker (drawn in its own face), and selecting it rendered both the
  live preview and the canvas with it. Each entry has a star and a remove button.
- **Text Layer trash** deletes every box at once; undo brought all 17 back.

## Verified on 1.17

- **Hide all layers** sits at the left of the page bar: one tap drops every
  text box and the cleanup overlay so the original artwork shows, the icon turns
  into a crossed eye, and a second tap brings them back.
- **Properties** groups the text boxes under a **Text Layer** folder with a
  chevron and its own eye (hide/show all), and the Cleanup row gained an eye
  beside the trash button. A hidden layer no longer leaves its selection grips
  floating over the page.
- **Live text box preview** above *Source text*: the box is rendered by the same
  `PageRenderer` as the canvas, so font, size, colour, alignment and rotation
  update as they are changed.
- **koharu projects open here and go back there.** Export writes a koharu 3
  `.khr` (SQLite, page JSON, blob store) holding the cleaned page under one
  block per text box with its source and translation, so the desktop shows the
  lettering where this app placed it; Import opens a `.khr` the same way, taking
  the background, every block's text, style and frame, plus the clean-up and
  mask tiles as this app's overlays. A face the desktop does not have falls back
  to CC Wild Words there; a koharu CJK family that is not in its font store
  falls back to Adobe Heiti here.

## Verified on 1.16

- **Remove brush** paints a translucent red highlighter while the finger is
  down, so the area about to be inpainted is visible before the release.
- **Text box borders** are now 2.5 px of solid red instead of a thin translucent
  line; they read on white pages and in dark mode.
- **Undo/redo across fills works.** Replaced cleanup overlays stay on disk, so
  undoing the second inpaint restores the first fill instead of appearing to
  wipe both (the file the undo pointed at used to be deleted). Orphaned overlays
  are swept when a project is opened. Verified: create box A → fill, create box
  B → fill, undo restores A's fill, undo again removes B, redo puts it back.
- **Cleanup row has a delete button**; the overlay clears and undo brings it
  back.
- **Licensing**: `LICENSE` (Apache 2.0), `NOTICE` and `THIRD_PARTY_LICENSES.md`
  added; Settings → About names the licence, and the README has a licence
  section. Third-party terms covered: layout checkpoint (custom, Manga109),
  Hayai OCR (Apache-2.0), LaMa weights (MIT) and ONNX export (Apache-2.0),
  ONNX Runtime (MIT), LiteRT and AndroidX (Apache-2.0), and the two bundled
  fonts (commercial/proprietary, not granted by this project).

## Verified on 1.15

- **Inpainting runs LaMa at 512 through ONNX Runtime** instead of the 128 px
  TFLite export. On the benchmark page the balloon interiors come back white
  with their outlines intact, the narration columns clear, and the screentone
  behind the free-floating bubbles continues instead of turning into a white
  patch — the failure the desktop screenshot highlighted.
- **Free text no longer produces a white rectangle.** A box drawn with the Text
  tool is masked by its ink, not by its box: a blank box over tone or hair is
  left alone (the run logs "no lettering ... skipped"), and a box around real
  text removes only the strokes.
- Cost: one 512 pass per text region, so a page with a dozen regions takes about
  80 s on the emulator at 4 threads; a phone's big cores are several times
  faster.

## Verified on 1.14

- **Detection** on the user's benchmark page (`04.jpg`, 1125x1600, the page in
  the desktop screenshot): the layout model now runs the whole page plus a 2x3
  tile grid, and the merged result covered the narration columns at the bottom,
  both halves of the long balloon line, the small `では` bubble and the
  screentone bubble that the single pass missed. 11 text layers versus the
  whole-page pass alone losing the small ones.
- **Inpainting** on the same page: text removed from every detected balloon,
  the balloon outlines and the artwork around them intact, and the narration
  columns cleared — no more white blocks over the box. The mask is built from
  the detector's lettering masks and clipped inside the balloon, so the outline
  survives.
- Remaining gap against the desktop: `lama.tflite` is a 128 px export, so
  texture over screentone is softer than the desktop's native-size LaMa. Flat
  balloons match; a 512-input model is the recorded next step.

## Verified on 1.13

- **Properties** is one scroll again: the compact type block, source and
  translation, then the layer list, all in the same sheet with no inner window
  and no cut-off field. Source and translation now fill the width.
- Ticking a layer in that list still leaves the list in place until the sheet
  reaches full height; **Select all** ticks both rows as before.

## Verified on 1.12

- **Border** now draws red dashes instead of theme grey, which was nearly
  invisible over a white page and in dark mode: with nothing selected, both
  boxes on the test page showed a clear red dashed outline.
- **Layer ticks** work like page ticks: the row selects one layer, the box on
  its left adds or removes it, **Select all** ticks both rows (and became
  **Deselect all**), and a second tap cleared them. The rows no longer carry a
  highlight of their own.
- **Type block** is denser and sits above the list: font, colour, size,
  alignment beside direction, rotation beside border width all fit without
  scrolling, and the half that was covered before is gone.
- **Pages rail** has the same **Select all** / **Deselect all** in its header
  and ticks or clears every page in one tap.

## Verified on 1.11

- **Selected text box** scope, on a page with two boxes: Detection greyed out
  ("Not needed: the text box is already placed") and its Run disabled; OCR read
  only the ticked box (one 153x161 crop in the log) and left the other layer
  alone; Inpainting filled only that box (one component, 7.1 s) and the rest of
  the balloon kept its lettering; translation wrote that layer only. Free text
  placed with the Text tool goes through the same path.
- **Border** switch in the bar: with nothing selected, both boxes got a dashed
  outline; the setting survived a reinstall and a restart.
- **Rotation**: free angles were kept (82.1°, 172.3°), a drag ending near a
  quarter turn stored exactly 90.0°, the chrome, grips and text turned together,
  and **Reset** returned the layer to 0°.
- **Multi-select**: ticking two rows in Properties gave "2 layers" with both
  rows highlighted and one typography edit covering both; the sheet keeps a
  fixed height, so the rows stay under the finger.

## Verified on 1.10

- **Import** and *Create* share one row on the project list, same `PrimaryButton`
  size and the same `+` icon: *Create* greys out until a name is typed, *Import*
  stays enabled, and tapping it still opened the picker and imported
  `import-test.zip` as "Sample page (4)".
- Typing a name enables *Create* in place, with no layout shift.

## Verified on 1.9

- **Import project** on the project list created "Sample page (3)" from a
  project ZIP and opened it, pages and scene intact; the same button turned a
  one-image ZIP into a new "pages-test" project with its page, so both paths
  work;
- the exported OCR `.csv` began with
  `"# Lemon MTL translation sheet: fill \`translation\` from \`source\` (Japanese -> English). ..."`,
  then the lines of `Lemon MTL/Instructions.txt` as quoted `#` rows, then the
  `key,page,index,source,translation` header and the 9 bubbles; re-importing a
  copy of that sheet with one translation filled in wrote "Hello from the
  sheet" to the matching layer;
- switching pages no longer reuses the previous page's bitmap: the source and
  cleanup states are recreated per page, so a stale cleanup overlay cannot be
  composited onto the next page while its own bitmap decodes.

## Verified on 1.8

- the page bar sits above the toolbar at the same height: `«` and `»` render as
  14 dp glyphs in 30 dp targets, `‹` and `›` as 22 dp glyphs in 88 × 40 dp
  buttons, with the counter between them;
- on a two-page project, Next moved to 2/2, Last jumped there, First returned to
  1/2, and tapping the counter, typing 2 and pressing Go switched to page 2; the
  buttons disable at the ends.

## Verified on 1.7

- the Threading dropdown shows the real core counts on the device (High · 4
  cores, Medium · 3, Low · 2, Off · 1 on the four-core emulator) and persists;
- Switching to Off reached the runtime — the log shows
  `threading: OFF -> 1 thread(s)` and `model ocr_encoder.tflite threads=1` — but
  the OCR encoder stayed at ~1.8 s, the same as four threads. The setting is
  wired correctly; this model simply does not scale with threads;
- `/sdcard/Lemon MTL/.nomedia` is created, and MediaStore has no rows under
  `/sdcard/Lemon MTL/` (project pages, cleanup and masks), while an exported PNG in
  `Download/Lemon MTL` remains indexed — that folder was the export default then;
  exports now live under `Lemon MTL/Exports` and are covered by the same marker.

## Verified on 1.6

- `/sdcard/Lemon MTL/Instructions.txt` is created on first launch (empty until the
  guidance is set);
- writing two guidance lines into that file and returning to the app showed them
  in Settings → Translation, and saving an edit there wrote them back to the
  same file.

## Verified on 1.5

- with "All files access" granted, the existing project appeared in
  `Lemon MTL/Sample page/` (project.json, pages, cleanup, masks) and later edits
  were written there; the start screen swapped its grant card for
  "Projects are stored in phone storage / Lemon MTL";
- OCR texts exported as a BOM-prefixed UTF-8 `.csv` with
  `key,page,index,source,translation`; after filling the translation column and
  importing it through the file picker, the banner read "Imported 9
  translation(s)" and the scene held them;
- a project `.zip` imported as a new project with 1 page, 9 layers, 24 regions
  and its mask restored - no mask or cleanup entry became a page;
- **Redo translate** on one text box turned `煙突修理?` into `Chimney repair?`
  while the other layers stayed untouched;
- the run bar reads `Current page · stages 1 2 3 4` again.

A duplicate project id (from importing an archive and from a repeated
migration) crashed the project list; imports now get a fresh id, the migration
checks the disk before copying, and the list keeps one entry per id.

## Verified on 1.4

- the processing sheet reads Scope → Stages with a Run on each row → **Run
  selected** → Output; a per-stage Run ran Inpainting alone and replaced the
  cleanup overlay with a new file;
- re-running OCR cleared every translation and re-read the sources; re-running
  Detection cleared the text, regions and cleanup overlay, then found 9 layers
  and 24 regions, all seeded black with a 4 px border;
- with the Gemini key removed, Run still started (detection/OCR) and the banner
  read "Gemini API is missing; running the selected stages except translation.";
- the progress strip is an overlay: page pixels are identical before and during
  a run, so the canvas no longer jumps;
- the Text tool creates a 270 × 270 box on a tap and a 208 × 104 box on a drag;
- deleting a ticked page drops it from the selection (the rail stops saying
  "1 selected" and the sheet counts 0).

## Verified on 1.3

Checked on the emulator after the confirmation, preview and inpainting changes:

- closing a project shows "Closing the project stops all processing…"; after
  confirming, the start screen appears and `ProcessingService` and its
  notification are gone;
- Close Lemon MTL on the project list, after its confirmation, leaves `pidof`
  empty — no process, service or notification;
- the page menu now reads Rename, Move up, Move down, Delete page only;
- the processing sheet is one scroll (Scope, Stages, Output) with Run at the
  bottom, and starting a run from it works;
- at 57% zoom the page edges sit at x≈220 and 860 of 1080 — centred, as a page
  smaller than the view should be;
- a mid-drag screenshot shows a brush stroke in `#D32F2F` before the finger is
  lifted, and the eraser removes it live (the pixel returns to the artwork);
- detection thresholds 0.671 → 0.25 with "Reset to default";
- the progress strip under the processing bar shows `OCR · Reading page (1/9)`,
  its percentage and a stop button;
- inpainting logs each decision: seven genuinely uniform balloons were filled
  `#FFFFFF`, three components went to LaMa.

## Verified on 1.2

The 1.2 layout and processing changes were checked on the same emulator, each
against the device state rather than a screenshot alone:

- zoomed to 162%, the title-bar pixels are identical to the fitted view — the
  canvas is clipped and no longer paints over the bar;
- a corner grip resizes the box (36,110–82,441 became 36,110–132,492) and Undo
  restores both the box and `autoFrame`;
- a brush stroke appears in the canvas screenshot at the stroke's pixel without
  leaving the page, and the overlay file name changes each time;
- Images, CBZ and the project archive all export; the ZIP follows the page scope
  (one page selected, one page inside) and uses forward-slash entry names;
- a folder chosen in the system picker is kept across a force-stop and used for
  the next export; Reset returned to the `Download/Lemon MTL` default of that
  build (exports now go to `Lemon MTL/Exports/<format>/`);
- with the render running and the app backgrounded, `dumpsys` shows
  `ProcessingService isForeground=true` and a "Lemon MTL · OCR" notification; both
  are gone when the run finishes;
- Quit leaves no process (`pidof` empty), no service and no notification;
- the API key field shows dots plus a Show key toggle;
- minimum font size: 96 changes the exported PNG (2,032,977 bytes), 0 restores
  the byte-identical baseline (2,200,184);
- the stage indicator follows Scope and Stages, and the Output page carries the
  persisted translator model.

The 1.1 checks still hold: typed size and hex values survive focus changes, the
Gemini list persists across launches, brush colour survives a restart, and a
full page runs Detection → OCR → Translation → Inpainting.

`.\gradlew.bat :app:testDebugUnitTest` covers the geometry, edit, history,
selection, export-scope and export-location rules without a device.

## Model provenance

The three checkpoints are the ones koharu downloads, converted to TFLite from
the local Hugging Face cache:

| Model | Source | Export |
|---|---|---|
| `koharu-layout-rfdetr-seg-2xl` | `mayocream/koharu-layout-highres` | RF-DETR Seg 2XL at 528×528 |
| `hayai-ocr-v2.7-supernova` | `JustANormalTinkerer/hayai-ocr-v2.7-supernova` | split vision encoder + text decoder |
| `lama-manga` | `mayocream/lama-manga` | LaMa at 512×512, int8 ONNX (ONNX Runtime) |

Weights load with a strict key match against the original checkpoints; the
conversion scripts and validation notes live with the Lemon MTL project under
`tools/` and `D:\Programs\LemonMTL-py`.

## Known limits

- Inpainting fills a balloon flat only when the pixels around the text are
  genuinely uniform; anything with tone or shading goes through LaMa, which is
  slower but no longer leaves a white block. Region crops are 512 px squares.
- A run continues while the app is in the background or the screen is off, but
  closing the project or removing Lemon MTL from Recents stops it.
- OCR is autoregressive on the phone: expect seconds per bubble, not per page.
- Only Gemini receives the page image with the translation request. The
  OpenAI-compatible providers and DeepL translate the extracted text, without
  the artwork as context, because vision needs a different request shape per
  service. DeepL also ignores the translation instructions.
- Vertical CJK typesetting is a simple column layout, not koharu's full
  HarfBuzz shaping with punctuation re-centring.
- A koharu project round-trips through text and artwork, not through
  everything: the clean-up is flattened into the exported background and written
  back as one overlay, so per-block clean-up does not survive a second trip
  through koharu, and a rotation other than a quarter turn is exported straight.
- Fonts come from the network the first time they are used: the names ship in
  the APK, the previews and the faces themselves come from koharu's Hugging Face
  dataset. A face already in `Lemon MTL/Fonts/` works offline, and the catalog
  is a snapshot — `tools/build_font_catalog.mjs` refreshes it.
- Behaviour on a 3 GB phone is untested: the app bundles LaMa (~61 MB) and
  downloads the detection and OCR graphs (~350 MB); a busy page keeps several
  page-sized bitmaps, so memory is the most likely thing to run out first.
- The app allows cleartext HTTP app-wide, because a Custom provider on the LAN
  (Ollama, LM Studio) usually speaks plain `http://`. Every hosted provider is
  HTTPS; nothing else the app does uses cleartext.
- A model download cannot resume: if the connection drops at 120 MB of the
  131 MB layout graph, it starts that file again. Files are verified against the
  SHA-256 in the manifest, so a bad download is rejected rather than kept.
- No PSD export and no Agent panel.

## Layout

```
app/src/main/java/lemon/mtl/
  ai/        model loading, detection, OCR, inpainting, translation, pipeline
  data/      settings, project store, import (ZIP/CBZ/CSV/koharu), stroke painting
  domain/    pure geometry and edit rules (box resize, balloon frames, history)
  export/    image, CBZ, project-archive and koharu writers; format, scope, destination
  model/     scene types, the font library and the model index/downloads
  render/    text fitting and page compositing
  service/   foreground service, progress notification, wake lock
  ui/        Compose screens; editor/canvas/ owns every pointer gesture
  vm/        editor state and commands
```

## Licence

Lemon MTL for Android is licensed under the **Apache License 2.0** — see `LICENSE`
and `NOTICE`. It is an independent Android reimplementation of koharu
(https://github.com/mayocream/koharu, Apache-2.0 OR MIT); no code from that
project is included, only its behaviour and its model choices.

The models, runtimes and fonts keep their own licences: the layout checkpoint is
a custom-licensed RF-DETR trained on Manga109, Hayai OCR and the LaMa ONNX export
are Apache-2.0, and the LaMa manga weights are MIT. No font file ships in the
APK — the comic faces come from the `mayocream/fonts` dataset the koharu desktop
uses, are fetched on demand, and remain commercial or proprietary; this project
grants no right to redistribute them. `THIRD_PARTY_LICENSES.md` lists every
component with its terms.
