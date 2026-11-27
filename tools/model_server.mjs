// Serves the model bundle over HTTP for an emulator test build:
//   node tools/model_server.mjs %USERPROFILE%\Models
// then build with -PmodelBaseUrl=http://10.0.2.2:8080/ and the app downloads
// from the host instead of Hugging Face. Development only.
import { createServer } from "node:http";
import { createReadStream, statSync } from "node:fs";
import { join, normalize } from "node:path";

const root = process.argv[2];
const port = Number(process.argv[3] ?? 8080);
if (!root) {
  console.error("usage: node tools/model_server.mjs <folder> [port]");
  process.exit(1);
}

createServer((request, response) => {
  const name = decodeURIComponent((request.url ?? "/").split("?")[0]).replace(/^\/+/, "");
  const path = normalize(join(root, name));
  if (!path.startsWith(normalize(root))) {
    response.writeHead(403).end();
    return;
  }
  try {
    const size = statSync(path).size;
    response.writeHead(200, {
      "content-type": "application/octet-stream",
      "content-length": String(size),
    });
    createReadStream(path).pipe(response);
    console.log(`${request.method} ${name} -> ${size} bytes`);
  } catch {
    response.writeHead(404).end();
    console.log(`${request.method} ${name} -> 404`);
  }
}).listen(port, () => console.log(`serving ${root} on http://localhost:${port}/`));
