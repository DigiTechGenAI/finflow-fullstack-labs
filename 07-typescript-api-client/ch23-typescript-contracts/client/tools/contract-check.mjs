// npm run contract:check (Chapter 23). Are the committed generated types still what contract/openapi.json gives?
// Generates into a temporary folder and compares file by file. Then `npm run typecheck` checks src/wire.ts
// against them (tests/types/contract.ts). Exit code 1, and the names of the files that differ, if not.
import { spawnSync } from 'node:child_process';
import { mkdtempSync, readdirSync, readFileSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = fileURLToPath(new URL('..', import.meta.url));
const committed = join(here, 'src', 'generated');
const fresh = mkdtempSync(join(tmpdir(), 'finflow-contract-'));
try {
  const cli = join(here, 'node_modules', '@hey-api', 'openapi-ts', 'bin', 'run.js');
  const run = spawnSync(process.execPath, [cli, '-i', join(here, '..', 'contract', 'openapi.json'), '-o', fresh,
    '-p', '@hey-api/typescript', '--no-log-file', '-s'], { stdio: 'inherit' });
  if (run.status !== 0) process.exit(run.status ?? 1);

  const names = [...new Set([...readdirSync(committed), ...readdirSync(fresh)])].toSorted();
  const read = (folder, name) => { try { return readFileSync(join(folder, name), 'utf8').replaceAll('\r\n', '\n'); } catch { return null; } };
  const differ = names.filter((name) => read(committed, name) !== read(fresh, name));
  if (differ.length > 0) {
    console.error(`src/generated is out of date with contract/openapi.json: ${differ.join(', ')}. Run npm run contract:generate.`);
    process.exit(1);
  }
  console.log(`src/generated matches contract/openapi.json (${names.length} files).`);
} finally {
  rmSync(fresh, { recursive: true, force: true });
}
