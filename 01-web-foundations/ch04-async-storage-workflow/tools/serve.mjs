// The lab server: static files from one folder, plus the mock API (tools/mock-api.mjs) on the same origin.
// GET and HEAD for files, 127.0.0.1 only. Usage: node tools/serve.mjs <folder> <port>
import http from 'node:http';
import { readFile } from 'node:fs/promises';
import path from 'node:path';
import { handleApi } from './mock-api.mjs';

const [folder = 'solution', port = '4173'] = process.argv.slice(2);
const root = path.resolve(folder);
const TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
};

async function readBody(request) {
  const chunks = [];
  for await (const chunk of request) chunks.push(chunk);
  return Buffer.concat(chunks).toString('utf8');
}

http.createServer(async (request, response) => {
  let url;
  try {
    url = new URL(request.url, `http://${request.headers.host}`);
  } catch {
    response.writeHead(400).end();
    return;
  }

  const api = handleApi(request.method, url, request.headers, await readBody(request));
  if (api) {
    response.writeHead(api.status, { ...api.headers, 'Cache-Control': 'no-store' }).end(api.body);
    return;
  }

  if (request.method !== 'GET' && request.method !== 'HEAD') {
    response.writeHead(405, { Allow: 'GET, HEAD' }).end();
    return;
  }
  let pathname;
  try {
    pathname = decodeURIComponent(url.pathname);
  } catch {
    response.writeHead(400).end();
    return;
  }
  if (pathname.endsWith('/')) pathname += 'index.html';
  const file = path.resolve(root, '.' + pathname);
  if (!file.startsWith(root + path.sep)) {              // refuse ../ outside the folder
    response.writeHead(403).end();
    return;
  }
  try {
    const body = await readFile(file);
    response.writeHead(200, {
      'Content-Type': TYPES[path.extname(file)] ?? 'application/octet-stream',
      'Cache-Control': 'no-store',
      'X-Content-Type-Options': 'nosniff',
    });
    response.end(request.method === 'HEAD' ? undefined : body);
  } catch {
    response.writeHead(404, { 'Content-Type': 'text/plain; charset=utf-8' }).end('Not found');
  }
}).listen(Number(port), '127.0.0.1', () => console.log(`Serving ${root} and the mock API at http://127.0.0.1:${port}/`));
