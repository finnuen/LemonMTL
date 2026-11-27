# Third-party licences

Lemon MTL for Android itself is licensed under the **Apache License 2.0** (see
`LICENSE`). It uses the components below. Each one keeps its own licence;
nothing in this project's licence changes those terms.

## Models

Only LaMa is shipped inside the APK. The detection and OCR graphs are downloaded
from [finnuen/lemon-mtl-models](https://huggingface.co/finnuen/lemon-mtl-models)
the first time a run needs them; hosting them there is distribution too, so the
terms below cover that copy as well.

| Model | Where | Source | Licence |
|---|---|---|---|
| Koharu Layout RF-DETR Seg 2XL, 528 px TFLite | downloaded | `mayocream/koharu-layout-rfdetr-seg-2xl-1152` | Custom (`other`) — RF-DETR itself is Apache-2.0; the checkpoint was fine-tuned on Manga109, which is distributed separately under Manga109's academic-use terms. Manga109 images are not included. |
| Hayai OCR v2 (patchifier, encoder, text decoder) | patchifier in the APK, encoder and decoder downloaded | `JustANormalTinkerer/hayai-ocr-v2` | Apache-2.0 |
| LaMa Manga weights | in the APK | `mayocream/lama-manga` | MIT |
| LaMa 512 ONNX export (`lama_512_int8.onnx`) | in the APK | `g-ronimo/lama` | Apache-2.0 — fixed 512×512 export of LaMa (Samsung Research, `advimman/lama`, Apache-2.0) |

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
`mayocream/fonts` collection that the koharu desktop downloads from, and fetches
a face the first time it is picked; the previews come from the same dataset.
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
  DeepL, or a custom endpoint), using the key they supply. Each provider's terms
  govern that call, not this repository. A custom LAN endpoint may be plain
  HTTP, at the user's choice.
* **Hugging Face** — the model and font downloads above, anonymously.
* **GitHub** — the update check, one GET of the releases page.

## Datasets

* **Manga109** — used to train the layout model. Not redistributed here; its
  terms are the dataset's own.
