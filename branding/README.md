# Branding

`lemon-icon-source.jpg` is the source for the launcher icon (a lemon with eyes
on white). The shipped assets are derived from it:

- `app/src/main/res/drawable-nodpi/ic_launcher_background.png` — the lemon
  centred on a 1024 px white square, with the artwork at 62.5%.
- `app/src/main/res/mipmap-anydpi-v26/ic_launcher*.xml` — the adaptive layers.

Replace the source and regenerate the background when the artwork changes; do
not draw the old lime into a new icon by hand.
