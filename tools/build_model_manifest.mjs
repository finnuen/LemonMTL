// Validates and summarises `app/src/main/assets/models_remote.json`, the
// catalogue of models the app downloads from Hugging Face.
//
// The catalogue is hand-maintained: each model names its repository, stage and
// exact files. Sizes and SHA-256 for the large weights come from Hugging Face's
// LFS object ids; the small tokenizer/position table were hashed locally. This
// script does not rewrite the file — it checks that it is well formed and prints
// what each model costs.
//
//   node tools/build_model_manifest.mjs
import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { basename, dirname, join } from "node:path";

const HERE = dirname(fileURLToPath(import.meta.url));
const FILE = join(HERE, "..", "app", "src", "main", "assets", "models_remote.json");

let manifest;
try {
  manifest = JSON.parse(readFileSync(FILE, "utf8"));
} catch (error) {
  console.error(`cannot read ${FILE}: ${error.message}`);
  process.exit(1);
}

if (manifest.version !== 2) {
  console.error(`expected catalogue version 2, found ${manifest.version}`);
  process.exit(1);
}
if (!Array.isArray(manifest.models) || manifest.models.length === 0) {
  console.error("the catalogue has no models");
  process.exit(1);
}

const ids = new Set();
const stages = new Set(["detection", "ocr", "inpainting"]);
const kinds = new Set(["rfdetr_tflite", "rfdetr", "hayai", "lama", "aot"]);
let grandTotal = 0;

for (const model of manifest.models) {
  const where = model.id || "(no id)";
  for (const field of ["id", "stage", "display", "repo", "kind"]) {
    if (!model[field] || typeof model[field] !== "string") {
      console.error(`${where}: missing ${field}`);
      process.exit(1);
    }
  }
  if (ids.has(model.id)) {
    console.error(`${where}: duplicate id`);
    process.exit(1);
  }
  ids.add(model.id);
  if (!stages.has(model.stage)) {
    console.error(`${where}: unknown stage ${model.stage}`);
    process.exit(1);
  }
  if (!kinds.has(model.kind)) {
    console.error(`${where}: unknown kind ${model.kind}`);
    process.exit(1);
  }
  if (!Array.isArray(model.files) || model.files.length === 0) {
    console.error(`${where}: no files`);
    process.exit(1);
  }
  let bytes = 0;
  for (const file of model.files) {
    if (!file.path || !file.bytes || !file.sha256) {
      console.error(`${where}: a file is missing path/bytes/sha256`);
      process.exit(1);
    }
    bytes += file.bytes;
  }
  grandTotal += bytes;
  console.log(
    `  ${model.id.padEnd(24)} ${model.stage.padEnd(11)} ${(bytes / 1048576)
      .toFixed(1)
      .padStart(7)} MiB  ${model.display}`,
  );
}

console.log(
  `${manifest.models.length} models, ${(grandTotal / 1048576).toFixed(1)} MiB total -> ${basename(FILE)} OK`,
);
