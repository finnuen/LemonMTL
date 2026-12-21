# Third-party licences

Lemon MTL for Android itself is licensed under the **Apache License 2.0** (see
`LICENSE`). It uses the components below. Each one keeps its own licence;
nothing in this project's licence changes those terms.

## Models

**No model ships inside the APK.** Every weight is downloaded from
[finnuen/lemon-mtl-models](https://huggingface.co/finnuen/lemon-mtl-models) (or
from the source named below) the first time a run needs it. When the mirror
fails, a file falls back to a byte-identical upstream source, and every entry
also names release copies of the same files on GitHub and GitLab; each source
is kept only after the same size and SHA-256 check. Hosting a model on any of
those hosts is distribution too, so the terms below cover those copies as
well. The `assets/models_remote.json` index records each file's size and
SHA-256.

| Model | Source | Licence |
|---|---|---|
| Koharu Layout RF-DETR Seg 2XL, 528 px TFLite (`layout.tflite`) | `mayocream/koharu-layout-rfdetr-seg-2xl` | AGPL-3.0 (koharu); RF-DETR itself is Apache-2.0. The checkpoint was trained on Manga109, whose images are not included and keep their own academic-use terms. |
| AnimeText YOLO12 X/L/M/S/N (`animetext_yolo12*.onnx`) | `deepghs/AnimeText_yolo` | GPL-3.0 |
| Comic text bubble detector, int8 ONNX (`comic_text_bubble_detector_int8.onnx`) | `ogkalu/comic-text-and-bubble-detector`; int8 export by `Sundowner123` | Apache-2.0 |
| Speech bubble YOLO11n (`speech_bubble_yolo11n.onnx`) | `huyvux3005/manga109-segmentation-bubble`; ONNX export by `NeuronCState` | Apache-2.0 |
| Comic text mask, 384 px ONNX (`comic_text_mask_384.onnx`) | `TareHimself/comic-text-mask` | MIT |
| Manga OCR CharSpot small/nano (`charspot_*.onnx` + vocabulary) | `muscgab/manga-ocr-charspot-small` / `-nano` | CC BY-NC-SA 4.0 |
| PaddleOCR PP-OCRv6 small/medium (detection + recognition + dictionary) | `PaddlePaddle/PP-OCRv6` | Apache-2.0 |
| Hayai OCR v2.7 Supernova, prefill + decode ONNX (`hayai_prefill_int4.onnx`, `hayai_decode_int8.onnx`) | `JustANormalTinkerer/hayai-ocr-v2.7-supernova-onnx` | Apache-2.0 |
| LaMa Manga, 512 px int8 ONNX (`lama_512_int8.onnx`) | `mayocream/lama-manga` weights; ONNX export from `g-ronimo/lama` | MIT weights; Apache-2.0 export (Samsung Research, `advimman/lama`, Apache-2.0) |
| Hayai Inpaint Nano, 512 px ONNX (`hayai_inpaint_nano_512.onnx`) | `JustANormalTinkerer/hayai-inpaint-nano` | Apache-2.0 |

The app's own Apache-2.0 licence does not relicense GPL, AGPL, non-commercial
or other third-party weights. They are downloaded on request and never bundled.

## Runtimes and libraries

| Component | Licence |
|---|---|
| ONNX Runtime (Microsoft) | MIT |
| LiteRT / TensorFlow Lite (Google) | Apache-2.0 |
| AndroidX, Jetpack Compose, Material 3 and Material Icons | Apache-2.0 |
| Kotlin standard library, kotlinx.coroutines, kotlinx.serialization | Apache-2.0 |
| AndroidX DocumentFile, Lifecycle | Apache-2.0 |

## Fonts

No font file ships in the APK. *Settings → Fonts* lists the faces of the
`mayocream/fonts` collection that the koharu desktop downloads from (mirrored
at `finnuen/lemon-mtl-fonts`), and fetches a face the first time it is picked;
the previews come from the same dataset.
Those faces are commercial or proprietary, each with its own terms, and this
project grants no right to redistribute them:

| Font | Rights holder |
|---|---|
| CC Wild Words, CC Wild Words Lower, CC Wild Words Bold and Italic, CC Meanwhile, CC Victory Speech, CC Yada Yada Yada | Comicraft / Blambot |
| ACME Secret Agent, Chainsawz, Chewed Pen, Char, Creative Block, Ashcan, Komika, 10 Cent Soviet | Blambot / their respective foundries |
| Adobe Heiti Std | Adobe |

Check the rights you hold before redistributing a face. Fonts the user adds
through *Settings → Fonts → Add local font* are their own responsibility; this
project neither ships nor licenses them.

## Services

* **Translation providers** — translation is an HTTPS call to the service the
  user picks (Gemini, OpenAI, DeepSeek, OpenRouter, Groq, Mistral, xAI, Together,
  OpenCode Go, DeepL, or a custom endpoint), using the key they supply. Each
  provider's terms govern that call, not this repository. A custom or local
  endpoint may be plain HTTP on the LAN, at the user's choice.
* **Hugging Face** — the model and font downloads above and their fallback
  mirrors, anonymously.
* **ModelScope** — the `AnimeText` model downloads when the Hugging Face mirror
  fails, anonymously.
* **GitHub** — the update check, one GET of the releases page, and the model
  release copies, anonymously.
* **GitLab** — the model release copies, anonymously.

## Datasets

* **Manga109** — used to train the layout and speech-bubble models. Not
  redistributed here; its terms are the dataset's own.
