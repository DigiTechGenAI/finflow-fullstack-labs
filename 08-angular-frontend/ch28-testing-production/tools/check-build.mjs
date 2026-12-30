// Chapter 28 (AC2): node tools/check-build.mjs. Checks the *built* files, not the sources: whatever the source rules
// say, this is what customers download. The shipping build (dist/finflow-web) must not contain the simulated sign-in
// or anything else that only the mock build needs; the mock build (dist/finflow-web-mock), if built, must contain
// them - otherwise this check could pass because it looks for the wrong words.
// Also: no source maps shipped, and config.json is not baked in (the container writes it when it starts).
import { existsSync, readdirSync, readFileSync } from 'node:fs';
import path from 'node:path';

/** Strings that only the simulation produces. Names of classes do not survive minification; string values do. */
const SIMULATION_ONLY = ['simulated-token', 'Educational simulation: a configured session'];
const MARKERS = ['simulated-token'];                     // must be in the mock build: the positive control

const read = (dir) => readdirSync(dir, { recursive: true }).map(String)
  .filter((f) => /\.(js|html|css|json|map)$/.test(f))
  .map((f) => ({ file: f.replaceAll('\\', '/'), text: readFileSync(path.join(dir, f), 'utf8') }));

const problems = [];
const shipping = 'dist/finflow-web/browser';
if (!existsSync(shipping)) {
  console.error(`${shipping} does not exist: run npm run build first`);
  process.exit(2);
}
const files = read(shipping);
for (const { file, text } of files) {
  for (const needle of SIMULATION_ONLY) if (text.includes(needle)) problems.push(`${shipping}/${file} contains "${needle}"`);
  if (file.endsWith('.map')) problems.push(`${shipping}/${file}: source maps are not shipped`);
  if (file === 'config.json') problems.push(`${shipping}/config.json: the configuration is written by the container, not built in`);
}
if (!files.some((f) => f.file === 'index.html')) problems.push(`${shipping}/index.html is missing`);

const mock = 'dist/finflow-web-mock/browser';
if (existsSync(mock)) {
  const all = read(mock).map((f) => f.text).join('\n');
  for (const marker of MARKERS) if (!all.includes(marker)) problems.push(`${mock} lacks "${marker}": this check is looking for the wrong thing`);
}

for (const problem of problems) console.error(`✖ ${problem}`);
console.log(problems.length === 0
  ? `✔ ${files.length} built files in ${shipping}: no simulation, no source maps, no baked-in configuration`
  : `${problems.length} problem(s)`);
process.exit(problems.length === 0 ? 0 : 1);
