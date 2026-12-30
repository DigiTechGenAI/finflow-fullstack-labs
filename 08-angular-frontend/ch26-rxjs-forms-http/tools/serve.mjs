// node tools/serve.mjs [port]: the mock API, plus the production build (dist/finflow-web/browser) if it exists.
// `npm start` uses it through the Angular dev server's proxy (proxy.conf.json); Playwright uses it directly.
// Binds to 127.0.0.1 only.
// Chapter 26: node tools/serve.mjs 4200 --stack serves the stack build (dist/finflow-web-stack/browser) and sends
// /api to the Chapter 20 API (http://127.0.0.1:$FINFLOW_API_PORT, default 8080) instead of the mock. It listens on
// both loopback addresses, because the realm only accepts the origin http://localhost:4200 and "localhost" may be
// either 127.0.0.1 or ::1.
import { createServer } from 'node:http';
import { existsSync, readFileSync, statSync } from 'node:fs';
import path from 'node:path';
import { handleApi } from './mock-api.mjs';

const port = Number(process.argv[2] ?? 4180);
const stack = process.argv.includes('--stack');
const api = `http://127.0.0.1:${process.env.FINFLOW_API_PORT ?? '8080'}`;
const root = path.resolve(stack ? 'dist/finflow-web-stack/browser' : 'dist/finflow-web/browser');
const TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript', '.css': 'text/css', '.ico': 'image/x-icon', '.json': 'application/json' };
const HOP = new Set(['connection', 'keep-alive', 'transfer-encoding', 'host', 'content-length']);

/** Stack mode: pass the request to the real API and its answer back, headers and status unchanged. */
async function proxy(req, res, url, body) {
  const headers = Object.fromEntries(Object.entries(req.headers).filter(([name]) => !HOP.has(name)));
  try {
    const answer = await fetch(`${api}${url.pathname}${url.search}`, {
      method: req.method, headers, body: ['GET', 'HEAD'].includes(req.method) ? undefined : body, redirect: 'manual',
    });
    const out = {};
    answer.headers.forEach((value, name) => { if (!HOP.has(name) && name !== 'content-encoding') out[name] = value; });
    res.writeHead(answer.status, out).end(Buffer.from(await answer.arrayBuffer()));
  } catch {
    res.writeHead(502, { 'Content-Type': 'text/plain' }).end(`The API at ${api} did not answer`);
  }
}

const server = createServer(async (req, res) => {
  const url = new URL(req.url, `http://${req.headers.host}`);
  let body = '';
  for await (const chunk of req) body += chunk;
  if (stack && url.pathname.startsWith('/api/')) {
    await proxy(req, res, url, body);
    return;
  }
  const mocked = stack ? null : handleApi(req.method, url, body, req.headers);
  if (mocked) {
    res.writeHead(mocked.status, mocked.headers).end(mocked.body);
    return;
  }
  let file = path.resolve(root, '.' + decodeURIComponent(url.pathname));
  if (!file.startsWith(root + path.sep) && file !== root) { res.writeHead(403).end(); return; }
  if (!existsSync(file) || statSync(file).isDirectory()) file = path.join(root, 'index.html');  // the app's own pages
  if (!existsSync(file)) { res.writeHead(404, { 'Content-Type': 'text/plain' }).end('Run the build first'); return; }
  res.writeHead(200, { 'Content-Type': TYPES[path.extname(file)] ?? 'application/octet-stream' }).end(readFileSync(file));
});

server.listen(port, '127.0.0.1', () => console.log(stack
  ? `FinFlow stack build on http://localhost:${port}/, API ${api}`
  : `FinFlow mock API (and dist/ if built) on http://127.0.0.1:${port}/`));
if (stack) createServer((req, res) => server.emit('request', req, res)).listen(port, '::1');
