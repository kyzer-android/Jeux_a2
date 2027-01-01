'use strict';

/**
 * Parties à deux en cours : une seule par jeu et par couple de joueurs, sur le volume Docker.
 * Les téléphones en ont une copie pour jouer sans serveur ; la version la plus avancée l'emporte toujours.
 *
 * Une partie : { uid, game, seats: [joueur 0, joueur 1], rev, at, turnMs, state }.
 * Sans « state », elle est terminée : on la garde quand même, pour qu'une vieille copie ne la fasse pas revenir.
 */
const isText = (value, max) => typeof value === 'string' && value.length > 0 && value.length <= max;
const isObject = (value) => Boolean(value) && typeof value === 'object' && !Array.isArray(value);

/** Mêmes règles que Saves.newer dans l'app. */
const newer = (a, b) => {
  if (!b) return true;
  if (a.uid === b.uid) return a.rev > b.rev;
  return a.at === b.at ? a.uid > b.uid : a.at > b.at;
};

const keyOf = (game, one, two) => JSON.stringify([game, ...[one, two].sort()]);

/** Ne garde que ce qu'on connaît ; null si ce n'est pas une partie. */
const clean = (g) => {
  if (!isObject(g) || !isText(g.uid, 64) || !isText(g.game, 40) || !Array.isArray(g.seats) || g.seats.length !== 2) return null;
  const [one, two] = g.seats;
  if (!isText(one, 64) || !isText(two, 64) || one === two) return null;
  if (!Number.isSafeInteger(g.rev) || !Number.isSafeInteger(g.at)) return null;
  return {
    uid: g.uid, game: g.game, seats: [one, two], rev: g.rev, at: g.at, turnMs: Number.isSafeInteger(g.turnMs) ? g.turnMs : 0,
    ...(isObject(g.state) ? { state: g.state } : {}),
  };
};

const createGames = (store) => ({
  find: (game, one, two) => store.data[keyOf(game, one, two)],

  /** Enregistre [g] si elle est plus avancée que celle qu'on a. */
  keep(g) {
    const key = keyOf(g.game, ...g.seats);
    if (!newer(g, store.data[key])) return false;
    store.data[key] = g;
    store.save();
    return true;
  },

  /** Les parties d'un joueur, sans leur contenu. */
  index: (id) => Object.values(store.data).filter((g) => g.seats.includes(id))
    .map(({ uid, game, seats, rev, at }) => ({ uid, game, seats, rev, at })),
});

module.exports = { createGames, clean, newer };
