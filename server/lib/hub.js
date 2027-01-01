'use strict';

const { randomUUID } = require('node:crypto');
const { clean, newer } = require('./games');

/**
 * Salle commune : qui est là, qui invite qui, et relais des messages d'une partie.
 *
 * Le serveur ne connaît pas les règles des jeux : c'est le téléphone de celui qui invite qui tient la partie,
 * et qui l'envoie ici après chaque coup pour que chacun des deux puisse la reprendre.
 * Une partie (« table ») relie deux joueurs ; chacun peut se déconnecter puis revenir avec le même identifiant.
 */
const INVITE_MS = 90_000;
const TABLE_MS = 24 * 3600_000;

const text = (value, max) => String(value ?? '').trim().slice(0, max);

const createHub = ({ players, games, pusher = null, voice = null, inviteMs = INVITE_MS, log = console }) => {
  const online = new Map(); // id → socket
  const invites = new Map(); // id → { id, from, to, game, resume, timer }
  const tables = new Map(); // id → { id, host, guest, game, usedAt }

  const send = (id, message) => {
    const socket = online.get(id);
    if (socket) socket.send(JSON.stringify(message));
    return Boolean(socket);
  };

  const card = (id) => {
    const p = players.data[id] || {};
    return { id, name: p.name || '?', avatar: p.avatar || '' };
  };
  const tableOf = (id) => [...tables.values()].find((t) => (t.host === id || t.guest === id) && t.active?.has(id));

  /** Chacun reçoit la liste des autres joueurs, connectés d'abord. */
  const broadcast = () => {
    const all = Object.keys(players.data).map((id) => ({
      ...card(id),
      online: online.has(id),
      playing: Boolean(tableOf(id)),
      // Joignable même app fermée, grâce à la notification.
      reachable: Boolean(pusher && players.data[id].fcm),
    }));
    all.sort((a, b) => b.online - a.online || a.name.localeCompare(b.name));
    for (const id of online.keys()) send(id, { t: 'players', list: all.filter((p) => p.id !== id) });
  };

  const push = async (id, data, ttlMs) => {
    const token = players.data[id]?.fcm;
    if (!pusher || !token) return false;
    try {
      await pusher.send(token, data, ttlMs);
      return true;
    } catch (error) {
      log.error(`Échec FCM vers ${card(id).name} : ${error.code || error.message}`);
      if (error.code === 'messaging/registration-token-not-registered') {
        delete players.data[id].fcm;
        players.save();
      }
      return false;
    }
  };

  const closeInvite = (invite) => {
    clearTimeout(invite.timer);
    invites.delete(invite.id);
  };

  /** Retire une invitation chez l'invité, écran et notification. */
  const withdraw = (invite) => {
    closeInvite(invite);
    send(invite.to, { t: 'invite-end', invite: invite.id });
    if (invite.pushed) push(invite.to, { type: 'invite-end', invite: invite.id }, 60_000);
  };

  const inviteMessage = (i) => ({ t: 'invite', invite: i.id, from: card(i.from), game: i.game, target: i.target, resume: i.resume });

  const handlers = {
    async invite(id, m) {
      const to = text(m.to, 64);
      const fail = (why) => send(id, { t: 'invite-failed', why });
      if (to === id || !players.data[to]) return fail('Ce joueur est introuvable.');
      if (tableOf(to)) return fail(`${card(to).name} est déjà en partie.`);
      const game = text(m.game, 40);
      const resume = m.resume === true;
      if (resume && !games.find(game, id, to)?.state) return fail("Cette partie n'est plus en cours.");
      for (const old of [...invites.values()]) if (old.from === id) withdraw(old);
      const invite = { id: randomUUID(), from: id, to, game, resume, target: Number.isInteger(m.target) ? m.target : 0 };
      invites.set(invite.id, invite);
      invite.timer = setTimeout(() => {
        withdraw(invite);
        fail(`${card(to).name} n'a pas répondu.`);
      }, inviteMs);
      send(id, { t: 'invited', invite: invite.id });
      if (send(to, inviteMessage(invite))) return undefined;
      const from = card(id);
      invite.pushed = await push(to, { type: 'invite', invite: invite.id, name: from.name, avatar: from.avatar, game: invite.game }, inviteMs);
      if (!invite.pushed && invites.has(invite.id) && !online.has(to)) {
        closeInvite(invite);
        return fail(`${card(to).name} n'a pas l'app ouverte et ne peut pas être alerté.`);
      }
      return undefined;
    },

    cancel(id) {
      for (const i of [...invites.values()]) if (i.from === id) withdraw(i);
    },

    decline(id, m) {
      const i = invites.get(m.invite);
      if (!i || i.to !== id) return;
      closeInvite(i);
      send(i.from, { t: 'invite-failed', why: `${card(id).name} a refusé.` });
    },

    accept(id, m) {
      const i = invites.get(m.invite);
      if (!i || i.to !== id) {
        send(id, { t: 'invite-failed', why: "Cette invitation n'est plus valable." });
        return;
      }
      closeInvite(i);
      if (!online.has(i.from)) {
        send(id, { t: 'invite-failed', why: `${card(i.from).name} n'est plus connecté.` });
        return;
      }
      const table = { id: randomUUID(), host: i.from, guest: id, game: i.game, usedAt: Date.now(), active: new Set([i.from, id]) };
      tables.set(table.id, table);
      send(i.from, { t: 'start', table: table.id, role: 'host', game: i.game, peer: card(id), saved: i.resume ? games.find(i.game, i.from, id) : undefined });
      send(id, { t: 'start', table: table.id, role: 'guest', game: i.game, peer: card(i.from) });
      broadcast();
    },

    /** Retour à une table après une coupure. */
    rejoin(id, m) {
      const table = tables.get(m.table);
      if (!table || (table.host !== id && table.guest !== id)) {
        // « lost » : personne n'a quitté, c'est le serveur qui ne la connaît plus. Une partie en direct peut continuer.
        send(id, { t: 'table-end', lost: true });
        return;
      }
      table.active.add(id);
      const other = table.host === id ? table.guest : table.host;
      if (table.active.has(other)) {
        send(other, { t: 'peer', table: table.id, online: true });
        send(id, { t: 'peer', table: table.id, online: true });
      }
      broadcast();
    },

    relay(id, m) {
      const table = tables.get(m.table);
      if (!table || !table.active.has(id) || typeof m.m !== 'object') return;
      table.usedAt = Date.now();
      const other = table.host === id ? table.guest : table.host;
      if (table.active.has(other)) send(other, { t: 'relay', table: table.id, m: m.m });
    },

    /** Accès à la salle audio de la table, sur le serveur LiveKit de one2one. Réservé aux deux joueurs présents. */
    async voice(id, m) {
      const table = tables.get(m.table);
      if (!table || !table.active.has(id)) return;
      if (!voice) {
        send(id, { t: 'voice', table: table.id, why: "L'appel audio n'est pas configuré sur le serveur." });
        return;
      }
      try {
        send(id, { t: 'voice', table: table.id, url: voice.url, token: await voice.token(`jeux-${table.id}`, id, card(id).name) });
      } catch (error) {
        log.error(`Jeton d'appel refusé : ${error.message}`);
        send(id, { t: 'voice', table: table.id, why: "Le serveur d'appel est mal configuré." });
      }
    },

    /** Départ volontaire : la table est fermée pour les deux. */
    leave(id, m) {
      const table = tables.get(m.table);
      if (!table || (table.host !== id && table.guest !== id)) return;
      tables.delete(table.id);
      send(table.host === id ? table.guest : table.host, { t: 'table-end' });
      broadcast();
    },

    /** La partie après un coup, ou jouée pendant que le serveur était injoignable. */
    save(id, m) {
      const g = clean(m.g);
      if (!g || !g.seats.includes(id)) return;
      const other = g.seats.find((p) => p !== id);
      if (games.keep(g)) {
        // À la même table, l'autre la reçoit déjà de celui qui tient la partie.
        const table = tableOf(id);
        if (!table || !table.active.has(other)) send(other, { t: 'save', g });
        return;
      }
      const known = games.find(g.game, id, other);
      if (newer(known, g)) send(id, { t: 'save', g: known });
    },

    /** Un téléphone demande la partie dont il n'a pas la dernière version. */
    load(id, m) {
      const g = games.find(text(m.game, 40), id, text(m.with, 64));
      if (g) send(id, { t: 'save', g });
    },

    fcm(id, m) {
      players.data[id].fcm = text(m.token, 4096);
      players.save();
    },

    ping(id) {
      send(id, { t: 'pong' });
    },
  };

  return {
    /** Le mot de passe a déjà été vérifié. Une nouvelle connexion du même joueur remplace l'ancienne. */
    connect(socket, hello) {
      const id = text(hello.id, 64);
      const name = text(hello.name, 20);
      if (!id || !name) return null;
      const old = online.get(id);
      online.set(id, socket);
      if (old && old !== socket) old.close(4000, 'remplacée');
      players.data[id] = { ...players.data[id], name, avatar: text(hello.avatar, 20), seenAt: Date.now() };
      players.save();
      send(id, { t: 'welcome', push: Boolean(pusher), voice: Boolean(voice) });
      send(id, { t: 'games', list: games.index(id) });
      broadcast();
      // Invitations reçues pendant que l'app était fermée (ouverture depuis la notification).
      for (const i of invites.values()) if (i.to === id) send(id, inviteMessage(i));
      return id;
    },

    message(id, m) {
      if (Object.hasOwn(handlers, m.t)) return handlers[m.t](id, m);
      return undefined;
    },

    disconnect(id, socket) {
      if (online.get(id) !== socket) return;
      online.delete(id);
      for (const i of [...invites.values()]) if (i.from === id) withdraw(i);
      for (const table of tables.values()) {
        if (!table.active.delete(id)) continue;
        send(table.host === id ? table.guest : table.host, { t: 'peer', table: table.id, online: false });
      }
      broadcast();
    },

    /** Oublie les tables abandonnées. */
    sweep(now = Date.now()) {
      for (const t of tables.values()) if (!t.active.size && now - t.usedAt > TABLE_MS) tables.delete(t.id);
    },
  };
};

module.exports = { createHub };
