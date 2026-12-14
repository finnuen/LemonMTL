Direct download latest

Android        :  https://github.com/finnuen/LemonMTL/releases/latest/download/LemonMTL.apk

# Lemon MTL for Android

Lemon MTL is a native Android fork of [Koharu](https://koharu.rs), the desktop
manga translation editor. The editor, font library and renderer run on the
phone; translation goes to the provider you choose. No account, no companion
server, no desktop app.

Two small companions: [QuickCSV](https://github.com/finnuen/QuickCSV) turns a
chatbot's table into the `.csv` this app imports, and
[QuickRename](https://github.com/finnuen/QuickRename) renames a batch of images or folders.

## Runs on a potato

Small is the default, and small is fast: the smallest models are what a fresh
install downloads.

- **System requirement:** a potato — any 64-bit phone on Android 8.0 or newer.
- **Speed:** about **5 s a page** at its fastest, with the smallest models.
  Translation time is on top of that, and depends on the service you pick.
- **Size:** about **200 MB** installed — the app (about 107 MB) and the
  smallest model set (about 37 MB), with room for fonts and a project.

![Lemon MTL: project list, canvas, processing sheet and export sheet](docs/lemon-mtl-overview.png)

## What it does

A page goes through five stages:

1. **Detection** finds the text blocks. **AnimeText YOLO12** comes in five
   sizes (X, L, M, S, N; N is the default), or the **Koharu Layout RF-DETR**
   model finds text, balloons, panels and sound effects together.
2. **Masking** decides what the inpainter may erase: the detector's own mask
   (the default), or the **comic text mask** that marks just the lettering.
3. **Inpainting** paints out the source lettering with **Hayai Inpaint Nano**
   (the default, 9 MB) or **LaMa Manga** (slower, better on tone and fine
   lines). The fill is the model's answer over the mask; there is no flat-fill
   fallback.
4. **OCR** reads each box. **Manga OCR CharSpot** is Japanese-only and comes in
   small and nano (nano by default); **PaddleOCR PP-OCRv6** reads Chinese,
   Japanese, English and 46 Latin-script languages, in small and medium tiers;
   **Hayai OCR v2.7 Supernova** reads Japanese, English and Korean (191 MB).
5. **Translation** sends one page per request, so a slow answer or a dropped
   connection costs that page and no more. Gemini, OpenAI, DeepSeek,
   OpenRouter, Groq, Mistral, xAI, Together, OpenCode Go, DeepL, any
   OpenAI-compatible endpoint, or a local endpoint on your own network.

Then the translation is typeset back into the page with auto-fit text and
per-layer font, colour, outline, alignment and writing direction. A run works
one page at a time through all five stages, so a chapter finishes page by page.

**Auto-fit to bubble** is on by default at 90 %: after a translation, a box
inside a balloon is fitted once to that share of the balloon's inner frame, and
the minimum font size still wins when it is larger. The percentage is 50–150 %
in Settings → Fonts. It fixes most balloons, but a curved outline, a long word
or a merged pair can still leave some space. A project can also be marked
**Translated** from its row by hand.

## The editor

- **Project list** — create, import, export and run. Tap a row to open it. A row
  keeps its tick and a three-dot menu: *Delete*, *Archive*, *Set as translated*
  and *Rename*; with projects ticked, the first three act on all of them, and
  *Delete* and *Archive* ask first. Sort by newest, oldest, last open, name or
  page count. Long names keep their ending (`Backwater Du…Me chapter 10`). The
  Recycle bin shows each project's page count and deletion time, with the same
  middle ellipsis. The instructions profiles window has a *Recycle bin...* of its
  own, and its *Empty bin* only removes guidance files.
- **Canvas** — pinch to zoom, drag empty space to pan, tap the drawn text to
  select it. A selected box gets a size bar: outline width and font size
  (4-point steps, or a typed exact size; 0 returns to Auto). Drag a box to move
  it, a corner grip to resize it, the round grip to rotate it. Double-tap a
  selected box to edit on the page; while the inline editor is open, tapping the
  source text copies it. A size step, a corner resize or closing the editor
  keeps the text on the lines it already has; editing the translation, or
  changing its face or writing direction, wraps it again. Long-press for
  Select/Unselect, Hide or Delete.
  Double-tap empty canvas to zoom around the finger.
- **Tools** — Select, Text, Brush, Eraser, Colour picker and Remove. The brush,
  eraser and remove tools add a size strip; the brush and picker share the
  colour row. The eraser and the inpaint (remove) brush bring the mask up with
  them, draw the cleanup under it, and the strip's *Mask* slider sets the red
  wash; leaving either tool hides the mask again. The picker's loupe samples on
  release. A second tap on a paint tool returns to Select.
- **Properties** — one scroll: type controls, source and translation, then the
  layer list with ticks and the *Select all* / *Deselect all* control. It is
  capped at 72 % of the window. The font dropdown searches koharu's 1,019-face
  library and lists your imported fonts; Settings → Fonts manages the imported
  ones.
- **Processing** — tap the scope pill in the bar to open Scope, Stages (each
  with Run), Output and **Run selected stages**. The scope can be the current
  page, the selected text boxes, selected pages or the whole project. The stage
  ticks are saved with the chapter on this phone; a chapter that never ticked
  its own starts with all five. The stage models and provider are shared by
  every chapter. The scope and the pages ticked in the drawer are the chapter's
  too, saved with it; a new chapter starts on *Current page* with nothing
  ticked. Pause keeps the place; Stop does not. A run keeps going in the
  background, and a swiped task leaves it running in the foreground service;
  reopening while it works opens the project read-only, with a banner naming
  the page it is on, a percentage and *Stop run*. Its progress names the page by
  number: `page 4` for a one-page run, `page 1 of 3` when it covers more.
  **Skip failed pages** is on by default: a failed page is marked in red in the
  pages drawer and the run moves on; if any page was skipped, the run ends
  *Paused* so Resume retries them. Settings → Pipeline has the switch.
- **Export** — current page, selected pages or all pages; PNG, JPEG or WebP
  images, a comic archive (`.cbz`, or `.zip` when Settings → Pipeline asks for
  it), a koharu `.khr`, a Lemon MTL project `.zip`, or OCR text as UTF-8 `.csv`.
  Everything lands in `Lemon MTL/Exports/<format>/`, or in a folder you pick
  once. The sheet remembers the last format, image format and quality.
- **Import** — images, ZIP/CBZ page archives, a Lemon MTL `.zip`, a koharu
  `.khr`, or a translated `.csv`. The project list can import a whole batch;
  plain images in one batch become one project, and a returned `.csv` is matched
  to its project by name.
- **Chatbot without a `.csv` download** — if the translated table comes back as
  text, [QuickCSV](https://github.com/finnuen/QuickCSV) turns it into the file
  this app imports.

## Models

No model weights ship in the APK; the Hayai reader's 2 MB tokenizer and
position table are bundled. Every other file downloads the first time a stage
needs it, is checked against its SHA-256, and stays in `Lemon MTL/Models`. The
default set is about **37 MB**; a bigger model is a bigger download.

| Stage | Default | Other choices | Default size |
|---|---|---|---|
| Detection | AnimeText YOLO12N | YOLO12 X/L/M/S, Koharu Layout RF-DETR 2XL | 10 MB |
| Bubble | Comic text bubble detector | Speech bubble YOLO11n, From the detector | 11 MB |
| Masking | From the detector | Comic text mask | none |
| OCR | CharSpot nano | CharSpot small, PaddleOCR small/medium, Hayai OCR v2.7 Supernova | 7 MB |
| Inpainting | Hayai Inpaint Nano | LaMa Manga | 9 MB |

Bubble detection runs after detection only while Auto-fit to bubble is on, and
is picked in Settings → Pipeline or in the detection row's drop-up in the run
sheet. The two bubble models are for text-only
detectors such as AnimeText; the layout model already supplies its own balloons.

Fonts are not bundled either: the 1,019 faces come from koharu's
`mayocream/fonts` collection, mirrored at `finnuen/lemon-mtl-fonts`, and
download on first use, with CC Wild Words and CC Wild Words Lower fetched at
first launch. The model index is
`assets/models_remote.json`; the weights are mirrored in
`finnuen/lemon-mtl-models` on Hugging Face.

Model licences differ from the app's Apache-2.0: AnimeText is GPL-3.0,
CharSpot is CC BY-NC-SA 4.0, the layout model is AGPL-3.0, and the other
models are Apache-2.0 or MIT. They are downloaded on request and never bundled.
See [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).

## Storage

```
Lemon MTL/
  Projects/<name>/        project.json, pages/, cleanup/, masks/, history/ (optional)
  Trash/Projects/<name>/  deleted projects, until restored or emptied
  Trash/Instructions/     deleted guidance profiles, until restored or emptied
  Exports/<format>/       Images/, Comic Archive/, Koharu desktop/, ...
  Fonts/                  library faces and imported faces
  Instructions/<name>.txt translation guidance, one file per profile
  Models/                 downloaded weights
  Updates/                the downloaded update APK, until it is installed
  settings.json           preferences, never API keys
  logs/                   one log per launch, the ten newest kept
```

A project is a folder of ordinary files: copy it to back it up, or read it with
a file manager. Once projects live in the shared tree, uninstalling the app does
not remove them. Android 11+ needs “All files access” for the shared tree; until
then projects live in the app's private storage and are copied out on the first
grant. A `.nomedia` marker keeps pages and overlays out of the gallery. Exports
use the same tree, or the folder chosen in the export sheet.

## Requirements

- Android 8.0 (API 26) or newer, arm64 or x86_64.
- About 200 MB free: the APK is about 107 MB, the smallest model set adds 37 MB,
  and fonts, logs and a project need room of their own.
- On Android 13+, allow notifications: the foreground-service notification is
  how a long run is kept alive and how its progress is shown.
- An API key for the translation service you choose, entered once in
  Settings → Provider. A local endpoint can work without one.

## Build

The Android SDK and a JDK 21 are needed. The project builds with Gradle 8.14.8,
AGP 8.13.2, Kotlin 2.2.21 and `compileSdk`/`targetSdk` 36. Point
`local.properties` at the SDK:

```
sdk.dir=C:/Users/<you>/AppData/Local/Android/Sdk
```

Then:

```powershell
$env:JAVA_HOME="$env:LOCALAPPDATA\Programs\jdk21"
$env:PATH="$env:JAVA_HOME\bin;$env:PATH"

.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat -PnoGeminiKey :app:assembleDebug
```

`-PnoGeminiKey` builds without a credential in the APK. The debug APK is
`app/build/outputs/apk/debug/LemonMTL_v<version>.apk`; the release build is
`app/build/outputs/apk/release/LemonMTL_v<version>.apk`. The unit tests cover
the pure geometry, edit and import rules and need no device; the inpainting
model lab is `tools/inpaint_lab.ps1` with `InpaintModelsTest`.

Release builds use `assembleRelease` and sign with `keys.properties`, which is
gitignored. A private build can bake in a Gemini key with `gemini.api.key`;
never do that for a public APK.

## Privacy and keys

Pages and projects stay on the phone. Translation sends the extracted text —
and the page image, only if you turn that on — to the provider you pick. Model,
font and update requests go to Hugging Face and GitHub and carry no identifier.
API keys live in the app's private preferences and are excluded from
`settings.json`; unfocused, the field shows only an indicator, not the whole
key. Focusing reveals it for editing, and Copy and Cut are removed from its
menu.

## Licence and credits

Lemon MTL is Apache-2.0; see [LICENSE](LICENSE) and
[THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md). It is a fork of
[Koharu](https://koharu.rs) (`mayocream/koharu`), and upstream model names such
as `Koharu Layout RF-DETR Seg 2XL` are kept as they are.

## More

- [CHANGELOG.md](CHANGELOG.md) — what each release added.
- [AGENTS.md](AGENTS.md) — the module map, what must keep working and the
  recipes for changing the app.
- [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md) — model and library terms.
