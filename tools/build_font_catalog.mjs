// Builds app/src/main/assets/font_catalog.json from finnuen/lemon-mtl-fonts'
// index.json (the mirror of mayocream/fonts). Run with:
// node tools/build_font_catalog.mjs
//
// The dataset is what koharu desktop downloads its faces from: 640 families,
// 1,019 faces. The app bundles only this index — names, sizes and the SHA-256
// of each file, no .otf — and fetches a face the first time it is used, checking
// what arrived against that hash. Previews come from the same dataset
// (`previews/<file>.webp`), drawn in each face, so the list can show a font
// without downloading it.
import { writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { dirname, join } from "node:path";

const HERE = dirname(fileURLToPath(import.meta.url));
// Primary mirror, then the upstream collection if the mirror fails (1.389).
const INDEX_URLS = [
  "https://huggingface.co/datasets/finnuen/lemon-mtl-fonts/resolve/main/index.json",
  "https://huggingface.co/datasets/mayocream/fonts/resolve/main/index.json",
];
const OUT = join(HERE, "..", "app", "src", "main", "assets", "font_catalog.json");

const CJK_SCRIPTS = new Set(["jpan", "hans", "hant", "kore", "hang", "kana", "hani"]);

let index;
let lastError;
for (const url of INDEX_URLS) {
  try {
    const response = await fetch(url);
    if (!response.ok) throw new Error(`index.json: ${response.status}`);
    index = await response.json();
    break;
  } catch (error) {
    lastError = error;
  }
}
if (!index) throw lastError ?? new Error("index.json could not be loaded");

const fonts = [];
for (const family of index.families) {
  const cjk = (family.scripts ?? []).some((script) => CJK_SCRIPTS.has(script));
  for (const weight of family.weights ?? []) {
    for (const font of weight.fonts ?? []) {
      fonts.push({
        file: font.file_name,
        name: font.font_name,
        family: family.family_name,
        bytes: font.file?.size_bytes ?? 0,
        sha: font.file?.sha256 ?? "",
        ...(cjk ? { cjk: true } : {}),
      });
    }
  }
}

fonts.sort((a, b) => a.name.localeCompare(b.name, "en", { sensitivity: "base" }));

const catalog = {
  version: 1,
  source: "https://huggingface.co/datasets/finnuen/lemon-mtl-fonts",
  generated: new Date().toISOString().slice(0, 10),
  fonts,
};

const text = JSON.stringify(catalog);
writeFileSync(OUT, text + "\n", "utf8");
console.log(`${fonts.length} faces, ${(text.length / 1024).toFixed(0)} KB -> ${OUT}`);

// The faces this app used to bundle, so the old ids keep working.
const wanted = [
  ["CCWildWords", /ccwildwords regular/i],
  ["CCWildWords Bold", /ccwildwords bold\./i],
  ["CCWildWords Italic", /ccwildwords italic\./i],
  ["CCWildWordsLower", /ccwildwordslower regular/i],
  ["CCMeanwhile", /ccmeanwhile/i],
  ["CCVictorySpeech", /victory/i],
  ["CCYadaYada", /yada/i],
  ["ACMESecretAgent", /acme/i],
  ["Chainsawz", /chainsaw/i],
  ["ChewedPen", /chewed/i],
  ["Char", /char bb|^char\./i],
  ["TenCentSoviet", /10 cent soviet\./i],
  ["Anime Ace 3 BB", /anime ace/i],
  ["Ashcan BB", /ashcan bb\./i],
  ["Ashcan BB Bold", /ashcan bb bold/i],
  ["CreativeBlock BB", /creative ?block/i],
  ["Komika Slick", /komika slick/i],
  ["Adobe Heiti Std", /adobe 黑体/i],
];
for (const [id, pattern] of wanted) {
  const matches = fonts.filter((f) => pattern.test(f.file)).map((f) => f.file);
  console.log(`  ${id.padEnd(20)} -> ${matches.join(" | ") || "(none)"}`);
}
