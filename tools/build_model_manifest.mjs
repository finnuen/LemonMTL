// Validates and summarises `app/src/main/assets/models_remote.json`, the index
// of files the app downloads from Hugging Face.
//
// The index is hand-maintained. Each entry names the file, label, stage, size
// and SHA-256, and may name its own Hugging Face `repo`; an entry without one
// uses the manifest's shared `base`. This script does not rewrite the file.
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

if (!Array.isArray(manifest.models) || manifest.models.length === 0) {
  console.error("the index has no models");
  process.exit(1);
}

const files = new Set();
const stages = new Set(["detection", "ocr", "inpainting"]);
let total = 0;

for (const entry of manifest.models) {
  const where = entry.file || "(no file)";
  for (const field of ["file", "label", "bytes", "sha256"]) {
    if (!entry[field]) {
      console.error(`${where}: missing ${field}`);
      process.exit(1);
    }
  }
  if (files.has(entry.file)) {
    console.error(`${where}: duplicate file`);
    process.exit(1);
  }
  files.add(entry.file);
  if (!Array.isArray(entry.stages) || entry.stages.some((s) => !stages.has(s))) {
    console.error(`${where}: unknown stage in ${JSON.stringify(entry.stages)}`);
    process.exit(1);
  }
  if (String(entry.sha256).length !== 64) {
    console.error(`${where}: sha256 must be 64 hex characters`);
    process.exit(1);
  }
  total += entry.bytes;
  const source = entry.repo || manifest.base || "(no base)";
  console.log(
    `  ${entry.file.padEnd(28)} ${(entry.bytes / 1048576)
      .toFixed(1)
      .padStart(7)} MiB  ${entry.label.padEnd(10)} ${source}`,
  );
}

if (typeof manifest.total === "number" && manifest.total !== total) {
  console.error(`manifest total ${manifest.total} does not match ${total}; update it`);
  process.exit(1);
}

console.log(`${manifest.models.length} files, ${(total / 1048576).toFixed(1)} MiB -> ${basename(FILE)} OK`);
