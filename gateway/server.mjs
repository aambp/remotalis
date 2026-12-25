// Relais WebSocket vers VNC pour la version web de Remotalis.
// - Une cible est un identifiant du fichier targets.json : le navigateur ne choisit jamais d'hôte ni de port.
// - Chaque requête doit porter le jeton REMOTALIS_TOKEN (comparaison à temps constant).
// - Le relais ne s'ouvre que vers les cibles listées. Pas de relais ouvert.
import http from 'node:http';
import net from 'node:net';
import fs from 'node:fs';
import path from 'node:path';
import { timingSafeEqual } from 'node:crypto';
import { fileURLToPath } from 'node:url';
import { WebSocketServer, createWebSocketStream } from 'ws';

const HERE = path.dirname(fileURLToPath(import.meta.url));
const MIME = {
  '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.mjs': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8', '.json': 'application/json; charset=utf-8', '.webmanifest': 'application/manifest+json',
  '.svg': 'image/svg+xml', '.png': 'image/png',
};

export function loadTargets(file) {
  const raw = JSON.parse(fs.readFileSync(file, 'utf8'));
  const map = new Map();
  for (const t of raw) {
    if (!/^[a-z0-9-]{1,40}$/.test(t.id)) throw new Error(`identifiant invalide : ${t.id}`);
    if (!t.host || !Number.isInteger(t.port) || t.port < 1 || t.port > 65535) throw new Error(`cible invalide : ${t.id}`);
    if (t.auth !== undefined && t.auth !== "ard") throw new Error(`auth inconnue : ${t.id}`);
    map.set(t.id, { id: t.id, name: t.name || t.id, host: t.host, port: t.port, auth: t.auth || "" });
  }
  return map;
}

function tokenOk(given, expected) {
  if (typeof given !== 'string') return false;
  const a = Buffer.from(given), b = Buffer.from(expected);
  return a.length === b.length && timingSafeEqual(a, b);
}

export function createGateway({ token, targets, webDir = path.resolve(HERE, '../web'), maxSessions = 4 }) {
  if (!token || token.length < 24) throw new Error('REMOTALIS_TOKEN doit faire au moins 24 caractères');
  const vendorDir = path.resolve(HERE, 'node_modules/@novnc/novnc');
  let active = 0;

  const server = http.createServer((req, res) => {
    const url = new URL(req.url, 'http://x');
    if (url.pathname === '/api/targets') {
      const auth = req.headers.authorization || '';
      if (!tokenOk(auth.replace(/^Bearer /, ''), token)) { res.writeHead(401).end(); return; }
      const list = [...targets.values()].map(({ id, name, auth }) => ({ id, name, auth }));
      res.writeHead(200, { 'content-type': MIME['.json'], 'cache-control': 'no-store' }).end(JSON.stringify(list));
      return;
    }
    let file;
    if (url.pathname.startsWith('/vendor/novnc/')) {
      const rel = url.pathname.slice('/vendor/novnc/'.length);
      if (!/^(core|vendor)\//.test(rel)) { res.writeHead(404).end(); return; }
      file = path.join(vendorDir, rel);
      if (!file.startsWith(vendorDir + path.sep)) { res.writeHead(403).end(); return; }
    } else {
      const rel = url.pathname === '/' ? 'index.html' : decodeURIComponent(url.pathname.slice(1));
      file = path.join(webDir, rel);
      if (!file.startsWith(path.resolve(webDir) + path.sep)) { res.writeHead(403).end(); return; }
    }
    fs.readFile(file, (err, data) => {
      if (err) { res.writeHead(404).end(); return; }
      res.writeHead(200, { 'content-type': MIME[path.extname(file)] || 'application/octet-stream', 'x-content-type-options': 'nosniff' }).end(data);
    });
  });

  const wss = new WebSocketServer({
    noServer: true,
    handleProtocols: (protocols) => (protocols.has('binary') ? 'binary' : false),
  });

  server.on('upgrade', (req, socket, head) => {
    const url = new URL(req.url, 'http://x');
    const m = /^\/ws\/vnc\/([a-z0-9-]{1,40})$/.exec(url.pathname);
    if (!m || !tokenOk(url.searchParams.get('token'), token)) { socket.write('HTTP/1.1 401 Unauthorized\r\n\r\n'); socket.destroy(); return; }
    const target = targets.get(m[1]);
    if (!target) { socket.write('HTTP/1.1 404 Not Found\r\n\r\n'); socket.destroy(); return; }
    if (active >= maxSessions) { socket.write('HTTP/1.1 503 Busy\r\n\r\n'); socket.destroy(); return; }
    wss.handleUpgrade(req, socket, head, (ws) => {
      active++;
      const tcp = net.connect({ host: target.host, port: target.port });
      tcp.setNoDelay(true);
      const stream = createWebSocketStream(ws);
      const end = () => { if (active > 0 && !ws.__ended) { ws.__ended = true; active--; } tcp.destroy(); ws.terminate(); };
      tcp.on('connect', () => { stream.pipe(tcp); tcp.pipe(stream); });
      tcp.on('error', end);
      tcp.on('close', end);
      stream.on('error', end);
      ws.on('close', end);
      ws.on('error', end);
    });
  });

  return server;
}

// Démarrage direct : node server.mjs
if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const token = process.env.REMOTALIS_TOKEN || '';
  const targets = loadTargets(process.env.TARGETS_FILE || path.join(HERE, 'targets.json'));
  const port = Number(process.env.PORT || 6080);
  createGateway({ token, targets }).listen(port, () => console.log(`Remotalis gateway sur le port ${port}`));
}
