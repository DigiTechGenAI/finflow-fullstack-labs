// npm run check [root]: rules about the source that a component test cannot see. Run before the unit tests.
// root is src (default) or starter/src.
//  1. src/libs/finflow-client is Chapter 23's client, unchanged (SHA-256 of each file, line endings as LF).
//  2. Presentational components (src/app/ui) inject nothing: everything they show arrives through inputs.
//  3. Money is never a JavaScript number in the app: no parseFloat( or Number( in src/app.
//  4. Only src/app/core/finflow.ts creates a client.
//  5. Chapter 25: nothing reads route parameters from a snapshot (.snapshot), which is read once and goes stale
//     when the router reuses a component; and presentational components never navigate (router.navigate...).
//  6. Chapter 26 (ADR-026): tokens never reach Web Storage - no localStorage at all, sessionStorage only in
//     core/oidc-storage.ts (for a sign-in in progress), and none of the library's storage classes that would put
//     tokens there; the Authorization header is set in one place, core/http.ts, which checks the origin.
//  7. Chapter 27 (ADR-027): no raw HTML or code sinks anywhere in the app - innerHTML, outerHTML,
//     insertAdjacentHTML, document.write, eval, new Function - and no bypassSecurityTrust*. Text goes through
//     interpolation, which Angular escapes.
//  8. Chapter 27: the transfer page stays lazy - nothing outside app/transfers imports it statically (a dynamic
//     import() in the routes is the only way in), so @angular/forms stays out of the first download.
//  9. Chapter 28 (ADR-028): the simulated sign-in never ships. Only the mock environment (environments/environment.ts)
//     imports core/simulated-auth - no app source, and never environments/environment.production.ts. The shipping
//     build's files are checked as well (tools/check-build.mjs), because a rule about sources is not proof.
import { createHash } from 'node:crypto';
import { readdirSync, readFileSync } from 'node:fs';
import { join, relative } from 'node:path';

const files = (dir) => readdirSync(dir, { withFileTypes: true, recursive: true })
  .filter((e) => e.isFile() && e.name.endsWith('.ts')).map((e) => join(e.parentPath, e.name));
const read = (file) => readFileSync(file, 'utf8').replaceAll('\r\n', '\n');
const root = (process.argv[2] ?? 'src').replace(/\/$/, '');
const problems = [];

const pinned = JSON.parse(readFileSync('tools/finflow-client.sha256.json', 'utf8')).files;
const libFiles = readdirSync('src/libs/finflow-client').filter((f) => f.endsWith('.ts')).toSorted();
if (JSON.stringify(libFiles) !== JSON.stringify(Object.keys(pinned).toSorted())) {
  problems.push(`src/libs/finflow-client has ${libFiles.join(', ')}; Chapter 23's client has ${Object.keys(pinned).join(', ')}`);
}
for (const [name, hash] of Object.entries(pinned)) {
  const actual = createHash('sha256').update(read(join('src/libs/finflow-client', name))).digest('hex');
  if (actual !== hash) problems.push(`src/libs/finflow-client/${name} differs from Chapter 23's copy`);
}

const appSources = files(`${root}/app`).filter((f) => !f.endsWith('.spec.ts'));
// Comments may name what they forbid; only code counts. (Good enough for this code base: no "//" inside strings.)
const code = (source) => source.replace(/\/\*[\s\S]*?\*\//g, '').replace(/\/\/.*$/gm, '');
for (const file of appSources) {
  const source = code(read(file));
  const name = relative('.', file).replaceAll('\\', '/');
  if (name.startsWith(`${root}/app/ui/`) && /\binject\(/.test(source)) problems.push(`${name}: a presentational component injects`);
  if (/\bparseFloat\(|\bNumber\(/.test(source)) problems.push(`${name}: parseFloat( or Number( — money must stay exact`);
  if (/\bcreateClient\(/.test(source) && name !== `${root}/app/core/finflow.ts`) problems.push(`${name}: creates its own client`);
  if (/\.snapshot\b/.test(source)) problems.push(`${name}: reads the route snapshot — use inputs (withComponentInputBinding)`);
  if (name.startsWith(`${root}/app/ui/`) && /\.navigate(ByUrl)?\(/.test(source)) problems.push(`${name}: a presentational component navigates`);
  if (/\blocalStorage\b|Default(Local|Session)StorageService/.test(source)) problems.push(`${name}: Web Storage for tokens — keep them in memory (ADR-026)`);
  if (/\bsessionStorage\b/.test(source) && name !== `${root}/app/core/oidc-storage.ts`) problems.push(`${name}: sessionStorage outside core/oidc-storage.ts`);
  if (/Authorization/.test(source) && name !== `${root}/app/core/http.ts`) problems.push(`${name}: sets Authorization — only core/http.ts adds the token`);
  const sink = /\b(innerHTML|outerHTML|insertAdjacentHTML|bypassSecurityTrust\w*)\b|document\.write|\beval\(|\bnew Function\(/.exec(source);
  if (sink) problems.push(`${name}: ${sink[0]} — an HTML or code sink (ADR-027); show text by interpolation`);
  if (!name.startsWith(`${root}/app/transfers/`) && /^\s*import\s[^;]*from\s+['"][./]+\/?transfers\//m.test(source)) {
    problems.push(`${name}: imports the transfer code statically — load it with import() so it stays lazy`);
  }
}

const environmentSources = files(`${root}/environments`);
for (const file of [...appSources, ...environmentSources]) {
  const name = relative('.', file).replaceAll('\\', '/');
  const imports = /^\s*import\s[^;]*from\s+['"][^'"]*simulated-auth['"]/m.test(code(read(file)));
  if (imports && name !== `${root}/environments/environment.ts`) problems.push(`${name}: imports the simulated sign-in — only the mock environment may (ADR-028)`);
}

if (problems.length > 0) {
  console.error(problems.map((p) => `✖ ${p}`).join('\n'));
  process.exit(1);
}
console.log(`✔ client identical to Chapter 23 (${libFiles.length} files); ${appSources.length} app sources and ${environmentSources.length} environments follow the rules`);
