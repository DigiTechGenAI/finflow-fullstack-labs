// node tools/serve.mjs [port]: the mock API, plus the production build (dist/finflow-web/browser) if it exists.
// `npm start` uses it through the Angular dev server's proxy (proxy.conf.json); Playwright uses it directly.
// Binds to 127.0.0.1 only.
import { createServer } from 'node:http';
import { existsSync, readFileSync, statSync } from 'node:fs';
import path from 'node:path';
import { handleApi } from './mock-api.mjs';

const port = Number(process.argv[2] ?? 4180);
const root = path.resolve('dist/finflow-web/browser');
const TYPES = { '.html': 'text/html; charset=utf-8', '.js': 'text/javascript', '.css': 'text/css', '.ico': 'image/x-icon', '.json': 'application/json' };

createServer((req, res) => {
  const url = new URL(req.url, `http://${req.headers.host}`);
  const api = handleApi(req.method, url);
  if (api) {
    res.writeHead(api.status, api.headers).end(api.body);
    return;
  }
  let file = path.resolve(root, '.' + decodeURIComponent(url.pathname));
  if (!file.startsWith(root + path.sep) && file !== root) { res.writeHead(403).end(); return; }
  if (!existsSync(file) || statSync(file).isDirectory()) file = path.join(root, 'index.html');  // the app's own pages
  if (!existsSync(file)) { res.writeHead(404, { 'Content-Type': 'text/plain' }).end('Run npm run build first'); return; }
  res.writeHead(200, { 'Content-Type': TYPES[path.extname(file)] ?? 'application/octet-stream' }).end(readFileSync(file));
}).listen(port, '127.0.0.1', () => console.log(`FinFlow mock API (and dist/ if built) on http://127.0.0.1:${port}/`));
