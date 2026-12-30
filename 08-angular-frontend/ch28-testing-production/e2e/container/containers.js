// Chapter 28: the containers the container tests run against - all from the one image, finflow-web:28.0.0 (built by
// npm run image), configured only by their environment (AC1). Started before the tests, removed after; names start
// with finflow-web-test- so nothing else is ever touched.
import { execFileSync } from 'node:child_process';

export const IMAGE = process.env.FINFLOW_WEB_IMAGE ?? 'finflow-web:28.0.0';
const base = (port) => ({
  FINFLOW_APP_ORIGIN: `http://127.0.0.1:${port}`,
  FINFLOW_OIDC_AUTHORITY: 'http://localhost:8180/realms/finflow',
  FINFLOW_OIDC_CLIENT_ID: 'finflow-web',
});
export const CONTAINERS = {
  // In front of a slow API (tools/slow-api.mjs, 3 s), with a 1-second read timeout: the gateway-timeout case.
  slow: { port: 4290, env: { ...base(4290), FINFLOW_API_UPSTREAM: 'http://host.docker.internal:4299', FINFLOW_API_READ_TIMEOUT: '1s' } },
  // "Staging": another Keycloak, another time zone; its API is not there at all (nothing listens on port 9).
  staging: { port: 4291, env: { ...base(4291), FINFLOW_API_UPSTREAM: 'http://host.docker.internal:9',
    FINFLOW_OIDC_AUTHORITY: 'https://login.staging.finflow.test/realms/finflow-staging', FINFLOW_TIME_ZONE: 'Europe/Berlin' } },
  // Starts (every setting is present and harmless), but one value is wrong: the app must say so (AC3).
  misconfigured: { port: 4292, env: { ...base(4292), FINFLOW_API_UPSTREAM: 'http://host.docker.internal:9', FINFLOW_TIME_ZONE: 'Mars/Olympus_Mons' } },
};

export const docker = (...args) => execFileSync('docker', args, { encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'] }).trim();
export const nameOf = (key) => `finflow-web-test-${key}`;

export function removeAll() {
  for (const key of Object.keys(CONTAINERS)) {
    try { docker('rm', '-f', nameOf(key)); } catch { /* not running */ }
  }
}

export function startAll() {
  removeAll();
  for (const [key, { port, env }] of Object.entries(CONTAINERS)) {
    docker('run', '-d', '--name', nameOf(key), '-p', `127.0.0.1:${port}:8080`,
      '--read-only', '--tmpfs', '/tmp:uid=101,gid=101,mode=0700', '--tmpfs', '/etc/nginx/conf.d:uid=101,gid=101,mode=0755',
      '--cap-drop', 'ALL', '--security-opt', 'no-new-privileges:true',
      ...Object.entries(env).flatMap(([k, v]) => ['-e', `${k}=${v}`]), IMAGE);
  }
}
