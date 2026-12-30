// Chapter 28: node tools/slow-api.mjs [port] [delayMs]. A stand-in API that answers every request late, for the
// gateway-timeout test (e2e/container) - except /api/fast, which answers at once. It records what it received, so the test can prove the web server sent a
// request once and never again. 127.0.0.1 only; containers reach it as host.docker.internal.
import { createServer } from 'node:http';

const port = Number(process.argv[2] ?? 4299);
const delayMs = Number(process.argv[3] ?? 3000);
const received = [];

createServer((req, res) => {
  if (req.url === '/__received') {
    res.writeHead(200, { 'Content-Type': 'application/json' }).end(JSON.stringify(received));
    return;
  }
  received.push({ method: req.method, url: req.url, idempotencyKey: req.headers['idempotency-key'] ?? null });
  setTimeout(() => res.writeHead(200, { 'Content-Type': 'application/json' }).end('[]'), req.url === '/api/fast' ? 0 : delayMs);
}).listen(port, '127.0.0.1', () => console.log(`slow API on http://127.0.0.1:${port}/ (${delayMs} ms)`));
