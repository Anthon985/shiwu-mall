import { build } from "esbuild";
import { mkdir, writeFile } from "node:fs/promises";
import { dirname, join } from "node:path";
import postcss from "postcss";
import tailwind from "@tailwindcss/postcss";

const outdir = "../web/assets/workspace";
const cssPath = "src/styles/boardui.css";
const css = await postcss([tailwind({ optimize: true })]).process(
  '@import "./boardui.css";', { from: join(dirname(cssPath), "entry.css") },
);
const { outputFiles } = await build({
  entryPoints: ["src/main.tsx"], outdir, entryNames: "workspace",
  bundle: true, splitting: true, format: "esm", target: "es2020",
  minify: true, legalComments: "linked", write: false,
});
await mkdir(outdir, { recursive: true });
await writeFile(join(outdir, "boardui.css"), css.css);
// Write chunks before the entry so the server can serve a new entry immediately.
outputFiles.sort((a, b) => Number(a.path.endsWith("workspace.js")) - Number(b.path.endsWith("workspace.js")));
for (const file of outputFiles) await writeFile(file.path, file.contents);
