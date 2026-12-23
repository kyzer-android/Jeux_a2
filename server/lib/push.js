'use strict';

/** Clé de service Firebase, en base64 sur une ligne (même format que sur App-visio). Null si absente ou illisible. */
const loadServiceAccount = (base64 = '') => {
  if (!base64.trim()) return null;
  try {
    return JSON.parse(Buffer.from(base64.replace(/\s+/g, ''), 'base64').toString('utf8'));
  } catch {
    console.error('FIREBASE_CREDENTIALS_BASE64 illisible : colle le fichier JSON encodé en base64, sur une seule ligne');
    return null;
  }
};

/** Envoi des notifications. Sans clé, le serveur marche, mais n'alerte pas un téléphone dont l'app est fermée. */
const createPusher = (base64) => {
  const account = loadServiceAccount(base64);
  if (!account) return null;
  const admin = require('firebase-admin');
  const messaging = admin.messaging(admin.initializeApp({ credential: admin.credential.cert(account) }));
  return {
    // Message « data » en priorité haute : il réveille l'app même en veille.
    send: (token, data, ttlMs) => messaging.send({ token, data, android: { priority: 'high', ttl: ttlMs } }),
  };
};

module.exports = { createPusher, loadServiceAccount };
