// Chapter 27: what is in each JavaScript file of a build, by package. Reads the esbuild metafile that
// `ng build --stats-json` writes (dist/<project>/browser-stats.json) and sums each input's bytes in the output.
// Sizes are before compression; the build's own table gives the transfer sizes. Per-package sizes are estimates.
// Usage: node tools/bundle-report.mjs [dist/finflow-web/browser-stats.json]
import { readFileSync } from 'node:fs';

const file = process.argv[2] ?? 'dist/finflow-web/browser-stats.json';
const { outputs } = JSON.parse(readFileSync(file, 'utf8'));

const owner = (input) => {
  const pkg = /node_modules\/((?:@[^/]+\/)?[^/]+)/.exec(input);
  if (pkg) return pkg[1];
  if (input.startsWith('src/libs/')) return '(Chapter 23 client)';
  if (input.startsWith('src/')) return '(app)';
  return '(other)';
};

// The initial files are main and its static imports; a lazy chunk is reached only through a dynamic import.
const main = Object.keys(outputs).find((name) => /(^|\/)main-[^/]+\.js$/.test(name));
const initial = new Set();
const visit = (name) => {
  if (initial.has(name)) return;
  initial.add(name);
  for (const { path, kind } of outputs[name]?.imports ?? []) if (kind === 'import-statement') visit(path);
};
if (main) visit(main);

// The metafile's per-input bytes need not add up to the file's size (in this lab they add up to more, for one
// file), so each package is shown as its share of the inputs, applied to the real size of the files.
for (const [label, pick] of [['initial', (n) => initial.has(n)], ['lazy', (n) => !initial.has(n)]]) {
  const sizes = new Map();
  let real = 0;
  for (const [name, output] of Object.entries(outputs)) {
    if (!name.endsWith('.js') || !pick(name)) continue;
    real += output.bytes;
    for (const [input, { bytesInOutput }] of Object.entries(output.inputs)) {
      sizes.set(owner(input), (sizes.get(owner(input)) ?? 0) + bytesInOutput);
    }
  }
  const inputs = [...sizes.values()].reduce((a, b) => a + b, 0) || 1;
  console.log(`${label}: ${(real / 1000).toFixed(2)} kB of JavaScript (files, before compression)`);
  for (const [name, bytes] of [...sizes].sort((a, b) => b[1] - a[1])) {
    const share = bytes / inputs;
    if (share >= 0.005) console.log(`  ${(share * 100).toFixed(1).padStart(5)} %  ~${((share * real) / 1000).toFixed(1).padStart(6)} kB  ${name}`);
  }
}
