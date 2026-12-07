import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const COMMENTS_FILE = path.join(__dirname, 'comments.json');
const PORT = Number(process.env.PORT || 4177);

const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.svg': 'image/svg+xml',
};

function readComments() {
  try {
    return JSON.parse(fs.readFileSync(COMMENTS_FILE, 'utf8'));
  } catch {
    return { version: 1, comments: [] };
  }
}

function writeComments(data) {
  fs.writeFileSync(COMMENTS_FILE, JSON.stringify(data, null, 2) + '\n', 'utf8');
}

const server = http.createServer((req, res) => {
  const url = new URL(req.url || '/', `http://127.0.0.1:${PORT}`);

  if (url.pathname === '/api/comments' && req.method === 'GET') {
    res.writeHead(200, { 'Content-Type': MIME['.json'] });
    res.end(JSON.stringify(readComments()));
    return;
  }

  if (url.pathname === '/api/comments' && req.method === 'POST') {
    let body = '';
    req.on('data', chunk => (body += chunk));
    req.on('end', () => {
      try {
        const payload = JSON.parse(body);
        const store = readComments();
        const item = {
          id: Math.random().toString(36).slice(2, 10),
          file: payload.file || '01-adobe-immersive.html',
          view: payload.view || 'viewer',
          selector: payload.selector || '',
          excerpt: (payload.excerpt || '').slice(0, 80),
          comment: (payload.comment || '').trim(),
          createdAt: new Date().toISOString(),
          status: 'open',
        };
        if (!item.comment) {
          res.writeHead(400, { 'Content-Type': MIME['.json'] });
          res.end(JSON.stringify({ error: 'Empty comment' }));
          return;
        }
        store.comments.push(item);
        writeComments(store);
        res.writeHead(201, { 'Content-Type': MIME['.json'] });
        res.end(JSON.stringify(item));
      } catch (err) {
        res.writeHead(400, { 'Content-Type': MIME['.json'] });
        res.end(JSON.stringify({ error: String(err) }));
      }
    });
    return;
  }

  if (url.pathname.startsWith('/api/comments/') && req.method === 'DELETE') {
    const id = url.pathname.slice('/api/comments/'.length);
    const store = readComments();
    store.comments = store.comments.filter(c => c.id !== id);
    writeComments(store);
    res.writeHead(200, { 'Content-Type': MIME['.json'] });
    res.end(JSON.stringify({ ok: true }));
    return;
  }

  const relPath = url.pathname === '/' ? 'index.html' : url.pathname.replace(/^\/+/, '');
  const fullPath = path.resolve(__dirname, relPath);
  if (!fullPath.startsWith(__dirname) || !fs.existsSync(fullPath) || fs.statSync(fullPath).isDirectory()) {
    res.writeHead(404);
    res.end('Not found');
    return;
  }

  const ext = path.extname(fullPath);
  res.writeHead(200, { 'Content-Type': MIME[ext] || 'application/octet-stream' });
  fs.createReadStream(fullPath).pipe(res);
});

server.listen(PORT, '127.0.0.1', () => {
  console.log(`Artbook canvas running at http://127.0.0.1:${PORT}/`);
});
