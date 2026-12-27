Direct download latest

Android        :  https://github.com/finnuen/LemonMTL/releases/latest/download/LemonMTL.apk

# Lemon MTL for Android

Lemon MTL translates manga pages on your phone. It is based on [Koharu](https://koharu.rs) and keeps the editor, fonts and renderer local; translation goes to the provider you choose. No account, companion server or desktop app is needed.

<p align="center">
  <video src="docs/lemon-quick.mp4" controls muted loop playsinline width="360"></video>
</p>

## What it does

A page runs through five stages, one page at a time:

- **Detection** finds text boxes (and balloons with a bubble detector).
- **Masking** marks what may be erased: the detector's mask or the comic text mask.
- **Inpainting** removes the original lettering with Hayai Inpaint Nano or LaMa.
- **OCR** reads the text with CharSpot, PaddleOCR or Hayai OCR.
- **Translation** sends one page per request to DeepSeek, Gemini, OpenAI, OpenRouter, Groq, Mistral, xAI, Together, OpenCode Go, OpenKodo, Vercel AI Gateway, DeepL, an OpenAI-compatible endpoint or a local [TranslateServer](https://github.com/finnuen/TranslateServer).

Translation providers have a configurable fallback chain of provider-plus-model steps. You can also skip provider translation: export OCR text as `.csv`, translate it with a chatbot, and import the returned sheet.

The translated text is typeset back onto the page with auto-fit, optional bubble fitting, fonts from a 1,019-face library or your own `.ttf`/`.otf` files, and per-box colour, outline, alignment and writing direction.

## Editor

- **Canvas:** pinch to zoom, drag to pan, select or drag text boxes, resize from corners, rotate, and double-tap a selected box to edit it in place.
- **Tools:** Select, Text, Brush, Eraser, colour picker and Remove, with live stroke preview and magnifier loupes.
- **Text:** auto-fit or exact font size, border width, source text, translation, bubble fit and a layer list in Properties.
- **Pages:** thumbnails, reorder by number, rename, reviewed marks, clear translations, replace images, and sort by name.
- **Projects:** groups, archive, Recycle bin, read-only previews, search, find & replace, duplicate, rename and a `Translated` mark.
- **Background runs:** runs keep going with the screen off or after leaving the app, with Pause/Resume/Stop, progress notifications, resumable unfinished pages and a timing summary.
- **Guidance:** translation instructions live in profiles under `Lemon MTL/Instructions/`; a project picks its profile once and can also use a secondary profile or `None`.

## Models and fonts

No model weights ship in the APK; only the Hayai tokenizer is bundled. Each model downloads on first use, is checked against its size and SHA-256, and is stored in `Lemon MTL/Models/`.

| Stage | Default | Other choices |
|---|---|---|
| Detection | AnimeText YOLO12N (10 MB) | YOLO12 S/M/L/X, Koharu Layout RF-DETR 2XL |
| Bubble | Comic text bubble detector (11 MB) | Speech bubble YOLO11n, from the detector |
| Masking | From the detector | Comic text mask (55 MB) |
| OCR | CharSpot nano (7 MB) | CharSpot small, PaddleOCR small/medium, Hayai OCR v2.7 Supernova |
| Inpainting | Hayai Inpaint Nano (9 MB) | LaMa Manga |

The default set is about **37 MB**. Bigger models mean bigger downloads and slower runs. Model licences differ from the app's Apache-2.0 licence (`AnimeText` is GPL-3.0, `CharSpot` is CC BY-NC-SA 4.0, the layout model is AGPL-3.0); see [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).

Fonts download on first use from koharu's library, mirrored at `finnuen/lemon-mtl-fonts`, with fallback to `mayocream/fonts`. `CC Wild Words` and `CC Wild Words Lower` are fetched at first launch.

## Export and import

Export the current page, ticked pages or the whole project as PNG, JPEG or WebP images, a comic archive (`.cbz` or `.zip`), a koharu `.khr`, a Lemon MTL project `.zip`, or OCR text as UTF-8 `.csv`. Exports land in `Lemon MTL/Exports/<format>/` or a folder you choose.

Import images, image archives (ZIP/CBZ), project archives, `.khr` files or translation `.csv` sheets. A batch of images becomes one project; a returned `.csv` is matched to its project by file name and fills or overwrites translations after asking.

## Storage and backup

```
Lemon MTL/
  Projects/<name>/            project.json, pages/, cleanup/, masks/, history/
  Projects/<group>/<name>/    projects inside a group
  Archived/                   archived projects and groups
  Trash/                      Recycle bin for projects and guidance profiles
  Exports/<format>/           exported images, archives, CSV, .khr
  Fonts/                      downloaded and imported fonts
  Instructions/<name>.txt     guidance profiles
  Models/                     downloaded model weights
  settings.json               preferences (never API keys)
  logs/                       one log per launch, newest ten kept
```

Projects are ordinary folders: copy one to back it up or open it with a file manager. On Android 11+, grant `All files access` to keep projects in shared storage; until then they live in private storage and are copied out on first grant. A `.nomedia` marker keeps pages and overlays out of the gallery. Uninstalling the app does not remove shared-storage projects.

## Requirements

- Android 8.0 (API 26) or newer on `arm64` or `x86_64`.
- About **200 MB** free: the APK is about 107 MB, the default models add about 37 MB, plus room for fonts and projects.
- On Android 13+, allow notifications so background runs can show their progress.
- A provider API key in `Settings → Provider`, or a local endpoint such as TranslateServer. Pages stay on the phone; extracted text is sent to the provider you choose, and the page image only where supported and enabled.

## Build

Install the Android SDK and JDK 21, and point `local.properties` at the SDK:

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

The debug APK is `app/build/outputs/apk/debug/LemonMTL_v<version>.apk`; the release APK is `app/build/outputs/apk/release/LemonMTL_v<version>.apk`. `-PnoGeminiKey` builds without a credential in the APK. Release builds use `assembleRelease` and sign with the gitignored `keys.properties`.

## Privacy and licence

Projects and pages stay on the phone. API keys live in the app's private preferences and are excluded from `settings.json`; while unfocused a key field shows only a masked indicator. Model, font and update requests go to Hugging Face and GitHub without an account identifier.

Lemon MTL is Apache-2.0; see [LICENSE](LICENSE) and [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md). It is based on [Koharu](https://koharu.rs) (`mayocream/koharu`), and upstream model names such as `Koharu Layout RF-DETR Seg 2XL` are kept as they are.

## More

- [CHANGELOG.md](CHANGELOG.md) — what each release added.
- [AGENTS.md](AGENTS.md) — module map, rules and recipes for changing the app.
- [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md) — model and library terms.
