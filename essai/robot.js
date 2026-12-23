// Second joueur en ligne, piloté par des lignes sur l'entrée standard.
const { WebSocket } = require('../server/node_modules/ws');
let ws, table, role, view;
const send = (m) => ws.send(JSON.stringify(m));
const relay = (m) => send({ t: 'relay', table, m });
const hello = () => relay({ t: 'hello', v: 1, id: 'robot-en-ligne', name: 'Camille', avatar: 'panda' });
const act = (t, c = -1) => setTimeout(() => relay({ t: 'act', a: { t, c } }), 500);
const pts = (c) => Math.min((c % 13) + 1, 10);
const fake = { match: 'x', me: 1, hand: [3, 4, 5, 19, 32, 45, 12, 23, 34, 0], oppCount: 10, top: 21, under: 30, stock: 27, turn: 1, handNo: 1, dealer: 1,
  phase: 'DRAW', scores: [42, 67], mustStock: false, taken: -1, drawn: -1, event: { t: 'discard', who: 0, c: 21 }, ready: [] };
const on = (m) => {
  if (m.t !== 'players') console.log(JSON.stringify(m).slice(0, 160));
  if (m.t === 'invite') setTimeout(() => send({ t: 'accept', invite: m.invite }), 5000);
  if (m.t === 'start') { table = m.table; role = m.role; if (role === 'guest') hello(); }
  if (m.t === 'peer' && m.online && role === 'guest') hello();
  if (m.t === 'relay' && m.m.t === 'hello' && role === 'host') relay({ t: 'state', game: 'gin-rami', host: 'Camille', avatar: 'panda', view: fake, left: 21000, total: 60000 });
  if (m.t === 'relay' && m.m.t === 'state') {
    view = m.m.view;
    if (view.turn !== 1) return;
    if (view.phase === 'OFFER') act('pass');
    else if (view.phase === 'DRAW') act('stock');
    else if (view.phase === 'DISCARD') act('discard', view.hand.filter((c) => c !== view.taken).sort((a, b) => pts(b) - pts(a))[0]);
  }
};
const connect = () => {
  ws = new WebSocket('ws://127.0.0.1:47310/ws');
  ws.on('open', () => { send({ t: 'auth', password: 'essai', id: 'robot-en-ligne', name: 'Camille', avatar: 'panda' }); if (table) send({ t: 'rejoin', table }); });
  ws.on('message', (raw) => on(JSON.parse(raw)));
  ws.on('error', (e) => { console.log('erreur', e.message); setTimeout(connect, 1000); });
};
connect();
// Signe de vie, comme un vrai téléphone en partie.
setInterval(() => { if (table && ws.readyState === 1) relay({ t: 'beat' }); }, 1000);
require('node:readline').createInterface({ input: process.stdin }).on('line', (l) => {
  const [cmd, arg] = l.split(' ');
  if (cmd === 'coupe') ws.terminate();
  if (cmd === 'revient') connect();
  if (cmd === 'oublie') table = null;
  if (cmd === 'invite') send({ t: 'invite', to: arg, game: 'gin-rami' });
});
