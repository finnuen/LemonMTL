# Lemon MTL — release notes

Every version of the Android app since the fork's first release, newest first.
1.0 was the port itself: on-device detection, OCR and inpainting, the page
editor, projects in phone storage, and the import/export formats. The notes
below record what changed after it.

The version number lives in `app/build.gradle.kts` (`appVersion`); `versionCode`
is derived from it.

## 1.56 - Hayai Inpaint Nano re-pinned to the author's newer weights

- The upstream repository replaced `hayai_inpaint_nano_512.onnx` in place twice
  on 1 Dec ("fix screw up", then "better... hopefully"). Same size, different
  bytes, and a silent change is exactly what the app's hash check exists for: the
  index now carries `77780a30…` and this build re-downloads the file under its
  new content name.
- No speed change (measured 372 ms against 382 ms per 512 crop on the same page)
  and no visible regression in the crops compared against the previous file and
  LaMa.
- The model card of `finnuen/lemon-mtl-models` now lists every file with its
  size, stage, provenance and licence, says how the app pins and verifies them,
  and records that the two `ocr_*.tflite` graphs are legacy.
## 1.55 - a loupe you can aim with, and a log for the morning

- **The brush, eraser and remove loupe now sits above the finger**, like the
  eyedropper's, and what it shows inside is **the brush** at its magnification
  instead of a crosshair: the true footprint stays on the canvas under the
  finger. The gap between the two is 48 px (four times what it was), so the hand
  does not cover the thing being aimed at.
- **Hayai Inpaint Nano is a selectable inpainter** again (8.8 MB, eight times
  LaMa's speed, trained on Manga109). It blurs a screentone under the lettering
  where LaMa continues the dots, so LaMa stays the default.
- **OpenCode Go starts on `deepseek-v4.1-flash`** instead of `hy4-flash-free`.
- **A run that has both translation and inpainting translates first and fills
  last.** The words are on disk before the slow half starts, so a run stopped in
  the middle keeps them. The stage rows keep their numbers and the bar stays
  monotonic (detect, read, translate, fill).
- **A batch of images is one project.** Picking 38 pages at once used to make 38
  projects, one page each; now it makes one project, named after the first file,
  with the pages in the order the picker listed them. Archives and translation
  sheets still import as themselves.
- **Every run writes a log file**: `Lemon MTL/logs/run-YYMMDD-HHMMSS.log`, one
  per launch, the ten newest kept, and Settings → About says where. A batch left
  overnight now says why it stopped.
- **The model index points only at this project's Hugging Face repository.**
  The five AnimeText sizes and both CharSpot readers were mirrored from
  ModelScope and their authors' repos, so nothing depends on someone else's
  branch moving.

## 1.54 - one Select… per list, and honest labels

- **"Select…" replaces "Select all" on the project list and in the pages rail.**
  It opens a small dialog with *Select all*, *Deselect all* and a range field
  (10-20, or 3 or 1-3, 7), and a range **adds to what is already ticked**:
  tick pages 1-3 by hand, ask for 10-20, and all six end up ticked. Only
  *Deselect all* clears anything.
- **The three detection-threshold sliders are hidden**, not deleted: AnimeText
  never reads them (each size carries its own score from the model card), so
  under the default detector they only forced the detector to reopen.
  SHOW_DETECTION_THRESHOLDS in SettingsScreen.kt brings them back for the
  layout model, which does read them.
- **Smart fill carries a warning**: a balloon whose inside is tone, art or a
  shading gradient can be read as flat and painted one colour, and a dense box
  over artwork can lose the background behind it.
- **The missing-key message stops naming Gemini**: "No usable <provider> API
  key; translation is skipped."
## 1.53 - the segmentation detector is back

- **Koharu Layout RF-DETR Seg 2XL can be chosen again under Detection.** It was
  the app's only detector until 1.40, a choice in 1.41-1.43, and was deleted in
  1.44, which left AnimeText and its guessed ink mask as the only option. It is
  the only detector that returns **instance masks**, so a fill follows the
  lettering instead of the box: on 11.jpg the two caption boxes keep their
  dotted borders and lose their text, where the ink mask erased the borders as
  well, and a balloon's paper is what the fill samples.
- The ink mask still has its place: it is what an AnimeText box gets, and it is
  still the default detector because it is nine times faster (8 s against 72 s
  per page on the emulator) and finds small print the layout model misses.
- Its weights are the 131 MB layout.tflite already in the model index, so
  choosing it downloads the graph and nothing else.
## 1.52 - the mask keeps the lettering whole

- **A column of text is no longer dropped as if it were a drawn line.** The mask
  builder discarded any component that was long and thin (2.5x its short side,
  40 cells or more) on the theory that only an arrow shaft or a panel rule is
  that shape. A column of vertical lettering is exactly that shape once the
  averaging merges its glyphs: on 11.jpg it dropped two entire columns of a
  balloon and a run of hand lettering, so half of that page came out untouched
  by any inpainter. Drawn lines are still kept out by the page-scale run filter
  that measures what a line actually is.
- Measured on 11.jpg (the balloon, both caption boxes, the tone labels) and on
  18.jpg (a four-column caption, a dense label over tone, the SFX over leaves):
  every area that changed is lettering that now comes out, and the line work,
  frames and tone stay.
- Detection writes the mask, so re-run **Detection** on a page to pick this up.
## 1.51 - the delete button you already have deletes what is ticked

- **No new button.** The delete control in each place has two jobs: nothing
  ticked, it deletes that one entry at once, exactly as before; something
  ticked, it deletes everything ticked and asks first.
- **The confirmation lists what is about to go**, in a box that scrolls when the
  selection is long. Entries read `project / page / translation` (or the source,
  or `Text 3`), `project / page` for pages, and the project names for projects.
- **Projects**: the trash on a project row, with the note that a deleted project
  only comes back from a checkpoint or a backup.
- **Pages**: *Delete page* in a page row's menu becomes *Delete N selected
  pages*; Undo restores the pages and their text.
- **Text boxes**: the trash on a text box row deletes the ticked boxes; the list
  header's trash still deletes every box on the page, and now asks first.

## 1.49 - a box drawn around one text box goes too

- **AnimeText also doubles a text box inside a square balloon**: one box hugging
  the lettering, one on the balloon. The container is dropped and the small box
  is kept — it is what OCR and the ink mask want, and the font floor keeps the
  translation readable.
- **Exactly one, on purpose.** Two or more boxes inside is the union rule's case,
  which keeps the pieces and drops the box around them; asking for both at once
  would have removed the pieces *and* the container and left nothing on the page.
- Measured on 07.jpg: 15 boxes detected, 3 containers and 2 unions dropped, 10
  kept. Each of the three square balloons now carries one box, and the detector
  drops them before OCR and before the mask is built.

## 1.48 — a box that is just two boxes is dropped

- **AnimeText sometimes reports a union box**: `鉛筆` and `くるま` inline, plus a
  third box over both that reads and translates as one line the page does not
  say. The detector now drops it with the rule the layout model already used —
  two smaller boxes at least 90 % inside it that together fill 75 % of it — and
  the two real boxes are kept, so no lettering is lost.
- **`Settings → Pipeline → Remove combined text boxes`** turns it off, on by
  default. On 18.jpg it removed 3 of the 21 boxes.

## 1.47 — apply the minimum size, not a size for everything

- **`Apply font size` is `Apply minimum font size`.** It raises only the fixed
  sizes that sit below `Settings → Fonts → Minimum font size`; boxes on
  auto-fit are already floored when they lay out, and text that is large enough
  is untouched. A single size for every box would have flattened a page that was
  set up on purpose.
- The three buttons wrap to two lines at a readable size instead of shrinking to
  fit one row, and the middle one is dimmed until a minimum is set.
- The `Font size` field that 1.46 added is gone: it was a fixed size for all
  text, which is the thing this replaces.

## 1.46 — a model is picked in a window, and the style applies one field at a time

- **The stage's model is a window now**, like the font picker. Every entry shows
  its name, its size and whether it is downloaded, the selected one is ticked,
  and a downloaded one gets a **delete** button that frees the space and says
  how much it freed.
- **`Apply font`, `Apply font size` and `Apply border width`** replace the single
  apply-to-all action, on one row, each with its own confirmation that names
  exactly what changes. A project whose faces are right no longer has them
  rewritten to fix a size.
- **`Settings → Fonts` gained a font size field** (0 = Auto) for
  *Apply font size* to write: a number fixes every box at that size, Auto puts
  them all back on auto-fit.

## 1.45 — every model says whether it is downloaded, and how big

- The Models list carries each entry's size in its dropdown (`AnimeText YOLO12L
  · 101 MB`) and a line under it — *Downloaded* or *Not downloaded* — that turns
  over as soon as the files land, because it watches `ModelLibrary.revision`. It
  reads the catalogue rather than the banner's state, so it is right for every
  entry, not only the selected one.

## 1.44 — a deleted box stays deleted, and one list per stage

- **Deleting a text box leaves that area alone.** The page mask is built once by
  detection, so it outlived the boxes: ten boxes with two deleted still had all
  ten filled. The fill now drops every mask cell no remaining box claims, which
  is also faster — the 18.jpg page went from nine LaMa tiles to eight.
- **Every weight is a download.** LaMa moved out of the APK to the model repo,
  so the APK is 101 MB instead of 160 and a fresh install fetches only the stages
  it can run. Settings → Pipeline's Download button still does the transfer.
- **Detection lists all five AnimeText sizes**, X to N, each with the score
  threshold its own model card recommends; L stays the default.
- **OCR keeps both CharSpot variants** and drops Hayai.
- **MI-GAN is withdrawn.** It is a photo inpainter: on blank paper it filled a
  hole with a saturated object instead of more paper. AOT-GAN never shipped for
  the same reason, plus a zip with a separate 58 MB weight file.

## 1.43 — a LaMa-only fill is the model's job again

- **The mask is the model's again when the smart fill is off.** A box whose
  lettering could not be separated was masked as its whole rectangle so the
  paper pass could paint it; with the smart fill off that handed LaMa a solid
  block to invent, which is what made a LaMa-only page look mushy. The
  rectangle is now used only when the smart fill will actually paint the box,
  so a LaMa-only pass gets the model's own glyph mask back.
- **The drawn-line filter only protects long rules.** It cleared any dark run 24
  pixels long, which is also the length of a kanji stroke, so it punched strokes
  out of the mask and left lettering behind. It now needs a 64 px run: a panel
  rule or a frame border still qualifies, a glyph stroke does not.

## 1.42 — choose the inpainter, and the download moves to Settings

- **Inpainting is selectable.** LaMa stays the default; **MI-GAN 512** (28 MB) is
  the other choice, and it is about **five times faster** — the whole page's
  neural work took 8.6 s against LaMa's 46 s. On a dense box it keeps the frame
  line and the screentone around it where LaMa flattens both; on a large hole it
  can invent content instead of leaving paper, which its note says and why it is
  not the default.
- **AOT-GAN was tried and is not offered.** Qualcomm ships it as a zip holding a
  0.6 MB graph plus a 58 MB external weight file, and the released checkpoint is
  CelebAHQ; through the same page and mask it produced colour-fringed smears and
  lost the screentone — worse than both other models by eye.
- **The project list's banner no longer downloads.** Its button reads *Choose
  models* and opens Settings → Pipeline, which is now the tab Settings opens on;
  the Pipeline tab has the Download button, with the size of what the selection
  is missing and the progress of a transfer. A run still fetches what it needs
  by itself.
- **A paper fill no longer steals a gradient.** The dense-box fill requires the
  box to hold a quarter of dark pixels — a smooth ramp has none, so it keeps the
  plane fit it had before. The gradient instrumented test is what caught it.

## 1.41 — pick the model, and a label over two backgrounds is read

- **Detection and OCR are selectable.** *Settings → Pipeline → Models* offers a
  model per stage, with a line saying what it finds and what it does not, and
  the licence its weights carry. Only the files of the model you pick are
  counted as missing, so switching to a smaller reader downloads only that.
  Three newcomers: **AnimeText YOLO12L** for detection and **Manga OCR
  CharSpot** in two sizes for OCR.
- **AnimeText YOLO12L** finds text blocks only — no bubbles, panels, sound
  effects or instance masks — and reads small or slanted print the layout model
  misses. Fills follow the lettering inside each box; a balloon is framed as a
  plain box. Its weights are GPL-3.0.
- **Manga OCR CharSpot** spots every character, classifies it and returns a
  learned reading order, with no decoder: one crop is one pass. Nano is under
  7 MB and a seventh of the size of the 42 MB small model. Japanese only, and
  CC BY-NC-SA 4.0. Both new models are downloaded on request and never bundled.
- **A drawn line is never painted out.** The mask is closed before it is filled,
  which can bridge lettering into a panel border or an inset frame the text
  touches, and the fill then erased that segment. Cells that are part of a thin
  dark run are now cleared from the mask, measured at page resolution, so a
  frame survives a label sitting on it.
- **A dense text box is masked as a box and painted with its paper.** A box
  whose lettering covers most of it has no background left to sample: the ring
  sees two backgrounds, the interior sees the ink, and the model given a
  mostly-masked patch invents mush — which is what smeared the inset label on
  the test page. Such a box now masks its whole rectangle (the thin-line pass
  still keeps a border it sits on) and the fill takes the brightest third of the
  box, using it when it is one flat colour — white paper, on a manga page. A box
  over dark artwork finds its own lettering there instead, the sample is not
  flat, and it keeps its route to the model.
- **The ink test makes a second attempt** with a per-cell paper estimate before
  giving up on a box. Measured on the same label it moved 70.9 % to 70.7 %, so
  it is a second chance, not the fix — the paper fill above is.
- **The rotated path agrees with the upright one** on what a drawn line is.
- Detection logs how a box's mask was decided, so a mis-fill can be traced
  without guessing.

## 1.39 — a stricter flat-fill, and the arrow stays

- **Flatness is judged by outliers, not by a deviation.** The per-channel median
  and its MAD, the 90th percentile and the share of pixels far from the median
  now decide whether a sample is paper, a smooth gradient or a screentone; a
  balloon tolerates 3 % outliers and a text box 1 %. A sparse tone whose dots
  are under a tenth of the sample no longer reads as flat paper.
- **An arrow beside lettering is no longer masked.** A long, thin component is
  a drawn line, and the ratio that decides was measured on the page: 2.5 keeps
  the glyphs and drops the shaft.
- **A dense box uses its lettering mask** instead of the model's block, so the
  dotted tone around 踏む keeps its texture.

## 1.38 — the hold ring fills on both end buttons

- The ring for the hold-to-jump page arrows now fills on whichever end button is
  held, instead of only on the one pressed.

## 1.37 — the hold ring appears only while it is held

- An idle end button shows just its arrow again. The progress ring used to sit
  there permanently, which read as a control that had already been used.

## 1.36 — one download indicator, and a transfer that resumes

- **One progress bar per download.** The project page's banner is the
  "these files are missing" notice; it hides while a transfer runs, because the
  activity strip is the progress UI, and comes back when the transfer stops if
  anything is still missing. Two bars for one download read as two downloads.
- **The banner's count is refreshed after a transfer.** The layout graph can
  finish while the OCR graph fails; the banner now shows the files that are
  actually left instead of the number it had at launch.
- **The model catalog matches what Hugging Face serves.** The OCR prefill is
  112,231,104 bytes and the decode 87,780,429; the old catalog still listed
  137,923,271 and 87,761,567, so every attempt downloaded the served bytes,
  failed the size check and deleted them — the repeated mid-transfer failures.
  The total is 337 MB.
- **A download resumes.** A failed or cancelled transfer keeps its `.part`, and
  the next attempt asks only for the missing bytes with `Range`. A clean end of
  stream that is short is another attempt, not a success — that is how the CDN
  ends the prefill graph.
- **Two writers cannot race.** A cancelled download's IO thread is still writing
  for a moment; a second "Download now" is refused until it has stopped, so the
  part cannot be interleaved and corrupted.

## 1.35 — a whole chapter, and a frame that holds the text

- **A round balloon frames the largest rectangle inside its outline**, not its
  bounding box. A circle's corners are outside the bubble, and text fitted to
  the box ran over the rim ("Ah!" was drawn past the right edge of its balloon
  on aoi 3 page 2). Rectangular balloons are unchanged.
- **A thick outline no longer spills past the frame.** The layout frame is
  inset by the layer's outline width plus 2 % of its short side; the forced 4 px
  border is drawn 8 px wide, and a fit that ended at the frame line put the last
  line's outline outside its box.
- **Translation is sent in 30-segment chunks.** A 33-page chapter is ~196
  segments, and one request for all of them ran past the provider's read
  timeout without an answer. Each chunk reports *Sending (i/n)*,
  *Translating (i/n)* and *Applied x/y*; the read timeout is 180 s, and a short
  answer still fails its chunk with both counts.
- **A failed run says why in the log**, not only in a banner that fades.

## 1.34 — the fill paints the lettering, not the box

- **Every text box is masked from its ink**, balloon or not; the model's coarse
  132-cell text block is only the fallback when the ink cannot be separated
  from a busy background. The block used to swallow whatever shared the box —
  on `18.jpg` the arrow under 踏む was painted white.
- **No fill paints a rectangle.** Balloon, flat-box and tier fills all paint the
  lettering mask only, so tone, artwork and drawn lines beside the text stay;
  the balloon clip and its 2 px edge still hold.
- **The long-thin ink filter is 3.5:1**, so the 43×162 px arrow under 踏む is
  kept out of the mask while a two-glyph block (1.9) stays in.
- **Go to page fits after the dialog's keyboard has closed.** The fit used to be
  measured against the keyboard-short canvas and put a 1125×1600 page at 62 %
  instead of the 96 % width fit; choosing the page already on screen goes
  through the same deferred fit.

## 1.33 — diagonal text, a better loupe, and a real save path

- **The union box is gone for good.** The rule that drops a box which is just
  two smaller ones together accepts a piece 90 % inside instead of 95 %; on
  `18.jpg` detection went from 16 boxes to the 15 real ones.
- **Diagonal text is read.** Two extra whole-page passes (page turned ±30°) find
  turned text, map the boxes back with their angle, undo the turn for OCR, mask
  their ink and lay the translation out in the largest upright frame that fits.
  A turned hit must score 0.4, because a second look at every page also sees a
  little art.
- **The brush loupe is one disc centred on the finger** at 2.5×, with the loupe
  ring and the brush's true size over it, instead of the disc floating above the
  finger.
- **First and last page show a faint track ring all the time**, so the 2-second
  hold is visible; the ring fills while held.
- **Go to page fits the page**, while next/previous keep the zoom; the font-size
  field shows one decimal, so 24.5 steps to 26.5.
- **A run no longer saves a whole stale project copy.** Only the page a stage
  produced is written over the scene on disk, so a translation typed in another
  page during a run survives; imports are refused while work is running.
- **A translation is applied only whole.** If the provider returns a different
  number of strings than were sent, the batch fails with both counts instead of
  putting the source text into the translation.
- **Settings draws over the editor**, so an open text card, its draft and the
  zoom survive a trip to Settings.
- **Robustness and cost:** create/delete/rename/list/save failures become a
  banner instead of a crash; the processing service start is guarded; the
  export folder's grant is released on reset; the metered prompt joins a banner
  download; a settings change writes only the keys that changed; the
  instructions file is written once typing pauses; the ink mask drops long thin
  drawn lines.

## 1.32 — the editing round

- **Cleanup opacity only while cleaning.** The overlay is drawn at the chosen
  transparency with the eraser or the remove brush in hand; every other tool
  shows the page at full strength, like an export.
- **A loupe for every brush.** Brush, eraser and remove show the eyedropper's
  magnified disc; its ring is drawn black-under-white so it reads on paper and
  on black tone alike.
- **A rotated box resizes from the corner opposite the grip**, which stays still
  on screen instead of sliding away under the finger.
- **Smart fill stays inside its balloon and follows rotation.** A whole-box fill
  is clipped to the balloon outline, a box outside one repaints only its
  lettering, and a tilted box is masked and filled along its own angle.
- **A box that is the union of two close sentences is dropped.**
- **A tapped text box is 2:1**, not a square, so it no longer starts too large.
- **First/last page need a 2-second hold** with a ring filling, so a thumb
  aiming for *next* cannot throw the chapter to its end.
- **The selected box wins a press** over an unselected frame stacked on it, and
  tapping another box while an editor is open hands the editor over.

## 1.31 — stop really stops, and the way out is pinned

- **Close Lemon MTL is pinned** above the navigation bar instead of scrolling at
  the end of a long project list.
- **Stop cuts what it can.** Detection skips passes that have not begun, OCR and
  inpainting do not start after a stop, and a stopped run reports nothing more;
  a native call already running still finishes.
- **A finished run's notification cannot come back.** A late progress callback
  used to start the service again and repost "Detecting … (7/7)" forever.
- **The paused half of the run bar reads Resume**, a run queued behind another
  reads Queued, and a Pause pressed while queued is kept.
- **One operation at a time, app-wide:** a page job or export refuses while any
  project's run holds the models, and a run cannot take another job's service
  down with it.
- **Wording audit:** stages are *selected*, pages and projects are *ticked*,
  counts read "2 pages", delete confirmations are red, and the page-image switch
  is Gemini-only.

## 1.30 — a run's pages, and the activity strip

- **The cleanup slider fills the brush strip**, behind a divider after the size,
  with its percentage at the end.
- **Every stage can be unticked** — the last one was being held ticked. With
  none ticked the Run controls dim and the sheet says so.
- **A run only visits the pages in its plan.** A *Current page* run used to work
  through the whole project while the strip counted one page, so the bar hit
  100 % on the first page and stayed there.
- **The strip's Stop works everywhere it appears:** page jobs, exports and the
  model download stop at once; a run asks first; an import or font download has
  nothing to cancel, so it shows no Stop.
- **A run restored after an app kill shows as Paused** in the strip, and Resume
  reuses that line.
- **Every job settles its strip entry in a `finally`**, so a cancelled job
  cannot leave a Running line behind.

## 1.29 — stop asks first, cleanup opacity, a smaller edit zoom

- **Stop asks first**: "Stop processing?" with Cancel / Stop, because stopping
  loses the run's place. Pause never asks.
- **The Run button dims when no stage is selected** — on the canvas and on the
  project list.
- **Cleanup opacity** (default 80 %) controls how strongly the cleanup layer is
  drawn while cleaning; exports keep full strength.
- **The inline editor zooms at most to 250 %**; a small box no longer fills the
  screen when it opens.

## 1.28 — only Stop stops

- **Close project no longer warns**: leaving keeps its run, so the drawer and
  Back return to the list immediately. Only Stop ends a run.
- **Closing the app pauses**: the run log stays, and the next launch lists the
  project as Paused.
- **Runs queue.** Opening another project does not disturb a run; starting a run
  there pauses the running one and resumes it when it finishes.
- **The project page's buttons are two rows of two**, because four in a row
  cropped the labels.
- **Resuming marks the run Running immediately**, instead of showing Paused
  until the next page boundary.

## 1.27 — pause, resume, and running from the project list

- **Pause.** The run control is twice as wide and reads Run, then
  *Stop | Pause*, then *Stop | Resume*. A pause lands at the next page boundary,
  so no native inference is cut in half.
- **Runs live on outside a project**: the list shows them in the strip and the
  row reads Running / Paused. Any number may stay paused; one runs at a time.
- **The run log.** Every finished page is written to `Lemon MTL/runs.json`; if
  Android kills the app, the next launch offers Resume from the first unfinished
  page.
- **Run from the project list**: the selected stages run on every ticked
  project, one after another.
- **The Border switch moved** to the page bar, opposite the hide eye.

## 1.26 — the model download survives the project

- A model download started from the banner keeps running when a project opens
  or closes, with its entry in the editor's strip and its notification; the
  banner returns with live progress.
- A run started while that download is active waits for it instead of starting a
  second transfer.
- **Disabled buttons show their icon**: the icon used the primary foreground,
  which is white in light palettes, and vanished on the muted fill.

## 1.25 — the edited box stays adjustable

- While a text box's inline editor is open, touching **that box** drags, resizes,
  turns, reselects or long-presses it; only a tap elsewhere, Done or Back commits
  and closes. A second tap on the box no longer restarts the editor and takes a
  fresh viewport snapshot.

## 1.24 — audit before release

- The page image is decoded only for Gemini; the chat clients ignore it, so
  translating elsewhere no longer allocates a full-page bitmap for nothing.
- Importing a translation sheet reports *Applied N translation(s)*, not
  *Imported*.
- One JSON parser for provider answers, and the credential test uses a fake key
  instead of a prefix of a real one.

## 1.23 — a pasted key with a line break no longer breaks the request

- A key copied from a console can carry a `\r`; the single-line field kept it and
  the HTTP client refused the request with *Unexpected char 0x0d in header
  value*. Keys are cleaned when saved, read back and used, and the base URL gets
  the same treatment.
- A key that is itself truncated still fails with 401 — cleaning only rejoins a
  key a line break split.

## 1.22 — OpenCode Go

- New provider: **OpenCode Go**, whose gateway requires an `x-opencode-session`
  header. Every request carries a stable per-install session id and a
  `LemonMTL/<version>` user agent when the endpoint is on `opencode.ai`.
- The default model is the free **Hy4 flash Free**; the model refresh lists the
  rest, including `deepseek-v4.1-flash`.
- The chat read timeout is 90 s instead of 20 s, because a reasoning model
  answers only after it has finished thinking.

## 1.21 — translation says what it is doing

- The strip names the translation phases: *Sending to <provider>*,
  *Translating N pages* and *Applying translations*.
- Importing a translation sheet says *Applying translations*, which is the only
  work it does.

## 1.20 — Ocean by default, and a bar that only moves forward

- **Ocean is the default palette** for a new install; an install that saved a
  palette keeps it.
- **Progress is weighted across stages and pages**: each selected stage gets an
  equal share of its page and the batched translation keeps the last 12 %, so a
  detection → OCR → inpainting run moves 0 → 33 → 66 → 100 instead of reaching
  100 % at the end of detection.
- OCR progress cannot slip backwards when a batch fails and the crops are read
  again one at a time.
- A sound-effect layer reads **Sound effect** in the layer list.

## 1.19 — inpainting reports, and the bar never sits still

- **Inpainting reports its phases**: the mask build, the flat fills, each tier
  component, the speck pass, then each LaMa tile.
- **The strip creeps forward** between real updates (0.15–0.5 % every
  110–260 ms, never more than 8 points ahead and never past 97 %), so a long
  native call does not look like a hung app. The notification keeps the real
  numbers.

## 1.18 — a loading phase for detection

- Opening the TFLite interpreters is now a **Loading model (n/total)** phase
  taking the first tenth of the Detection bar, instead of the bar sitting at 0 %
  for several seconds.

## 1.17 — detection and OCR report while they run

- **Detection** reports each of its seven passes, so the bar moves in steps
  instead of jumping from 0 % to 100 % after ~20 s.
- **OCR** reports crops finished, and inside a batch follows the token loop.

## 1.16 — the sheet scroll no longer stretches

- The Properties, Processing and Export sheets scroll **without the stretch
  overscroll**. On Android 12+ a swipe past the end stretched and sprang back
  while the sheet stayed put; that only happened when the content was
  scrollable, which is why a selected text box made it appear.

## 1.15 — sheet titles back in the scroll, and a tinted surround

- The Properties and Processing titles went **back inside the scroll**: a fixed
  title row made an up-swipe that started on the title drag the sheet instead.
- In light mode the canvas is a **15 % wash of the palette's primary** over
  white, so a white page has a visible edge and the surround belongs to the
  theme. Dark mode keeps black.

## 1.14 — the audit pass

- **Detection tiles are tiles**: the top-left tile no longer counts as the
  whole-page pass, so its clipped panels and balloons cannot survive beside the
  real ones.
- **A failed run keeps the page**: detection and OCR write their result only
  after they have it, so a failure leaves the previous boxes, text, overlay and
  mask in place. A successful detection still drops the old cleanup overlay.
- **LaMa tiles stay inside a panel**, so a fill never reads the next panel in as
  context.
- **Sound effects round-trip**: a drawn box can be marked *Sound effect* and
  leaves as koharu's `sfx`; other free boxes leave as `text`.
- Code housekeeping: the OCR token rule moved to `OcrText` with a JVM test, and
  the ring fit allocates no array per pixel.

## 1.13 — Properties uses the Processing sheet's backend

- The Properties sheet is capped at **72 % of the window**, the Processing
  sheet's cap; at 80 % the layer list often fit without scrolling and an
  up-swipe bounced the sheet instead of scrolling.
- Both sheets are the same scroll: up scrolls, down at the top closes, and the
  X, the scrim and Back close too.

## 1.12 — Properties swipes down to close again

- The scroll, not disabling the sheet gesture, is what removed the bounce, so
  **swipe down closes Properties** again; an up-swipe leaves it in place.

## 1.11 — the first OCR token, custom boxes, the Properties sheet

- **OCR no longer loses the first one or two characters of a line.** The Hayai
  prefill's logits are the first text token and the first decode step returns the
  second; both paths used to append only the decode output.
- **A custom text box keeps its own frame** even inside a balloon; *Fit to
  balloon* hands it back to the bubble.
- The Properties sheet became a scroll, which fixed the full-height bounce.

## 1.10.2 — detection in parallel

- **The seven 528 passes run on independent interpreters**, two to four at once,
  capped by free memory: four 131 MB models killed a 2 GB device, so the pool
  falls back to three or two.
- On a 6-core/4 GB emulator detection went from **45 s to 17.5 s** with the same
  boxes, because every pass still runs on the same graph. A 4-core device keeps
  two runners.
- The passes cannot be batched: XNNPACK refuses a batch above one on this graph.

## 1.9 — koharu 0.102's fill tiers, Telea, and batched OCR

- **Inpainting takes 0.102's tiers**: a ring around each remaining component
  must be one colour, a flat paper, or fit a plane that **Telea** rebuilds; a
  line, art or screentone is retried per connected piece, and only what is still
  art reaches LaMa.
- `ai/Telea.kt` is a port of OpenCV's fast marching, with its licence and tests.
- **LaMa tiles merge**: nearby leftover components share one 512 crop, so three
  tone balloons cost one pass.
- **OCR batches up to eight crops** through one prefill and token loop when
  their patch grids are alike, with a fallback to one at a time.

## 1.8 — smart flat-fill

- **Inpainting no longer sends every text box through LaMa.** A balloon whose
  interior is one colour is filled from that colour; a box on a plain background
  is filled from the ring around it. The flatness test is a median plus its MAD
  and a 90th-percentile check, so a missed stroke does not disqualify a white
  balloon while screentone dots still go to the model.
- On two pages of *Isekai Baby 10 raw* this took the LaMa work from **12 regions
  / 98 s to 0 regions / under 1 s** on the emulator, with the outlines and tone
  intact.
- The switch is *Settings → Thresholds → Inpainting → Smart flat-fill* (on by
  default).

## 1.7 — the tokenizer ships in the APK

- The Hayai repo's `tokenizer.json` answers `EntryNotFound` even with
  `?download=true`, so the tokenizer and position table (2 MB) ship in the APK
  again; only the two ONNX graphs download, and a downloaded file wins when one
  exists.
- Download URLs carry `?download=true`, which the Hub needs for non-LFS files,
  and a failed transfer is logged instead of failing silently.

## 1.6 — the fast ONNX OCR

- The 577 MB TFLite OCR pair is replaced by **Hayai v2.7 INT4 prefill + INT8
  decode ONNX** (228 MB), measured at about **1 s per text box** on the
  emulator.
- The model index may name its own Hugging Face repo (Hayai from
  `JustANormalTinkerer`, detection from `finnuen`), and a tool validates it.
- The 1.5 selectable-model and hardware-acceleration experiment was reverted;
  detection and the bundled LaMa inpainter are the 1.4 paths again.

## 1.5 — selectable models and per-stage acceleration (reverted)

An experiment, never part of the released line: a catalogue of model variants
with per-stage selection, ONNX engines at several quantisations, a LiteRT GPU
delegate and NNAPI/XNNPACK/CPU routing, and an APK without bundled weights. It
was reverted in 1.6 — the 1152 detector ran out of memory on small devices and
the selection was removed on request — and 1.6 kept only its OCR models. The
version number went back to 1.4 with the revert, and the line continued at 1.6.

## 1.4 — font picker order

- The font list sorts **favourites, then imported faces, then the Hugging Face
  library**, A–Z inside each group.

## 1.3 — the library is back in the picker

- The picker searches all **1,019 Hugging Face faces** plus the imported ones
  again, favourites first and with no list cap — 1.2 had left only the imported
  faces in it.
- *Settings → Fonts* keeps only the custom-font card, moved to the bottom of the
  tab.

## 1.2 — custom-font UI, and settings that commit on release

- The font pickers and *Settings → Fonts* list the user's **imported** faces with
  a star; favourites sort first.
- The **Instructions profiles** button moved above Save/New and shows the active
  profile's name.
- **Sliders write their setting on release**, not while the finger is down, so a
  drag is a draft and the tap that ends it is the change.

## 1.1 — the project list takes a batch

- **Batch import and export.** The project list has a tick per project, Select
  all, an Import that stays on the list when several files are picked, and an
  Export that writes every ticked project in full.
- **A returned translation sheet is applied from the list**: a `.csv` named
  `<project>_translated.csv` fills the matching project without opening it, and
  its `#` guidance rows become the active instructions profile.
- **Instructions are files, one per profile**, in
  `Lemon MTL/Instructions/<profile>.txt`, with rename, delete and New profile;
  the old single `Instructions.txt` moves to `Default.txt`.
- **A text box moves only once it is selected**, so panning across lettering no
  longer drags it; resizing keeps the inline editor open.
- The inline editor's zoom is capped at 80 % of the canvas height, the font
  picker no longer stops at 80 entries, and the CSV prompt names
  `<project>_translated.csv`.
