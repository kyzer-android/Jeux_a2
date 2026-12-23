'use strict';

const fs = require('node:fs');
const path = require('node:path');

/** Petit fichier JSON sur le volume Docker, réécrit d'un bloc (jamais tronqué). */
const createStore = (dataDir, name) => {
  const file = path.join(dataDir, name);
  let data = {};
  try {
    data = JSON.parse(fs.readFileSync(file, 'utf8'));
  } catch {
    // Premier démarrage.
  }
  return {
    data,
    save: () => {
      fs.mkdirSync(dataDir, { recursive: true });
      fs.writeFileSync(`${file}.tmp`, JSON.stringify(data));
      fs.renameSync(`${file}.tmp`, file);
    },
  };
};

module.exports = { createStore };
