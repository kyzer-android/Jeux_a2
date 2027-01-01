'use strict';

const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const { createHash, timingSafeEqual } = require('node:crypto');
const { WebSocketServer } = require('ws');
const { createGames } = require('./lib/games');
const { createHub } = require('./lib/hub');
const { createPusher } = require('./lib/push');
const { createStore } = require('./lib/store');
const { createVoice } = require('./lib/voice');

const digest = (value) => createHash('sha256').update(String(value)).digest();
const MAX_FAILURES = 10;
const FAILURE_WINDOW_MS = 10 * 60_000;

/** Page d'accueil, pour qui ouvre l'adresse dans un navigateur. Liste fermée : rien d'autre n'est servi. */
const SITE = path.join(__dirname, 'site');
const PAGES = {
  '/': ['index.html', 'text/html; charset=utf-8'],
  '/site/paysage.webp': ['paysage.webp', 'image/webp'],
  '/site/fredoka_700.ttf': ['fredoka_700.ttf', 'font/ttf'],
  '/site/outfit_600.ttf': ['outfit_600.ttf', 'font/ttf'],
};

const createServer = ({ password, dataDir, appDir = path.join(__dirname, 'app'), pusher = null, voice = null, inviteMs, log = console }) => {
  const hub = createHub({ players: createStore(dataDir, 'joueurs.json'), games: createGames(createStore(dataDir, 'parties.json')), pusher, voice, inviteMs, log });
  const failures = new Map(); // adresse → { count, since }

  /** Version de l'app embarquée dans l'image par le workflow « Publier ». */
  const release = () => {
    try {
      const v = JSON.parse(fs.readFileSync(path.join(appDir, 'version.json'), 'utf8'));
      return { ...v, size: fs.statSync(path.join(appDir, 'jeux-a2.apk')).size };
    } catch {
      return null;
    }
  };

  const json = (response, status, body) => {
    response.writeHead(status, { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' });
    response.end(JSON.stringify(body));
  };

  const server = http.createServer((request, response) => {
    const { pathname } = new URL(request.url, 'http://x');
    if (request.method !== 'GET') return json(response, 405, { error: 'Méthode refusée' });
    const page = Object.hasOwn(PAGES, pathname) ? PAGES[pathname] : null;
    if (page) {
      response.writeHead(200, { 'content-type': page[1], 'cache-control': pathname === '/' ? 'no-cache' : 'public, max-age=86400' });
      return fs.createReadStream(path.join(SITE, page[0])).pipe(response);
    }
    if (pathname === '/health') return json(response, 200, { ok: true, push: Boolean(pusher), voice: Boolean(voice) });
    // Sans mot de passe : l'app doit pouvoir se mettre à jour même si on ne joue qu'en local.
    if (pathname === '/api/app/version') {
      const r = release();
      return json(response, 200, r ? { available: true, ...r } : { available: false });
    }
    if (pathname === '/api/app/apk') {
      const r = release();
      if (!r) return json(response, 404, { error: 'Aucune app publiée' });
      response.writeHead(200, {
        'content-type': 'application/vnd.android.package-archive',
        'content-length': r.size,
        'content-disposition': `attachment; filename="jeux-a2-${r.versionName}.apk"`,
      });
      return fs.createReadStream(path.join(appDir, 'jeux-a2.apk')).pipe(response);
    }
    // Un visiteur égaré retrouve l'accueil ; l'app, elle, attend une réponse JSON.
    if (String(request.headers.accept).includes('text/html')) {
      response.writeHead(302, { location: '/' });
      return response.end();
    }
    return json(response, 404, { error: 'Introuvable' });
  });

  const sockets = new WebSocketServer({ server, path: '/ws', maxPayload: 256 * 1024 });

  sockets.on('connection', (socket, request) => {
    // Derrière Nginx Proxy Manager, la vraie adresse est dans x-real-ip.
    const address = request.headers['x-real-ip'] || request.socket.remoteAddress;
    let id = null;
    socket.alive = true;
    const timer = setTimeout(() => socket.close(4001, 'silence'), 10_000);

    const authenticate = (m) => {
      const past = failures.get(address);
      const blocked = past && Date.now() - past.since < FAILURE_WINDOW_MS && past.count >= MAX_FAILURES;
      if (blocked || !password || !timingSafeEqual(digest(m.password ?? ''), digest(password))) {
        if (!past || Date.now() - past.since >= FAILURE_WINDOW_MS) failures.set(address, { count: 1, since: Date.now() });
        else past.count += 1;
        socket.send(JSON.stringify({ t: 'refused', why: blocked ? 'Trop d\'essais. Réessaie dans 10 minutes.' : 'Mot de passe incorrect.' }));
        socket.close(4003, 'refus');
        return;
      }
      failures.delete(address);
      id = hub.connect(socket, m);
      if (!id) socket.close(4002, 'profil invalide');
    };

    socket.on('message', (raw) => {
      let m;
      try {
        m = JSON.parse(raw);
      } catch {
        socket.close(4002, 'message invalide');
        return;
      }
      if (!m || typeof m !== 'object') return;
      if (id) {
        Promise.resolve(hub.message(id, m)).catch((error) => log.error(error));
      } else if (m.t === 'auth') {
        clearTimeout(timer);
        authenticate(m);
      }
    });
    socket.on('pong', () => {
      socket.alive = true;
    });
    socket.on('error', () => {});
    socket.on('close', () => {
      clearTimeout(timer);
      if (id) hub.disconnect(id, socket);
    });
  });

  // Repère les téléphones disparus sans prévenir (Wi-Fi coupé, batterie vide).
  const heartbeat = setInterval(() => {
    for (const s of sockets.clients) {
      if (!s.alive) {
        s.terminate();
        continue;
      }
      s.alive = false;
      s.ping();
    }
    hub.sweep();
  }, 15_000);
  server.on('close', () => clearInterval(heartbeat));
  server.stop = () => {
    for (const s of sockets.clients) s.terminate();
    return new Promise((done) => server.close(done));
  };
  return server;
};

if (require.main === module) {
  const { TEST_PASSWORD = '', PORT = '47310', DATA_DIR = './data', FIREBASE_CREDENTIALS_BASE64 = '' } = process.env;
  if (!TEST_PASSWORD) console.error('TEST_PASSWORD manquant : le jeu en ligne sera refusé à tout le monde');
  const { LIVEKIT_URL = '', LK_API_KEY = '', LK_API_SECRET = '' } = process.env;
  const pusher = createPusher(FIREBASE_CREDENTIALS_BASE64);
  const voice = createVoice({ url: LIVEKIT_URL, apiKey: LK_API_KEY, apiSecret: LK_API_SECRET });
  createServer({ password: TEST_PASSWORD, dataDir: DATA_DIR, pusher, voice })
    .listen(Number(PORT), () => console.log(`Jeux à 2 : port ${PORT}, notifications ${pusher ? 'actives' : 'inactives'}, appel audio ${voice ? 'actif' : 'inactif'}`));
}

module.exports = { createServer };
