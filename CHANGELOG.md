# What is new since 1.0

The end result, not the road that got there: anything that was added
and later removed is simply not here. The commit history has the detail.

## Highlights

- **Auto-fit to bubble** - a balloon model of its own runs after detection, and
  the translated text is fitted once to 50-150 % of the balloon. At the default
  90 % with the comic text bubble detector, a chapter needs far less box-by-box
  resizing after the run. The minimum font size still wins, and a fitted box is
  cropped to its text like any other when deselected. A curved outline, a long
  word or a merged pair can still leave some space, but most balloons are
  handled.
- **About 5-10 seconds a page** - the default stages (AnimeText YOLO12N, the
  comic bubble detector, the detector's own mask, CharSpot nano, Hayai Inpaint
  Nano) finish a page in five to ten seconds on a phone, where the earlier
  pipeline could spend two minutes on one page and leave you watching it.
- **A dozen chapters in one run** - tick any number of projects and run the same
  stages on all of them, in order and in the background: start it, lock the
  phone, go to sleep.
- **The run sheet's chapter choices belong to the chapter** - the stage ticks,
  the scope, the source and target language and the guidance are saved with the
  project; the stage models and provider are app-wide. A run in one chapter no
  longer changes the next chapter's ticks, scope or languages.
- **A failed run resumes instead of starting over** - a process kill or a
  translation that dies leaves the project as a paused run with the stage and
  page it reached. Resume sends only the pages whose stage is still missing, so
  the chapter does not pay twice for the work it already finished.
- **On-device translation in About** - About → Translation service now points to
  Helldez/BigMoeOnEdge (serve on network → Local endpoint) and
  fumetodev/Hy-MT2-1.8B-JP-Manga-Finetune-v2-GGUF.

## Pipeline

- **Detection is a choice** - AnimeText YOLO12 in five sizes, N by default, or
  the koharu layout model that also finds balloons, panels and sound effects.
- **Thresholds are set where they belong** - each AnimeText size uses the score
  its model card recommends; the layout model gets three sliders under
  Detection, live when it is picked and hidden when it is not.
- **Mask dilation** - a slider under Masking grows the hole the inpainter
  fills, 0 to 12 page pixels. It is applied when the page is filled, not
  written into the stored mask, so filling a page twice does not compound it.
  The masking drop-up in the run sheet carries the same slider with a *one run*
  checkbox: checked, the value applies to the next successful run, then the box
  unchecks and the slider returns to the global setting.
- **Hayai OCR is back** - the v2.7 INT4 prefill + INT8 decode reader is
  selectable again at 191 MB, about a second a text box: it batches boxes
  whose crops are alike and decodes with its own tokenizer. It reads Korean as
  well as Japanese, so it is the reader for a Korean chapter; both graphs are
  mirrored in `finnuen/lemon-mtl-models`, so every weight comes from one place.
- **Masking is its own stage** - detection always builds the detector's own
  mask; the run sheet's stage 2 rebuilds it with the comic text mask, which
  marks just the letters at about a second a box, or keeps the detector's
  when that is the choice. It runs on boxes already found, so a mask can be
  changed without detecting again; the stages run detection, masking,
  inpainting, OCR, translation, and the bar is weighted by how long each takes.
- **A single text box can be re-masked and refilled alone** - with a box
  selected and *Masking* ticked, the chosen masker reads just those boxes and
  stamps the answer into the page mask inside their rectangles only, so a
  neighbouring balloon keeps the mask it had. The fill then reads that mask
  instead of the box's ink.
- **Every model stage picks its model where it runs** - the run sheet's
  `[▼ | Run]` split lists the models already downloaded for that stage (the
  current one too), and picking one writes the app's Settings: the sheet and
  Settings → Pipeline are the same choice (1.210).
- **Model lists open upward** - a stage's arrow lists its downloaded models
  above the row; Masking used to be the one that opened downward.
- **A model list shows sizes** - the `[▼ | Run]` drop-up is right-aligned to
  its arrow, every downloaded model carries its size beside the name with a
  tick on the current one, and a darker panel keeps it distinct from the run
  sheet. The panel is as wide as its longest name plus its size needs (at
  least 240 dp, inside the window), so a name is not cut off.
- **The bubble detector is picked with detection** - detection's drop-up has a
  dimmed *Detector* label above its models, then a divider and a dimmed *Bubble
  detector* label above *From the detector* and the downloaded bubble models,
  each with its size and a tick. It writes the same setting as Settings →
  Pipeline, and every row keeps the same height.
- **Deleting one PaddleOCR tier keeps the shared dictionary** - the small and
  medium readers share `paddle_v6_dict_18708.json`; deleting either leaves the
  dictionary for the other, and the last installed tier removes it.
- **Download all models** - one button under Settings → Pipeline → Downloads
  fetches every size of every stage, with the remaining size on the label.
- **The download button says what is there** - when the selected models are
  installed the button stays, dimmed, reading *Selected model is downloaded*
  instead of disappearing; *All models are downloaded* does the same for the
  full catalogue.
- **Settings' Download fetches the models it lists** - the Pipeline tab counts
  and downloads the models its own pickers name, even with a chapter open
  behind it.
- **The mask follows the lettering** - a caption's dotted frame, a drawn arrow
  and the paper inside a balloon stay, and a page without a mask is rebuilt from
  its boxes instead of painted over.
- **A fresh install starts small and cool** - the defaults are AnimeText YOLO12N,
  the comic text bubble detector, the detector's own mask, CharSpot nano and
  Threading at one core: a 37 MB download and the quietest first run. The About
  tab's *Processing* card says which way to turn each knob when a page comes
  out wrong or a run needs more speed, and that Android slows a background
  app: a floating window or split screen can keep the run at full speed because
  the app stays visible.
- **About reads in the order it is needed** - updates and the processing tips
  first, then the translation service and the workflow, project storage,
  privacy, and the logs last.
- **OCR is a choice** - Manga OCR CharSpot spots characters with a learned
  reading order (42 MB, or 7 MB for the nano that a fresh install runs;
  Japanese only), or PaddleOCR PP-OCRv6 finds and reads lines in two sizes,
  small and medium: Chinese, Japanese, English and 46 Latin-script languages.
  Its 6 MB tier is not offered: it has no kana at all.
- **The provider and the models are one app-wide choice** - the
  service and its model are picked in the run sheet or in Settings → Provider,
  and the four stage models are shared the same way (1.210); the stage ticks
  are the chapter's own on this phone (1.212). The sheet lists only services
  that have a key (a custom endpoint with a base URL counts), so what it offers
  is what can run.
- **The run sheet calls the service Provider** - the row that picks it is
  labelled *Provider*, like *Settings → Provider*, instead of *Translator*.
- **A provider with no model skips translation** - a custom or local endpoint
  with no model chosen used to fail on every page; the run drops translation
  and says why, the way a missing API key does, and names the fix when
  translation was the only stage.
- **Any number of custom endpoints** - created from the provider window's
  *+ Custom endpoint*, each with its own base URL, key, model and favourites,
  and each renameable and deletable; the list is favourites first, then the
  services, then yours. A model can be typed in the model window when the
  endpoint does not list one.
- **Local endpoints, streamed** - *+ Local endpoint* is a custom endpoint for a
  model on the phone or the LAN: no key needed, the answer streams in as it is
  written and the run strip counts the characters received, there is no total
  timeout (ten minutes between bytes is the only limit), a timeout is not
  retried, and Stop cancels the request.
- **Ten translation providers, plus your own** - Gemini, OpenAI, DeepSeek,
  OpenRouter, Groq, Mistral, xAI, Together, OpenCode Go and DeepL, each with its
  own key, model and favourites; *+ Custom endpoint* adds any OpenAI-compatible
  service, including one on your LAN.
- **Translation is one page per request** - each page's segments go out
  together and its answer is written back before the next page starts, so a
  slow or dropped call costs that page and no more; the .csv export is the
  way to hand a whole project over in one go.
- **A model's echoed segment number is dropped** - some models answer
  `5: Everyone was worried.` instead of the text alone; the number and its
  colon are removed, while a real time or score (`5:30`, `2:1`) is kept.
- **Inpainting is the model's job** - every masked pixel goes to LaMa Manga or
  Hayai Inpaint Nano; nothing in between touches the page.
- **Stages run alone or together** - a run walks one page at a time through
  detection, masking, inpainting, OCR and translation, so a chapter finishes
  page by page and a stop leaves the earlier pages whole; each stage has its
  own Run too.

## Editor

- **Auto-fit typesetting** - the translation is wrapped and sized to the
  balloon, with font, colour, outline, alignment and writing direction per layer.
- **Rotation and diagonal text** - a box turns freely and snaps within 6° of
  0/90/180/270; two turned detection passes find slanted captions. Turning a
  box changes only the angle: the font size and the line breaks are exactly
  what they were at 0°, and the box keeps its footprint.
- **Vertical CJK, rotated Latin** - upright columns for Japanese, a transposed
  frame for Latin in a vertical box.
- **Brush, eraser and remove** - a loupe above the finger shows the brush at
  magnification; only the release paints. The loupe sits below the finger when
  there is no room above it.
- **The brush loupe keeps one size** - the glass no longer grows with the brush:
  it stays a standard disc, the brush is always a quarter of it, and the
  magnification follows the brush instead (a 160 px brush is shown below 100 %,
  a 16 px one enlarged). The brush ring sits where the brush really is even at a
  page edge, instead of staying fixed in the middle while the artwork shifts.
- **The brush paints from the first pixel** - every move adds a dab; the old
  radius-sized step left a short drag doing nothing until the finger had gone
  far enough. The gesture detector no longer restarts when the tool changes, so
  the first touch after picking a brush is not lost either.
- **Edge swipes leave painting tools alone** - the left and right edge strips
  open the drawer and Properties only with Select or Text, so a brush stroke
  near the margin cannot open a sidebar.
- **Font size, and the box follows it** - the size control stores an actual
  whole-point size; changing it scales the box to fit the lettering without
  re-wrapping the text, so a larger value no longer overflows the frame and a
  smaller one no longer needs a grip drag. With several boxes selected, +4 steps
  each from its own size (20 -> 24, 24 -> 28); a typed decimal is rounded up.
  Dragging a box grip still resizes the font and snaps the fitted size to a
  whole point, so the number field stops showing decimals after a resize.
  Focusing the size field also brings the selected box above the keyboard.
  0 returns to auto-fit; a legacy decimal size is kept until the box is resized.
- **Text fields start at the end** - a rename dialog, the inline editor or a
  settings field that takes focus puts the caret after the last character
  instead of before the first, so typing continues the name rather than
  reversing it. A tap still places the caret, and an edit in the middle keeps
  its place.
- **A box is cut to its text when it is left** - deselecting it, closing the
  editor after typing a translation, or the end of a translation run trims the
  frame to the lettering the renderer drew, at the size on screen: the text does
  not move, change size or wrap again. The alignment edge and the block centre
  stay put, so only the empty space goes; a balloon's roomy frame becomes the
  text's own box, which then follows the text. In a run that also inpaints, the
  crop waits for the fill, because the fill reads the roomy frame to build its
  mask. An imported koharu block fixed with `fit = none` keeps its size and only
  loses the frame; a turned box that is not a centred horizontal block and a
  blank box are left alone, and one undo brings the old frame back. A tall
  narrow box crops too: the frame gets exactly the room auto-fit needs to keep
  the drawn size, so a two-line translation in a thin vertical balloon no longer
  keeps its empty space above and below the text.
- **A cropped box keeps the frame its mask was built from** - a later
  inpaint-only run still erases the source lettering outside the crop, because
  the layer remembers the box the mask was made for; deleting the box still
  drops its area, and a scene from before 1.226 falls back to the current box.
- **Long words hyphenate instead of shrinking the text** - when the text does
  not fit at all, a long word is split with a hyphen and the box keeps its size;
  a box whose text fits looks exactly as before.
- **The dashed borders are easy to see** - the dashed-square toggle at the right
  of the page bar draws a 2 dp outline with longer dashes, measured in dp, so the
  box edges stay readable over screentone and in dark mode.
- **The font follows the box while it is dragged** - resizing with a corner grip
  re-fits the text on every frame, not only when the finger lifts.
- **A box the translation pushed past the page stays there** - the page edge no
  longer clamps a box: growing for a longer translation or the minimum font size
  can leave it over the margin, and resizing it afterwards does not snap it back
  inside the artwork.
- **A rotated box keeps its footprint, and its type** - turning a box no
  longer grows it or re-wraps its text: the text is laid out in the box's own
  unrotated frame at the size it already had, then turned with the frame.
- **A second tap on a paint tool returns to Select** - tap the eraser to paint,
  tap it again to put Select back; Select itself stays Select.
- **Leaving a project puts the toolbar back on Select** - a brush picked for one
  page is not in hand in the next project.
- **Long press says Unselect for a selected box** - and takes it out of the
  selection; an unselected box still offers Select and joins the selection. The
  menu opens just clear of the finger, so lifting after the hold no longer fires
  its first action.
- **Finished messages sit above the page controls** - the completion banner is
  lifted over the page bar and tool row instead of covering them.
- **About names the install** - version and build, Android version and device,
  the four pipeline models, the provider and model, and the storage folder
  with the free space beside them.
- **Double tap to edit** - tap selects, double tap opens the editor, and a tap on
  another box hands the editor over.
- **Tap the source text to copy it** - while the inline editor is open, the
  header reads *Source text:* and tapping the source line copies it. The
  translation field stays editable, and Android's own “Copied” is the
  confirmation.
- **Undo that covers selections and fills** - replaced overlays are kept by name,
  so a single undo restores the page.
- **Cleanup opacity from the eye** - hold the page bar's eye and a slider floats
  over the bottom of the canvas; it has a level of its own, so judging a fill
  and inspecting the page do not move each other. It writes while you drag, and
  an export keeps the real colours. A tap closes the row, and with it closed a
  tap still hides and shows the page. The eraser and the inpaint brush carry the
  *Mask* slider beside the brush size instead, and the eye's row is not offered
  with those two in hand.
- **The mask is a visible layer** - *Properties* lists a *Mask* row with an eye:
  it draws the mask as a red wash over the page, so even a masking-only run
  shows what it changed. An export never includes it.
- **A translation that dies no longer costs the chapter** - a page whose
  request fails on the network is retried twice, and the pages that landed are
  saved; a run that still fails says which page stopped it and how many are
  done, so Resume finishes the rest instead of redoing all of it.
- **Tapping another box while editing moves the editor to it** - the tap is
  judged where the finger lifts, so a near-miss on the neighbouring box no
  longer closes the editor and zooms out, and the keyboard stays up across
  the switch.
- **A canvas gesture leaves the editor open** - panning, pinching and
  double-tapping zoom the page under the card instead of finishing the edit;
  Done, Back, a page change or leaving the project close it. Tapping artwork
  used to commit the draft and snap the view back, which made it impossible to
  inspect the box while typing.
- **A trash beside Run deletes the selected box** - the Run button's shorter red
  neighbour, dimmed with nothing selected; tap it and undo brings the box back.
  The long-press menu's Delete is the other route.
- **The eraser is only an eraser** - double-tapping a text box no longer deletes
  it; use the long-press menu or the RunBar trash.
- **A deleted text box can take its cleanup with it** - hold the trash beside
  Run for half a second: the box goes and the fill under it is hidden, so the
  original artwork comes back under it. A tap deletes the box alone and leaves
  the fill; the whole hold is one undo.
- **The scope pill fits its content** - its right inset now matches its left
  instead of stretching to the bar and leaving a gap; the trash button takes
  the freed room on its left, so the row stays even.
- **The brush loupe shows the stroke being made** - it draws the stroke as it is
  made instead of the page as it was, so a line the eraser has already removed
  does not appear in the glass.
- **The brush loupe is farther and wider** - it magnifies less and sits well
  clear of the finger, so a line can be aimed without the glass crowding it.
- **The text steps aside while you paint** - with the brush, the eraser or the
  remove brush in hand, the canvas draws the page without its text layers, so
  the artwork under a translated line is what you paint. Select, Text and the
  colour picker bring the words back; an export always keeps them.
- **Copy and paste inside both text fields** - source and translation each
  carry paste and copy at the field's right edge, so text moves in and out
  without selecting it first.
- **The global minimum font size is applied once** - after OCR and after
  translation, a box whose text would draw below it gets a larger **frame** so
  its auto-fit reaches the minimum; the frame may extend past the page/image
  rather than keep the text overflowing the box. No font size is pinned, so the
  box can be reduced afterwards. A size you choose or a box you resize is
  marked, and a later run leaves it alone; Settings → Fonts → *Apply minimum
  font size* does the same for the whole project once. A crop's pinned size is
  not a choice: when it is below the minimum it is raised too, so running
  Translation only enforces the minimum on boxes that were already cropped.
  The setting is not a permanent floor.
- **Outline width and font size from the canvas** - the bar shown with a
  text box selected carries both: outline steps a point a tap, font size four
  points a tap, and the Properties Border width field has the same `<` `>`
  pair. The *Fit to balloon* and *Sound effect* chips are gone; a box keeps
  the frame it was drawn on.
- **Font size has a stepper in Properties** - the Font size row wraps its
  number in `<` and `>`, four points a tap, the same step as the bar above the
  page; the preset list keeps the left half and the steppers the right, so the
  number is as wide as Border width's and the two pairs line up.
- **The editor fits the box to 50 % of the canvas** - no 250 % ceiling, and the
  box is shown at a readable share even when it is tiny, with room around it.
- **Gestures are written down** - the About tab lists them: double tap to edit,
  hold for the layer menu, hold the eye for cleanup opacity, double tap empty
  canvas to zoom, and the page arrows' hold-to-jump.
- **The arrows move, turn and repeat** - with a box selected, the page bar
  becomes four arrows that move the selection by the step set in Settings →
  Fonts, with a rotate button on each side that turns it 5°. Press one: the
  first step lands at once, then again every tenth of a second until you let go,
  and one undo puts a whole press back.
- **A held arrow no longer opens the pages drawer** - the drawer's swipe is off
  while a move or rotate key is pressed, so a thumb that drifts sideways during
  a hold only steps the selection. A normal edge swipe still opens the drawer.
- **A size step, a crop and a resize keep the text on its lines** - a word no
  longer moves to the next line when the font size is stepped, a corner resize
  is released or the text editor is closed. The lines are recorded and reused
  while the words are unchanged; editing the translation, or changing its face
  or writing direction, wraps it naturally again.
- **The eraser and the inpaint brush show the cleanup under the mask** - the
  canvas draws artwork, then the cleanup layer, then the red mask, so the
  previous fills stay readable while erasing or marking a hole. The cleanup is
  no longer tinted red for those two tools, and is drawn even when its eye is
  off; the open opacity row still tints it.
- **The mask belongs to the eraser and the inpaint brush** - choosing either
  tool brings the mask eye up, and leaving them takes it down again. The strip's
  slider is now *Mask*: it sets how strongly the red wash is drawn, above the
  cleanup. Moving the slider turns the eye back on if it was shut.
- **Back leaves the editor last** - Back closes one thing per press: the text
  editor, a menu or a sheet, the cleanup opacity row, a non-Select tool, a
  selected text box; page ticks stay ticked and the project closes last.
- **A half-drawn page can no longer flash** - renders run one at a time and a
  cancelled redraw cannot publish over the page on screen, which is what left
  a white block until the page was reopened.
- **A page moves by number** - the row menu's *Move…* takes a destination
  position, so an imported page at the end of a chapter no longer has to be
  walked into place one Move up at a time. The Rename and Move dialogs focus
  their field when they open, so the keyboard is ready without another tap.
- **The title bar says which page you are on** - it names the page, the
  imported file and the size: `page 9 · 00149 · 1350×1920`.
- **Undo history survives leaving a project** - going back to the project list
  and reopening a project keeps its undo and redo steps for the rest of the
  session. Only closing the app clears them, unless *Keep undo history* in
  Settings → Pipeline is on: then up to 20 steps per project are written into
  the project folder and read back after a restart, keeping the cleanup
  overlays those steps need instead of sweeping them. *Lemon MTL project*
  exports can carry the same history (*Include undo history*), so an imported
  zip comes with its arrows, and a page-scope zip carries only those pages'
  steps.
- **Undo and redo step aside while a text box is edited** - with the inline
  editor open, the title bar's arrows are dimmed, so a stray tap cannot revert
  the scene under the keyboard. Done, Back or a page change brings them back.
- **The API key is a small vault, shaped exactly like the Base URL field** - one
  box with paste and X inside its right edge. Tap it while it is empty (or press
  the paste button, or long-press a stored key) to unlock it; while focused the
  whole key is visible and editable, Copy and Cut are removed from its selection
  menu (including the newer Compose menu, which the old toolbar alone did not
  reach), and the same paste button puts a clipboard key in (sanitised of line
  breaks). Once it loses focus it locks again: dimmed, untappable, showing only
  the first and last few characters (`AIza…GHIJ`). X clears the stored key. The
  field asks for no password keyboard, and the window keeps `FLAG_SECURE` off,
  so screen mirroring keeps working while the key is entered. It saves when the
  field loses focus (a tap on empty space or the keyboard's Done), when the tab
  or provider changes and when Settings is left, so there is no Save button. A
  half-typed translation is written before the project closes, so closing from
  the drawer keeps the last line.
- **The minimum font size starts at 20 px** - a fresh install (or one that never
  touched the setting) applies at least 20 px instead of Auto; an explicit Auto
  or another size is kept.
- **Ticks everywhere** - pages and projects are ticked, *Select…* there takes
  all, none or a range, and the delete button deletes what is ticked after
  asking; the text-box list in Properties has *Select all* / *Deselect all*.
  Project rows carry their 1-based number at the left, so a range is read off
  the list instead of counted by eye.
- **The range hint shows the real list** - *Select…*'s field reads the real last
  position, `1-15` for a 15-page project or `1-28` for a 28-project list,
  instead of a fixed `10-20`, so the last position never has to be guessed.
- **The page rail says what is in a page** - `n text layers`, then `Translated`
  when every layer has translation text or `Partially translated` when only some
  do, and `Cleanup layer` when the page has one. It used to say `n layers`, which
  counted the cleanup and mask as layers too.
- **A page switch fits the new page** - the next page is fitted to the screen
  automatically, so a different page size no longer lands cropped or tiny; the
  zoom percentage still fits on demand.
- **The Text tool also works on a box** - a tap on an existing box selects it;
  from there a drag moves it, a corner grip resizes it, the grip above turns it,
  and a long press opens its menu. A drag that starts on an unselected box still
  pans, and the release selects it. A tap on empty canvas draws a new box, a
  drag draws the rectangle, and a double tap opens the box under the finger; the
  tap that follows a box you just made opens that one too.
- **Instructions take the caret at the start** - the guidance field starts with
  the caret at the beginning, so focusing it no longer scrolls the whole text to
  the bottom.
- **An untranslated page can show its OCR text** - Settings → Translation →
  *Show source if translation is empty* draws the source lettering in a box with
  no translation yet, on the canvas and in exports, while the stored translation
  stays empty.

## Files

- **Five exports** - images (PNG, JPEG or WebP with a quality), CBZ, koharu
  `.khr`, a project ZIP and a translation CSV, to the app's own tree or a folder
  you pick.
- **The export quality reads `< 100% >`** - the quality is one field with the
  number and `%` inside it, a 5 % step on either side, and a narrower format
  dropdown beside it; typing a value still works.
- **The lowest export quality is 5 %** - the stepper stops at 5 %, where the page
  was unreadable anyway; typing a lower number gives 5.
- **Small numbers can be typed again** - typing 15 in a field with a minimum of
  5 now gives 15; the floor used to rewrite the text as you typed, so it came
  out as 55. A number above the maximum still snaps down to it.
- **A koharu round trip keeps the font and the size** - a library face
  exports as its own family (`BadaBoom BB` no longer becomes CC Wild Words),
  and the block carries the size the app actually draws, not the 24-point
  base. Its frame is the balloon the app fitted, and the import picks the
  exact face again; older `.khr` files that already lost the family cannot
  be repaired.
- **A deleted project stays deleted** - a run cancelled just before a delete
  no longer recreates the folder in Projects, and a project closed just before
  the app exits writes its undo history again on the way out.
- **An import reports in the strip** - the project list's Import shows its
  progress there, like an import inside a project, instead of appearing to do
  nothing on a batch.
- **A truncated image is skipped** - an import checks the image's end marker, so
  a stream that stopped early cannot become a half-black page.
- **Projects are folders** - plain files in phone storage you can copy or back
  up, kept out of the gallery.
- **The project list sorts** - newest first (the default), oldest first, last
  open, A to Z or Z to A, most or fewest pages. The last-open stamp is stored on
  the project, so it survives a restart; an older scene falls back to its
  creation time. Numbers in a name sort by value ("Chapter 2" before "Chapter
  10"), the choice is remembered, and the list re-orders at once.
- **The project row's menu holds every action** - a row keeps its tick and a
  three-dot menu: *Delete*, *Archive*, *Set as translated*, *Rename*. With
  projects ticked, the first three act on all of them, and archiving asks
  first. A translated project reads `… · English · Translated`, and the menu
  clears the mark too.
- **Every project says when it was last opened** - it sits on a second line
  under the details, and the *Last open* sort orders by it. A background run
  counts as use, so a chapter left processing moves up too.
- **A project's run state sits with its date** - *Running*, *Paused* or
  *Queued* follows the last-open time on that second line instead of sitting on
  the page count.
- **A project reopens on the page it was left on** - closing the app no longer
  sends a chapter back to page 1.
- **Ticked pages stay with the chapter** - pages ticked in the drawer are saved
  with the project; leaving and reopening restores them, a deleted page is
  dropped, and a new chapter starts with nothing ticked.
- **The page moves act on the ticked pages** - with pages ticked, the page menu
  reads *Move 2 selected pages up*, *Move 2 selected pages down* and *Move…*,
  and moves all of them together; a page already at the edge stays put while
  the rest move, and *Move…* puts them at the position you type, in their order.
- **A new project shows up at once** - creating or importing one scrolls the
  list to the new row; before, it landed out of view and the button looked like
  it had done nothing.
- **A new chapter starts in the language set in Settings** - new projects take
  the target language from Settings; before, they always started at English.
- **Long project names keep their ending** - the title is shortened in the
  middle, so `Backwater Dungeon: My Trusted Companions Tried to Kill Me chapter
  10` reads `Backwater Du…Me chapter 10`.
- **Deleted projects wait in the recycle bin** - the project trash moves the
  folder to `Lemon MTL/Trash/Projects` instead of removing it, and the *Recycle
  bin* entry
  above the list is always shown, dimmed while the bin is empty, and restores a
  project or empties the bin. Each entry shows its page count and its *Translated*
  mark above the deletion time, and the same middle ellipsis keeps a long name
  clear of Restore. Android's recycle bin handles media only, so a project
  folder needs its own.
- **Guidance profiles have a recycle bin too** - the profiles window's *Recycle
  bin...* opens over it and lists the guidance files deleted from it, each with
  Restore and Delete forever; its *Empty bin* removes guidance files only, and
  the project bin is untouched. A folder an earlier build left directly in
  `Lemon MTL/Trash` is moved into `Trash/Projects` once.
- **A returned sheet is named plainly** - the export asks for
  `<project> translated.csv`, with a space instead of the underscore, and a
  returned file in either form still finds its project.
- **A translation CSV round trip** - the export carries the instructions, and a
  returned sheet is matched by key, page and index, or a unique source; a blank
  translation never overwrites.
- **A project archive carries its languages and guidance, and nothing else of
  the run** - exporting writes the scene with the exact source/target pair and
  the guidance it used, both marked as chosen, and the guidance beside it as
  `<profile>.txt` (or `project.txt`), plus `export.txt` naming the project, the
  pair and where the guidance came from. An imported chapter keeps both. The
  stage ticks and scope stay on the phone, and the models and provider are
  app-wide; none of them is in the zip.
- **Finished projects move to Archived** - the row menu's *Archive* moves the
  folder to `Lemon MTL/Archived` and leaves the working list. *Archived…* beside
  *New project* restores it, and each entry shows its page count and
  *Translated* mark above the archive date. The entry is dimmed while nothing is
  archived, and the window has no delete: an archived project that should go is
  restored first and deleted from the list, which keeps one confirmed delete.
- **The .khr note warns about flattening** - the export sheet now says
  `PAGE LAYER AND CLEANUP LAYER WILL BE MERGED WHEN EXPORTED AS .KHR, DON'T USE
  IT AS BACKUP.`
- **A Comic archive can be written as ZIP** - Settings → Pipeline → *Export
  archive as ZIP* writes `<project>.zip` instead of `<project>.cbz`; the export
  sheet renames the option and says so.
- **Images can be numbered without the page name** - Settings → Pipeline →
  *Remove original name* names them `001`, `002` in export order instead of
  `001_<original name>`, for images and for the entries inside an archive.
  *Page number digits* sets the prefix width, zero to four, three by default;
  zero drops the number and names the file after the page. A repeated page name
  gets `_2`, `_3` … so one page cannot overwrite another.
- **Projects survive a reinstall** - with all-files access, and so do fonts,
  models, instructions and settings.

## Runs

- **Runs are sessions** - pause, resume and queue; one runs at a time and the
  others wait.
- **A chapter finishes page by page** - one page goes through detection,
  masking, inpainting, OCR and translation before the next page starts. A stop
  leaves the pages before it whole, translation included, and the progress bar
  is weighted per page and still only moves forward.
- **The notification names the page, not the file** - the progress line reads
  `Detecting page 4` for a one-page run, and `Detecting page 1 of 3` when the
  run covers more (a selected range or the whole chapter), counting the pages
  that will be processed. The same applies to masking, inpainting, reading and
  translating; the file name stays in the log.
- **The project keeps its stage ticks, scope, ticked pages, languages and
  guidance** - what a chapter owns is the stages it ticked, its scope, the pages
  ticked in its drawer, its source and target language and its guidance, all
  saved on this phone. A chapter that never ticked its own starts with all five,
  and a new chapter starts on *Current page* with nothing ticked. An export
  leaves the ticks, scope and page ticks out, so a zip carries only the pair and
  the guidance. The four stage models and the provider are the app's (1.210):
  changing one in a chapter's sheet changes it in Settings too. Settings holds
  the language defaults a new project starts from.
- **The source language belongs to the chapter** - the sheet has a *Source
  language* row beside the target; left alone it follows Settings, and the
  `.csv` prompt, the `.khr` tag and `export.txt` name the same pair the run
  used. A chapter made before the row existed follows Settings until a
  language is picked. A Korean chapter picks Hayai OCR, which reads Hangul;
  CharSpot and the PaddleOCR tiers do not.
- **Closing the app pauses** - only Stop ends a run, and Stop asks first.
- **Resume reads as strongly as Stop** - the wide run bar used to draw the Resume
  label at 70% opacity, which looked like a disabled control. Both actions now
  use the same text colour.
- **A killed run resumes per stage** - the log remembers which stage finished on
  which page.
- **A failed run resumes where it stopped** - a translation that dies partway
  leaves the run paused instead of throwing it away, and Resume sends only the
  pages whose translation is still missing, not the ones already saved.
- **A failed page is skipped, not fatal** - Skip failed pages is on by default.
  A stage that fails on one page is recorded there, the later stages for that
  page are skipped, and the run continues with the next page. The pages drawer
  prints `<stages> stage failed` in red under the resolution. If any page was
  skipped, the run ends *Paused*, so Resume retries those pages. A provider-wide
  401/403/404 still stops the run. Settings → Pipeline can turn the switch off.
- **A failed run or page fill is heard** - the chosen completion chime plays,
  and if the app is in the background a notification carries the reason; the run
  still waits as *Paused*, so Resume continues from there.
- **Resume keeps its activity row** - the old failure line's 6-second removal is
  cancelled when the run is resumed, so the strip shows the run it came back to
  instead of disappearing.
- **Run saves the instructions first** - a guidance draft typed in the run sheet
  is written before the first request, so the page cannot go out with the
  previous text.
- **A list run is not a backup** - the run sheet started from the project list
  warns in capitals that the run cannot be undone; create a backup if you are
  not sure.
- **The batch run uses its sheet's stages and the app's models** - the project
  list's sheet keeps its own stage ticks for the batch and uses the models
  picked in Settings; each ticked project still runs with its own languages and
  guidance.
- **Undo leaves the Processing sheet alone** - undo and redo no longer revert
  the chapter's language or guidance.
- **A stage writes only what it owns** - an edit typed while a run works
  survives.
- **Background processing and a log** - a foreground service and a wake lock
  keep a run alive through Home and screen-off, and every launch writes a log
  file, ten kept.
- **The log opens from About** - Logs → *Open current log* hands this launch's
  file to a text viewer, and *Open log folder* opens `Lemon MTL/logs` in the
  Files app. Before file access is granted the logs are private, so only the
  file action is offered and the card says where they are.
- **A swipe from Recents no longer cancels the run** - the run and its log
  writer live outside the activity, so the service stays up and the chapter
  finishes while the app is gone. Reopening it keeps the list usable: the
  projects the run is writing open read-only with a banner and *Stop run*, an
  edit attempt explains it, and other projects stay editable. The notification
  is the progress. Close still pauses and closes: the log stays and the next
  launch offers Resume.
- **A background run is throttled less** - the pipeline's CPU pool runs at
  display priority, a high-performance Wi-Fi lock keeps the radio awake with the
  screen off, and Settings → About → Processing offers the battery-optimisation
  allow-list so Doze and OEM freezers leave the run alone.
- **The progress notification shows at once** - the foreground service asks the
  system to show it immediately instead of after its usual delay.
- **The screen can stay on during a long run** - Settings → Pipeline → *Keep
  screen on while processing* holds the display awake only while a run or export
  is working, and lets it sleep once the work ends. Off by default; turn it on
  for a bulk project, a long chapter, or a run left overnight.

## Translation guidance

- **An imported chapter keeps the guidance it was exported with** - the
  archive writes the resolved guidance into the scene; on import it is saved as
  `Instructions/<project name>.txt`, and the chapter uses that file. Your own
  profiles are not touched, and editing the file changes the chapter. A chapter
  that followed Settings or a profile now brings that guidance as well.
- **The profile button in a chapter's sheet is that chapter's** - choosing a
  profile in the run sheet changes the open project only. *Settings →
  Translation* still sets the app default.
- **The sheet no longer pins the chapter's guidance** - switching a profile, or
  just opening and closing the Processing sheet, used to copy the text into the
  open project; neither happens now, so a chapter follows the active profile
  until guidance is written into its own sheet.
- **Settings no longer overwrites the open chapter's guidance** - editing the
  field in *Settings → Translation* changes the default only; a chapter that
  follows Settings picks it up at the next run, and one with its own guidance
  keeps it.
- **Profiles can be cleaned in one go** - every profile row has a tick; tick a
  few and the trash deletes them after asking. A single profile still deletes
  on its own, and the last profile cannot be deleted. A name too long for its
  row is cut in the middle, and a chapter that used a deleted profile falls
  back to the one that takes its place, text and all.
- **The profiles window's recycle bin dims while empty** - it follows the
  project list's rule and reads the bin when the window opens, so the button
  says whether there is anything to restore before it is tapped.
- **A renamed or deleted profile stays that way** - the profiles made before
  phone storage was granted are copied out once, not on every load; before,
  renaming a profile (or deleting one) brought the old private copy back as a
  second profile with the old name.
- **A guidance file that could not be copied is reported, not lost** - the
  first-grant copy writes each file to a `.part` name and renames it, retries
  twice, and leaves the migration unfinished if a file still fails; the
  profiles window lists the missing files with *Retry*, and the next launch
  tries once more. Before, the failure was silent and the file never appeared.
  The old single guidance file is moved into the private folder before the
  grant too, so the grant copies it; the pass is serialized.
- **The pending guidance line is in the instructions card too** - Settings →
  Translation and the run sheet's Output show the same "could not copy" line
  with *Retry*, so the notice is reachable without opening the profiles window.
- **A storage grant reads the guidance from the files** - the restore reloads
  the instructions folder after the mirrored settings, so the editor, the
  profile list and the pending copy show the files, not the older stored text;
  an external edit is not replaced by saving the preference. A resume's reload
  also notices a changed pending list.
- **Switching provider keeps the profile state** - the profile list, its
  recycle bin and the pending copy line survive a provider switch; before,
  rebuilding the settings state reset them until the profiles window was
  opened.
- **The guidance is read from its file when it appears and before a run** -
  opening *Settings → Translation* or the run sheet's Output re-reads the
  profiles folder, so a guidance file edited in a text editor is what the field
  shows; a run reads it again before its plan is built, after a draft still on
  its debounce has landed. A reload never discards keystrokes in the field, and
  a chapter that points at a profile of its own redraws when that file changes.
- **A rename to a taken name gets a number** - renaming a profile to a name
  another profile holds appends ` (2)`, ` (3)` …, like a project rename,
  instead of refusing the rename. A full-length (60-character) name keeps its
  number instead of being truncated onto the existing file.
- **Renaming a profile starts in the name field** - the window opens with the
  keyboard up and the caret in the name.
- **A chapter's guidance says where it comes from** - the button above the
  field names the profile the text belongs to, and the two always match; text
  typed with no profile of its own reads *This project*.
- **Copy profile and rename** - the profiles window opened from a chapter has a
  button under *+ New profile*. It names a copy of the guidance the chapter
  currently runs with, the project name already in the field, and points the
  chapter at the copy; `Create` makes the file, `Cancel` changes nothing. This
  is how a chapter gets a profile of its own, on request, instead of one
  appearing on its own.
- **Switching away from a chapter's own guidance asks first** - picking another
  profile while the chapter holds text no profile carries opens that same copy
  dialog instead of switching. *Create* keeps the text and then switches;
  *Switch without copying* drops it and switches; *Cancel* stays. A chapter
  already on a profile, or following Settings, switches at once.
- **A profile that cannot be saved says so** - copying a chapter's guidance,
  starting a new profile, switching or renaming one now checks that the file
  was actually written. If it was not, nothing changes and *Could not save the
  profile.* appears. Before, the new profile looked created and disappeared at
  the next launch, with the chapter quietly falling back to Settings.
- **A new profile in a chapter's sheet belongs to that chapter** - it gives the
  open project a blank profile and leaves the default in *Settings →
  Translation* alone. Saved guidance of the chapter's own is filed as a profile
  first, so nothing is lost.
- **Instructions in the run sheet** - the same editor as Settings (the profile
  button and the field), so the guidance can be switched and edited where a run
  is set up; both places share one component, and the sheet's field is
  multi-line like the other.
- **The instructions save themselves** - no Save button: the text lands a
  second after typing stops and immediately when you leave the screen, and
  *+ New profile* moved into the profile window where it belongs.
- **The profile list is read when the window opens** - a cold start no longer
  shows it empty until a profile is created; the window re-reads the folder and
  says *Reading profiles…* while it does.

## App

- **Updates install from inside the app** - a newer release opens a tall window
  with its change list and four full-width actions: *Ignore this update* keeps
  that version quiet until the next release, *Remind me later* closes it for this
  launch, *Download on GitHub* opens the release page, and *Download and install
  now* downloads the APK and opens Android's installer.

## Look

- **Five palettes, ocean by default** - and the light canvas is a tint of the
  palette, not white.
- **The eye is one icon, with a gap around its slash** - every show and hide
  control uses the same eye; when crossed, the slash cuts a transparent gap
  through it.
- **A scrolling window shows where it is** - the sheets and the dialogs that
  scroll carry a thin bar on their left, sized and moved by the content. It is
  drawn only and takes no input, so it never catches a tap or a drag meant for
  the list.
- **The project list grows with the page** - a list longer than six rows used
  to get a scroll area of its own inside the page. The rows are part of the
  page now, so the whole screen scrolls as one, a new project is brought into
  view, and dragging a selection still scrolls at the edges.
- **A scrolling window keeps its buttons and description still** - the profiles
  window, Archived, both recycle bins and the provider picker scroll only their
  entries now; *+ New profile*, the endpoint buttons, the explanations and the
  alert buttons stay where they are.
- **Each profile shows its word count** - under the profile's name, from its
  file's text: *32 words*, *0 words* for the blank one a profile starts as.
- **The instructions hint sits above the profile button** - *One file per
  profile in Lemon MTL/Instructions/* now follows the *Instructions* headline,
  before the profile button and the field, instead of after them.
- **The Close Lemon MTL outline reads against the canvas** - the pill draws its
  outline in the field colour, the same one the new-project name box uses,
  instead of the card border that nearly vanished on the canvas.
- **An off switch has a visible knob** - the thumb was drawn in the card-border
  grey, a shade off the pale track, so the circle barely read. It is the
  secondary-text grey now, and the checked switch is unchanged.

## Documentation

- **The README describes the current app** - rewritten around the five-stage
  pipeline, the model catalogue, storage and the build, with a new overview
  screenshot, and the third-party licence list covers the current models.
