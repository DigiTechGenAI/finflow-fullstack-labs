// Chapter 28 (scenario 10: deployment skew). Fake deployments of the mock build, for tools/serve.mjs --root:
//  - "a": the build as it is;
//  - "b": a later deployment - the transfer page's chunk has a new name, and the files that load it say so;
//  - "broken": like "b", but the new chunk is missing too (a deployment that went wrong).
// The test switches the served folder from "a" to one of the others while a page is open.
import { cpSync, readFileSync, readdirSync, renameSync, rmSync, writeFileSync } from 'node:fs';
import path from 'node:path';

export const BUILD = 'dist/finflow-web-mock/browser';
export const LIVE = 'test-results/skew/live';
const STORE = 'test-results/skew';

/** The lazy chunk that holds the transfer page: the one the router loads for /transfers/new. */
export function transferChunk(dir = BUILD) {
  return readdirSync(dir).find((f) => /^chunk-.+\.js$/.test(f) && readFileSync(path.join(dir, f), 'utf8').includes('Review transfer'));
}

export function prepare() {
  rmSync(STORE, { recursive: true, force: true });
  const old = transferChunk();
  const renamed = old.replace(/\.js$/, 'NEW.js');
  cpSync(BUILD, `${STORE}/a`, { recursive: true });
  cpSync(BUILD, `${STORE}/b`, { recursive: true });
  renameSync(`${STORE}/b/${old}`, `${STORE}/b/${renamed}`);
  for (const file of readdirSync(`${STORE}/b`).filter((f) => /\.(js|html)$/.test(f))) {
    const full = `${STORE}/b/${file}`;
    writeFileSync(full, readFileSync(full, 'utf8').replaceAll(old, renamed));
  }
  cpSync(`${STORE}/b`, `${STORE}/broken`, { recursive: true });
  rmSync(`${STORE}/broken/${renamed}`);
  return { old, renamed };
}

/** "Deploy" a version: the served folder now holds exactly its files. */
export function deploy(version) {
  rmSync(LIVE, { recursive: true, force: true });
  cpSync(`${STORE}/${version}`, LIVE, { recursive: true });
}
