// node tools/serve.mjs [port] [--root DIR]: the mock API, plus the mock build (dist/finflow-web-mock/browser) if it
// exists. `npm start` uses it through the Angular dev server's proxy (proxy.conf.json); Playwright uses it directly.
// Binds to 127.0.0.1 only. Educational simulation: never a production server.
// Chapter 27: every file of the app is sent with a Content-Security-Policy and two other security headers
// (SECURITY_HEADERS). Chapter 28: the shipping build is served by nginx (web/), which sends the same headers;
// the stack mode that served it here is gone. --root serves another copy of the build (the deployment-skew test).
import { createServer } from 'node:http';
import { existsSync, readFileSync, statSync } from 'node:fs';
import path from 'node:path';
import { handleApi } from './mock-api.mjs';

const port = Number(process.argv[2] ?? 4180);
const rootArg = process.argv.indexOf('--root');
const root = path.resolve(rootArg > 0 ? process.argv[rootArg + 1] : 'dist/finflow-web-mock/browser');
const TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript', '.css': 'text/css', '.ico': 'image/x-icon', '.json': 'application/json' };

/**
 * Chapter 27 (ADR-027): the headers the production server must send with the app's own files. A CSP in a <meta> tag
 * could not set frame-ancestors, so they are headers. The build inlines no script (inlineCritical is off), so
 * script-src needs no hash or nonce. Trusted Types: only Angular's own sanitizing policy, "angular"; the policy behind
 * bypassSecurityTrust* ("angular#unsafe-bypass") is not allowed, so a bypass cannot reach an HTML sink.
 * connect-src: the page's own origin (the mock API, through /api). The container adds Keycloak's origin (web/).
 */
export const CSP = [
  "default-src 'self'",
  "script-src 'self'",
  "style-src 'self'",
  "img-src 'self' data:",
  "connect-src 'self'",
  "object-src 'none'",
  "base-uri 'self'",                                  // index.html has <base href="/">: 'none' would block it
  "form-action 'self'",
  "frame-ancestors 'none'",
  "require-trusted-types-for 'script'",
  'trusted-types angular',
].join('; ');
const SECURITY_HEADERS = {
  'Content-Security-Policy': CSP,
  'Referrer-Policy': 'no-referrer',                   // the sign-in callback URL carries a one-time code
  'X-Content-Type-Options': 'nosniff',
};

const server = createServer(async (req, res) => {
  const url = new URL(req.url, `http://${req.headers.host}`);
  let body = '';
  for await (const chunk of req) body += chunk;
  const mocked = handleApi(req.method, url, body, req.headers);
  if (mocked) {
    res.writeHead(mocked.status, mocked.headers).end(mocked.body);
    return;
  }
  let file = path.resolve(root, '.' + decodeURIComponent(url.pathname));
  if (!file.startsWith(root + path.sep) && file !== root) { res.writeHead(403).end(); return; }
  // The app's own pages (no file extension) get index.html; a missing file (a chunk from another deployment) is a 404,
  // as in web/default.conf.template, never index.html sent as JavaScript.
  if ((!existsSync(file) || statSync(file).isDirectory()) && path.extname(file) === '') file = path.join(root, 'index.html');
  if (!existsSync(file) || statSync(file).isDirectory()) { res.writeHead(404, { 'Content-Type': 'text/plain' }).end('Not found (run the build first?)'); return; }
  res.writeHead(200, { 'Content-Type': TYPES[path.extname(file)] ?? 'application/octet-stream', ...SECURITY_HEADERS })
    .end(readFileSync(file));
});

server.listen(port, '127.0.0.1', () => console.log(`FinFlow mock API (and ${path.relative('.', root)} if built) on http://127.0.0.1:${port}/`));
