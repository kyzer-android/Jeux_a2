'use strict';

const assert = require('node:assert');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { once } = require('node:events');
const { test } = require('node:test');
const { WebSocket } = require('ws');
const { createServer } = require('../server');
const { createVoice } = require('../lib/voice');

const start = async (t, options = {}) => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'jeux-'));
  const server = createServer({ password: 'secret', dataDir: dir, appDir: path.join(dir, 'app'), log: { error: () => {} }, ...options });
  server.listen(0);
  await once(server, 'listening');
  t.after(() => server.stop());
  return { port: server.address().port, dir };
};

/** Un faux téléphone : garde les messages reçus et sait attendre le suivant d'un type donné. */
const phone = async (port, id, name, password = 'secret') => {
  const socket = new WebSocket(`ws://127.0.0.1:${port}/ws`);
  const queue = [];
  const waiting = [];
  socket.on('message', (raw) => {
    const m = JSON.parse(raw);
    const i = waiting.findIndex((w) => w.match(m));
    if (i >= 0) waiting.splice(i, 1)[0].done(m);
    else queue.push(m);
  });
  await once(socket, 'open');
  const p = {
    socket,
    queue,
    send: (m) => socket.send(JSON.stringify(m)),
    next: (type, where = () => true) => {
      const match = (m) => m.t === type && where(m);
      const i = queue.findIndex(match);
      if (i >= 0) return Promise.resolve(queue.splice(i, 1)[0]);
      return new Promise((done, fail) => {
        const timer = setTimeout(() => fail(new Error(`${name} attend « ${type} », a reçu ${JSON.stringify(queue)}`)), 3000);
        waiting.push({ match, done: (m) => { clearTimeout(timer); done(m); } });
      });
    },
  };
  p.send({ t: 'auth', password, id, name, avatar: 'renard' });
  return p;
};

const table = async (port) => {
  const a = await phone(port, 'A', 'Alice');
  const b = await phone(port, 'B', 'Bob');
  await b.next('welcome');
  a.send({ t: 'invite', to: 'B', game: 'gin-rami', target: 150 });
  const { invite, from, game, target } = await b.next('invite');
  assert.deepStrictEqual([from.name, game, target], ['Alice', 'gin-rami', 150]);
  b.send({ t: 'accept', invite });
  const [sa, sb] = await Promise.all([a.next('start'), b.next('start')]);
  assert.deepStrictEqual([sa.role, sb.role, sa.peer.name, sa.table], ['host', 'guest', 'Bob', sb.table]);
  return { a, b, id: sa.table };
};

test('mauvais mot de passe refusé, puis blocage après dix essais', async (t) => {
  const { port } = await start(t);
  for (let i = 0; i < 10; i++) assert.match((await (await phone(port, 'X', 'Eve', 'non')).next('refused')).why, /incorrect/);
  assert.match((await (await phone(port, 'X', 'Eve', 'secret')).next('refused')).why, /Trop/);
});

test('invitation, relais dans les deux sens, coupure et retour', async (t) => {
  const { port } = await start(t);
  const { a, b, id } = await table(port);
  a.send({ t: 'relay', table: id, m: { x: 1 } });
  assert.deepStrictEqual((await b.next('relay')).m, { x: 1 });
  b.send({ t: 'relay', table: id, m: { y: 2 } });
  assert.deepStrictEqual((await a.next('relay')).m, { y: 2 });

  b.socket.terminate();
  assert.strictEqual((await a.next('peer')).online, false);
  const b2 = await phone(port, 'B', 'Bob');
  b2.send({ t: 'rejoin', table: id });
  assert.strictEqual((await a.next('peer')).online, true);
  assert.strictEqual((await b2.next('peer')).online, true);
  a.send({ t: 'relay', table: id, m: { x: 3 } });
  assert.deepStrictEqual((await b2.next('relay')).m, { x: 3 });

  a.send({ t: 'leave', table: id });
  // Un départ voulu n'est pas une table oubliée par le serveur.
  assert.ok(!(await b2.next('table-end')).lost);
});

test("un tiers ne peut ni lire ni écrire à la table des autres", async (t) => {
  const { port } = await start(t);
  const { b, id } = await table(port);
  const eve = await phone(port, 'E', 'Eve');
  await eve.next('welcome');
  eve.send({ t: 'relay', table: id, m: { triche: true } });
  eve.send({ t: 'rejoin', table: id });
  assert.strictEqual((await eve.next('table-end')).lost, true);
  assert.ok(!b.queue.some((m) => m.t === 'relay'));
  eve.send({ t: 'invite', to: 'B', game: 'gin-rami' });
  assert.match((await eve.next('invite-failed')).why, /déjà en partie/);
});

test('refus, annulation et absence de réponse', async (t) => {
  const { port } = await start(t, { inviteMs: 200 });
  const a = await phone(port, 'A', 'Alice');
  const b = await phone(port, 'B', 'Bob');
  await b.next('welcome');
  a.send({ t: 'invite', to: 'B', game: 'g' });
  b.send({ t: 'decline', invite: (await b.next('invite')).invite });
  assert.match((await a.next('invite-failed')).why, /refusé/);
  a.send({ t: 'invite', to: 'B', game: 'g' });
  await b.next('invite');
  a.send({ t: 'cancel' });
  await b.next('invite-end');
  a.send({ t: 'invite', to: 'B', game: 'g' });
  await b.next('invite');
  assert.match((await a.next('invite-failed')).why, /pas répondu/);
  await b.next('invite-end');
});

test('app fermée : alerte, puis invitation retrouvée à l\'ouverture', async (t) => {
  const sent = [];
  const { port } = await start(t, { pusher: { send: async (token, data) => sent.push([token, data]) } });
  const b = await phone(port, 'B', 'Bob');
  await b.next('welcome');
  b.send({ t: 'fcm', token: 'jeton-bob' });
  b.send({ t: 'ping' });
  await b.next('pong');
  b.socket.terminate();
  const a = await phone(port, 'A', 'Alice');
  const list = await a.next('players', (m) => m.list.some((p) => p.id === 'B' && !p.online));
  assert.strictEqual(list.list[0].reachable, true);
  a.send({ t: 'invite', to: 'B', game: 'gin-rami' });
  await a.next('invited');
  const again = await phone(port, 'B', 'Bob');
  const { invite } = await again.next('invite');
  assert.strictEqual(sent[0][0], 'jeton-bob');
  assert.deepStrictEqual([sent[0][1].type, sent[0][1].name, sent[0][1].invite], ['invite', 'Alice', invite]);
  assert.ok(!JSON.stringify(list).includes('jeton-bob'));
  again.send({ t: 'accept', invite });
  await a.next('start');
});

test('app fermée sans notification possible : on le dit tout de suite', async (t) => {
  const { port } = await start(t);
  const b = await phone(port, 'B', 'Bob');
  await b.next('welcome');
  b.socket.terminate();
  const a = await phone(port, 'A', 'Alice');
  await a.next('players', (m) => m.list.some((p) => p.id === 'B' && !p.online));
  a.send({ t: 'invite', to: 'B', game: 'g' });
  assert.match((await a.next('invite-failed')).why, /ne peut pas être alerté/);
});

test('mise à jour : version et APK servis sans mot de passe', async (t) => {
  const { port, dir } = await start(t);
  const get = (p) => fetch(`http://127.0.0.1:${port}${p}`);
  assert.deepStrictEqual(await (await get('/api/app/version')).json(), { available: false });
  assert.strictEqual((await get('/api/app/apk')).status, 404);
  fs.mkdirSync(path.join(dir, 'app'));
  fs.writeFileSync(path.join(dir, 'app/jeux-a2.apk'), 'APK!');
  fs.writeFileSync(path.join(dir, 'app/version.json'), '{"versionCode":7,"versionName":"1.7","sha256":"abc"}');
  assert.deepStrictEqual(await (await get('/api/app/version')).json(), { available: true, versionCode: 7, versionName: '1.7', sha256: 'abc', size: 4 });
  assert.strictEqual(await (await get('/api/app/apk')).text(), 'APK!');
});

test('messages invalides sans effet', async (t) => {
  const { port } = await start(t);
  const a = await phone(port, 'A', 'Alice');
  await a.next('welcome');
  for (const m of [{ t: 'constructor' }, { t: 'relay' }, { t: 'accept' }, { t: 'invite', to: {} }, { t: 'leave', table: null }, 5]) a.send(m);
  a.send({ t: 'ping' });
  await a.next('pong');
});

test("page d'accueil dans un navigateur, réponse JSON pour l'app", async (t) => {
  const { port } = await start(t);
  const get = (url, accept = '*/*') => fetch(`http://127.0.0.1:${port}${url}`, { headers: { accept }, redirect: 'manual' });
  const home = await (await get('/')).text();
  assert.match(home, /Télécharger l'app/);
  // Tout ce que la page demande au serveur existe.
  for (const [file] of home.matchAll(/\/site\/[\w.]+/g)) assert.strictEqual((await get(file)).status, 200, file);
  const lost = await get('/perdu', 'text/html,*/*');
  assert.deepStrictEqual([lost.status, lost.headers.get('location')], [302, '/']);
  assert.strictEqual((await get('/perdu')).status, 404);
  assert.strictEqual((await get('/site/../server.js')).status, 404);
});

test("appel audio : jeton pour les deux joueurs de la table, et pour eux seuls", async (t) => {
  const voice = createVoice({ url: 'https://visio.exemple.fr/', apiKey: 'cle', apiSecret: 'un-secret-assez-long-pour-les-tests' });
  assert.strictEqual(voice.url, 'wss://visio.exemple.fr');
  assert.strictEqual(createVoice({ url: '', apiKey: 'cle', apiSecret: 'x' }), null);
  const { port } = await start(t, { voice });
  const { a, b, id } = await table(port);
  a.send({ t: 'voice', table: id });
  b.send({ t: 'voice', table: id });
  const [va, vb] = await Promise.all([a.next('voice'), b.next('voice')]);
  const read = ({ token }) => JSON.parse(Buffer.from(token.split('.')[1], 'base64url'));
  assert.deepStrictEqual([read(va).sub, read(vb).sub], ['A', 'B']);
  assert.strictEqual(read(va).video.room, read(vb).video.room);
  assert.deepStrictEqual(read(va).video.canPublishSources, ['microphone']);
  assert.strictEqual(va.url, 'wss://visio.exemple.fr');
  const c = await phone(port, 'C', 'Eve');
  assert.strictEqual((await c.next('welcome')).voice, true);
  c.send({ t: 'voice', table: id });
  c.send({ t: 'ping' });
  await c.next('pong');
  assert.ok(!c.queue.some((m) => m.t === 'voice'));
});

test('appel audio non configuré : réponse claire', async (t) => {
  const { port } = await start(t);
  const { a, id } = await table(port);
  a.send({ t: 'voice', table: id });
  assert.match((await a.next('voice')).why, /pas configuré/);
});

// ---------------------------------------------------------------- Parties en cours

const party = (over = {}) => ({ uid: 'p1', game: 'gin-rami', seats: ['A', 'B'], rev: 1, at: 1000, turnMs: 60000, state: { match: 'p1', n: 1 }, ...over });

test('une seule partie par jeu et par couple, la même pour les deux, que chacun peut reprendre', async (t) => {
  const { port, dir } = await start(t);
  const a = await phone(port, 'A', 'Alice');
  const b = await phone(port, 'B', 'Bob');
  assert.deepStrictEqual((await b.next('games')).list, []);
  // Chacun avait la sienne, d'avant : la dernière jouée reste, et l'autre téléphone la reçoit.
  a.send({ t: 'save', g: party() });
  assert.strictEqual((await b.next('save')).g.uid, 'p1');
  b.send({ t: 'save', g: party({ uid: 'p2', seats: ['B', 'A'], at: 2000 }) });
  assert.strictEqual((await a.next('save')).g.uid, 'p2');
  a.send({ t: 'save', g: party({ rev: 50, at: 1500 }) });
  assert.strictEqual((await a.next('save')).g.uid, 'p2');
  assert.strictEqual(Object.keys(JSON.parse(fs.readFileSync(path.join(dir, 'parties.json'), 'utf8'))).length, 1);

  // Alice reprend la partie que Bob avait lancée : les places ne changent pas.
  a.send({ t: 'invite', to: 'B', game: 'gin-rami', target: 150, resume: true });
  const i = await b.next('invite');
  assert.strictEqual(i.resume, true);
  b.send({ t: 'accept', invite: i.invite });
  const sa = await a.next('start');
  assert.deepStrictEqual([sa.role, sa.saved.uid, sa.saved.seats], ['host', 'p2', ['B', 'A']]);
  assert.strictEqual((await b.next('start')).saved, undefined);

  // À la même table, l'autre n'a pas besoin que le serveur la lui renvoie. Une version en retard ne remplace rien.
  a.send({ t: 'save', g: party({ uid: 'p2', rev: 3, at: 3000, state: { n: 3 } }) });
  a.send({ t: 'save', g: party({ uid: 'p2', rev: 2, at: 9000, state: { n: 2 } }) });
  assert.strictEqual((await a.next('save')).g.rev, 3);
  assert.ok(!b.queue.some((m) => m.t === 'save'));
});

test('les parties survivent à un redémarrage, une partie finie ne revient pas', async (t) => {
  const first = await start(t);
  const a = await phone(first.port, 'A', 'Alice');
  a.send({ t: 'save', g: party({ rev: 4 }) });
  a.send({ t: 'save', g: party({ game: 'awale', uid: 'x' }) });
  a.send({ t: 'save', g: party({ game: 'awale', uid: 'x', rev: 2, state: undefined }) });
  a.send({ t: 'load', game: 'awale', with: 'B' });
  assert.strictEqual((await a.next('save')).g.state, undefined);

  const server = createServer({ password: 'secret', dataDir: first.dir, log: { error: () => {} } });
  server.listen(0);
  await once(server, 'listening');
  t.after(() => server.stop());
  const b = await phone(server.address().port, 'B', 'Bob');
  const { list } = await b.next('games');
  assert.deepStrictEqual(list.map((g) => [g.game, g.rev]).sort(), [['awale', 2], ['gin-rami', 4]]);
  assert.ok(list.every((g) => !('state' in g)));
  // La vieille copie de Bob ne ressuscite pas la partie finie.
  b.send({ t: 'save', g: party({ game: 'awale', uid: 'x', rev: 1 }) });
  assert.strictEqual((await b.next('save')).g.rev, 2);
  await phone(server.address().port, 'A', 'Alice');
  b.send({ t: 'invite', to: 'A', game: 'awale', resume: true });
  assert.match((await b.next('invite-failed')).why, /plus en cours/);
});

test("un tiers ne voit ni ne modifie la partie des autres, et une partie mal formée est ignorée", async (t) => {
  const { port } = await start(t);
  const a = await phone(port, 'A', 'Alice');
  a.send({ t: 'save', g: party() });
  for (const bad of [null, 3, {}, party({ seats: ['A'] }), party({ seats: ['A', 'A'] }), party({ rev: 'x' }), party({ uid: '' }), party({ seats: ['A', { x: 1 }] })]) a.send({ t: 'save', g: bad });
  const eve = await phone(port, 'E', 'Eve');
  assert.deepStrictEqual((await eve.next('games')).list, []);
  eve.send({ t: 'save', g: party({ rev: 99 }) });
  eve.send({ t: 'load', game: 'gin-rami', with: 'B' });
  eve.send({ t: 'load', game: 'gin-rami', with: 'A' });
  a.send({ t: 'load', game: 'gin-rami', with: 'B' });
  assert.strictEqual((await a.next('save')).g.rev, 1);
  eve.send({ t: 'ping' });
  await eve.next('pong');
  assert.ok(!eve.queue.some((m) => m.t === 'save'));
});
