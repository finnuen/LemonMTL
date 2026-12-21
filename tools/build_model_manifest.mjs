// Validates and summarises `app/src/main/assets/models_remote.json`, the index
// of files the app downloads.
//
// The index is hand-maintained. Each entry names the file, label, stage, size
// and SHA-256, and may name its own Hugging Face `repo` (with a `path` inside it
// when the local name differs), or a full `base` URL for a mirror that is not
// Hugging Face; an entry with neither uses the manifest's shared `base`. An
// entry may also list `fallbacks`, tried in order after its primary source when
// a download fails or fails verification; each fallback is a `{repo, path}` or
// `{base, path}` source that must serve the same bytes (same size and SHA-256,
// checked by the app on every attempt). This script does not rewrite the file.
//
//   node tools/build_model_manifest.mjs
import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { basename, dirname, join } from "node:path";

const HERE = dirname(fileURLToPath(import.meta.url));
const FILE = join(HERE, "..", "app", "src", "main", "assets", "models_remote.json");

const encodePath = (path) =>
  path
    .split("/")
    .map((part) => encodeURIComponent(part))
    .join("/");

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
  const sourceUrl = (source, fallback = false) => {
    const path = source.path || entry.file;
    if (source.repo && source.base) {
      console.error(`${where}: ${fallback ? "fallback" : "entry"} names both repo and base`);
      process.exit(1);
    }
    if (fallback && !source.repo && !source.base) {
      console.error(`${where}: fallback needs a repo or base`);
      process.exit(1);
    }
    const raw = source.base
      ? `${String(source.base).replace(/\/+$/, "")}/${encodePath(path)}`
      : source.repo
        ? `https://huggingface.co/${String(source.repo).replace(/^\/+|\/+$/g, "")}/resolve/main/${encodePath(path)}`
        : `${String(manifest.base || "(no base)").replace(/\/+$/, "")}/${encodePath(path)}`;
    return path.toLowerCase().endsWith(".json") ? `${raw}?download=true` : raw;
  };
  if (entry.fallbacks !== undefined) {
    if (!Array.isArray(entry.fallbacks)) {
      console.error(`${where}: fallbacks must be an array`);
      process.exit(1);
    }
    for (const [index, fallback] of entry.fallbacks.entries()) {
      if (!fallback || typeof fallback !== "object") {
        console.error(`${where}: fallback ${index + 1} must be an object`);
        process.exit(1);
      }
      for (const key of Object.keys(fallback)) {
        if (!["repo", "path", "base"].includes(key)) {
          console.error(`${where}: fallback ${index + 1} has unknown field ${key}`);
          process.exit(1);
        }
      }
    }
  }
  const primary = sourceUrl(entry);
  const fallbacks = (entry.fallbacks || []).map((fallback) => sourceUrl(fallback, true));
  console.log(
    `  ${entry.file.padEnd(28)} ${(entry.bytes / 1048576)
      .toFixed(1)
      .padStart(7)} MiB  ${entry.label.padEnd(10)} ${primary}`,
  );
  for (const fallback of fallbacks) console.log(`${" ".repeat(62)}↳ ${fallback}`);
}

if (typeof manifest.total === "number" && manifest.total !== total) {
  console.error(`manifest total ${manifest.total} does not match ${total}; update it`);
  process.exit(1);
}

// The Settings dropdowns name their files in StageModels.kt. A name that is not
// in this index is a model that can be selected and can never download, so the
// two are checked against each other here.
const choices = join(HERE, "..", "app", "src", "main", "java", "lemon", "mtl", "ai", "StageModels.kt");
const source = readFileSync(choices, "utf8");
let named = 0;
for (const match of source.matchAll(/files\s*=\s*listOf\(([^)]*)\)/g)) {
  for (const file of match[1].matchAll(/"([^"]+)"/g)) {
    named++;
    if (!files.has(file[1])) {
      console.error(`StageModels.kt names ${file[1]}, which is not in the index`);
      process.exit(1);
    }
  }
}
if (named === 0) {
  console.error("StageModels.kt names no files; did the syntax change?");
  process.exit(1);
}

console.log(
  `${manifest.models.length} files, ${(total / 1048576).toFixed(1)} MiB, ` +
    `${named} named by StageModels -> ${basename(FILE)} OK`,
);
