// Chapter 28: start the slow API and the test containers; return the teardown.
import { spawn } from 'node:child_process';
import { CONTAINERS, removeAll, startAll } from './containers.js';

export default async function setup() {
  const slow = spawn(process.execPath, ['tools/slow-api.mjs', '4299', '3000'], { stdio: 'inherit' });
  startAll();
  const deadline = Date.now() + 30_000;
  for (const { port } of Object.values(CONTAINERS)) {
    while (true) {
      const ok = await fetch(`http://127.0.0.1:${port}/healthz`).then((r) => r.ok, () => false);
      if (ok) break;
      if (Date.now() > deadline) throw new Error(`the container on port ${port} did not start`);
      await new Promise((r) => setTimeout(r, 250));
    }
  }
  return async () => {
    removeAll();
    slow.kill();
  };
}
