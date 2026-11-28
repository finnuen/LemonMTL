// Writes app/src/main/assets/models_remote.json: the models the app downloads
// from Hugging Face instead of shipping in the APK.
//
// The APK keeps what fits under a repository's per-file limit (LaMa, the
// tokenizer, the patchifier); the three LiteRT graphs are far past it and would
// also push every clone of the repository into gigabytes, so they live in
// `finnuen/lemon-mtl-models` and are fetched on demand.
//
// Run after the files change, pointing at the folder that holds them:
//   node tools/build_model_manifest.mjs %USERPROFILE%\Models
import { createHash } from "node:crypto";
import { readFileSync, statSync, writeFileSync, existsSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { basename, dirname, join } from "node:path";

const HERE = dirname(fileURLToPath(import.meta.url));
const OUT = join(HERE, "..", "app", "src", "main", "assets", "models_remote.json");
const BASE = "https://huggingface.co/finnuen/lemon-mtl-models/resolve/main/";

// Which pipeline stage needs each file. `label` is what the banner and the
// activity strip call it.
const MODELS = [
  { file: "layout.tflite", label: "Detection", stages: ["detection"] },
  { file: "ocr_encoder.tflite", label: "OCR", stages: ["ocr"] },
  { file: "ocr_textdecoder.tflite", label: "OCR", stages: ["ocr"] },
];

const dir = process.argv[2];
if (!dir) {
  console.error("usage: node tools/build_model_manifest.mjs <folder holding the .tflite files>");
  process.exit(1);
}

const models = [];
let total = 0;
for (const model of MODELS) {
  const path = join(dir, model.file);
  if (!existsSync(path)) {
    console.error(`missing ${path}`);
    process.exit(1);
  }
  const bytes = statSync(path).size;
  const sha256 = createHash("sha256").update(readFileSync(path)).digest("hex");
  total += bytes;
  models.push({ ...model, bytes, sha256 });
}

const manifest = {
  version: 1,
  base: BASE,
  total,
  models,
};

writeFileSync(OUT, JSON.stringify(manifest, null, 2) + "\n", "utf8");
console.log(`${models.length} models, ${(total / 1048576).toFixed(1)} MiB -> ${basename(OUT)}`);
for (const model of models) {
  console.log(`  ${model.file.padEnd(24)} ${(model.bytes / 1048576).toFixed(1).padStart(6)} MiB  ${model.sha256.slice(0, 12)}…`);
}
