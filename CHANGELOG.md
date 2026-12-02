# Changelog

One or two lines per release, newest first; the commit messages carry the detail.
The history starts at 1.0 and resumes at 1.6: 1.1–1.5 were local iterations, and
the 1.5 model-selection experiment was reverted before 1.6.

## 1.61

- The three detection thresholds are back under Detection: live for the layout
  model, dimmed for AnimeText, which carries its own threshold per size.

## 1.60

- A run commits only the fields its stage owns, so an edit typed while it worked
  survives; resume remembers which stage finished on which page.
- Hostile imports are clamped and bounded, model files are size-checked, and
  `runs.json` is written atomically.
- The unreachable Hayai OCR engine and the MI-GAN branch are gone.

## 1.59

- Koharu is a Detection option only; masking is the detector's own or the comic
  text mask.
- Defaults: AnimeText L, CharSpot small, Hayai Inpaint Nano, and every model note
  rewritten in plain words.
- Create and Import stay on the project list instead of opening what they made.

## 1.58

- **Comic text mask**: a per-box model that marks just the lettering, 55 MB,
  about a second a box.
- Smart fill removed; everything the mask claims goes to the chosen inpainter.
- Image imports are named `untitled 1`, `untitled 2`, … from a counter, and the
  missing-models banner hides while a run fetches them.

## 1.57

- Masking is its own choice, so AnimeText can find the boxes while the layout
  model draws the hole.

## 1.56

- Hayai Inpaint Nano re-pinned to the bytes upstream now serves; About stops
  claiming LaMa ships in the APK.

## 1.55

- Brush, eraser and remove get the eyedropper's loupe, 48 px above the finger.
- Every launch writes `Lemon MTL/logs/run-*.log`, ten kept.

## 1.54

- **Select…** on the pages rail and the project list: all, none, or a range that
  adds to the tick.
- The detection thresholds are hidden, the smart-fill warning is red, and the
  missing-key message names the chosen provider.

## 1.53

- The RF-DETR segmentation detector returns as an option: the only one with
  instance masks, at 72 s a page.

## 1.52

- The ink mask keeps a column of vertical lettering whole; the long-thin
  component filter is gone.

## 1.51

- The delete button each place already has acts on the ticks, with a
  confirmation that lists them.

## 1.50

- Bulk delete in all three lists, through one dialog that says whether Undo
  brings the deletion back.

## 1.49

- A container box drawn around a single text box inside a square balloon is
  dropped.

## 1.48

- A union box covering two real text boxes is dropped by the 90 % rule.

## 1.47

- *Apply minimum font size* raises only the sizes below the floor.

## 1.46

- A model is picked in a window with its size and download state, and a style
  action applies one field at a time.

## 1.45

- Every model in the list says how big it is and whether it is downloaded.

## 1.44

- A deleted text box is no longer repainted by the next page fill; one model
  list per stage.

## 1.43

- A LaMa-only fill keeps the model's glyph plane instead of a solid block.

## 1.42

- The inpainter is selectable, and the download button moves to Settings →
  Pipeline.

## 1.41

- The detection and OCR models are selectable.

## 1.39

- Flat fill gets the outlier share, so a sparse screentone is not read as paper;
  the arrow under a label stays.

## 1.38

- The hold ring fills on both end buttons, whichever one is held.

## 1.37

- The page-end buttons show the ring only while held; an idle ring read as
  progress already used.

## 1.36

- One download indicator: the banner hides while the strip shows the transfer,
  and a failed transfer resumes where it stopped.

## 1.35

- A 33-page chapter imports as one project in order, and a balloon frame holds
  its text.

## 1.34

- The fill paints the lettering, not the box, for every text box.

## 1.33

- Diagonal text gets two turned passes and an angle per box; a loupe you can
  aim with; a real save path.
- Project names follow their folder, and the font fallback chain is tidier.

## 1.32

- Cleanup opacity is drawn only while the eraser or the remove brush is in hand.

## 1.31

- Stop really stops, and *Close Lemon MTL* is pinned outside the scrolling list.

## 1.30

- The cleanup-opacity slider fills the brush strip; a run's pages and the
  activity strip are spelled out.

## 1.29

- Stop asks first; cleanup opacity; the edit zoom is capped at 250 %.

## 1.28

- Closing the app is a pause: only Stop takes a run out of the log.

## 1.27

- Runs are sessions: pause, resume and batch runs from the project list.

## 1.26

- A banner download survives opening and closing a project.

## 1.25

- The box being edited can still be dragged, resized and rotated.

## 1.24

- Audit before release: the page image is decoded only for Gemini, plus a round
  of smaller fixes.

## 1.23

- A pasted API key is cleaned before it becomes a header.

## 1.22

- OpenCode Go provider, with its session header and User-Agent.

## 1.21

- Translation reports its phases: sending, translating, applying.

## 1.20

- Ocean is the default palette, and stage progress is weighted per stage.

## 1.19

- Inpainting reports its phases and the strip keeps moving between updates.

## 1.18

- Opening the detection models has a loading phase of its own.

## 1.17

- Detection and OCR report progress as they go.

## 1.16

- The stretch overscroll is off inside the sheets.

## 1.15

- Sheet titles are back inside the scroll; the light canvas is a wash of the
  palette.

## 1.14

- The audit pass: a tile pass is no longer mistaken for the whole page, and a
  round of smaller fixes.

## 1.13

- The Properties sheet matches the Processing sheet at 72 % of the window.

## 1.12

- The Properties sheet swipes down again.

## 1.11

- The first OCR token is restored; a custom box keeps its frame; Properties
  fixes.

## 1.10.2

- The seven detection passes run in parallel: 45 s → 17.5 s on a 6-core
  emulator.

## 1.9

- koharu 0.102's fill tiers and Telea, and OCR is batched.

## 1.8

- Smart flat-fill: flat balloons and boxes are filled from their background
  without the model.

## 1.7

- The Hayai tokenizer and position table ship in the APK; model URLs fixed.

## 1.6

- Hayai OCR runs INT4 prefill + INT8 decode on the 1.4 pipeline.

## 1.0

- First release: an Android port of koharu with on-device detection, OCR and
  inpainting.
